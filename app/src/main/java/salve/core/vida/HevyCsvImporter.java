package salve.core.vida;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee el CSV que exporta Hevy (Ajustes → exportar entrenamientos). Las columnas se buscan por
 * nombre, no por posición, para tolerar cambios de Hevy. Columnas usadas: title, start_time,
 * exercise_title, set_index, set_type, weight_kg, reps, distance_km, duration_seconds.
 * Solo exercise_title y start_time son obligatorias.
 */
public final class HevyCsvImporter {

    public static final class Result {
        public final List<VidaLog.GymSet> sets;
        public final int skipped;
        Result(List<VidaLog.GymSet> sets, int skipped) { this.sets = java.util.Collections.unmodifiableList(new ArrayList<>(sets)); this.skipped = skipped; }
    }

    private static final Pattern ISO_DATE = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2})(?:[t ](\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,9})?)?)(z|[+-]\\d{2}:\\d{2})?)?$");
    private static final int MAX_ROWS = 100_000, MAX_COLUMNS = 128, MAX_FIELD = 16_384;

    private HevyCsvImporter() {}

    /** @throws IllegalArgumentException si el texto no parece un CSV de Hevy. */
    public static Result parse(String csv) {
        if(csv!=null&&csv.length()>8_000_000)throw new IllegalArgumentException("CSV demasiado grande.");
        if (csv == null || csv.trim().isEmpty()) throw new IllegalArgumentException("El archivo está vacío.");
        List<List<String>> rows = rows(csv.startsWith("\uFEFF") ? csv.substring(1) : csv);
        if (rows.isEmpty()) throw new IllegalArgumentException("El archivo está vacío.");
        Map<String, Integer> col = new HashMap<>();
        List<String> header = rows.get(0);
        for (int i = 0; i < header.size(); i++) {
            String name = header.get(i).trim().toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && col.putIfAbsent(name, i) != null)
                throw new IllegalArgumentException("CSV contiene columnas repetidas.");
        }
        if (!col.containsKey("exercise_title") || !col.containsKey("start_time"))
            throw new IllegalArgumentException("No parece un CSV de Hevy: faltan las columnas exercise_title y start_time.");
        List<VidaLog.GymSet> out = new ArrayList<>();
        // Hevy repite set_index si el mismo ejercicio aparece dos veces en un entreno: se numeran las apariciones.
        Map<String, Integer> seen = new HashMap<>();
        int skipped = 0;
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (row.size() == 1 && row.get(0).trim().isEmpty()) continue;
            if (row.size() != header.size()) { skipped++; continue; }
            String start = cell(row, col, "start_time");
            String exercise = cell(row, col, "exercise_title");
            String date = date(start);
            if (date == null || exercise.isEmpty()) { skipped++; continue; }
            try {
                String type = type(cell(row, col, "set_type"));
                int index=intOr(cell(row,col,"set_index"),r);
                Double kg = dbl(cell(row, col, "weight_kg")), km = dbl(cell(row, col, "distance_km"));
                Integer reps = integer(cell(row, col, "reps")), seconds = integer(cell(row, col, "duration_seconds"));
                if (kg == null && reps == null && km == null && seconds == null) { skipped++; continue; }
                out.add(new VidaLog.GymSet(date, cell(row, col, "title"), exercise, index, type,
                        kg, reps, km, seconds,
                        "hevy", key(seen, "hevy|" + start + "|" + exercise + "|" + index)));
            } catch (IllegalArgumentException bad) { skipped++; }
        }
        return new Result(out, skipped);
    }

    private static final Pattern DAY_MONTH_YEAR = Pattern.compile(
            "^(\\d{1,2})\\s+([a-záéíóú]{3,10})\\.?\\s+(\\d{4})(?:,?\\s+(\\d{1,2}:\\d{2}(?::\\d{2})?))?$");
    private static final String[][] MONTHS = {
            {"ene","enero","jan","january"}, {"feb","febrero","february"}, {"mar","marzo","march"},
            {"abr","abril","apr","april"}, {"may","mayo"}, {"jun","junio","june"},
            {"jul","julio","july"}, {"ago","agosto","aug","august"},
            {"sep","sept","septiembre","september"}, {"oct","octubre","october"},
            {"nov","noviembre","november"}, {"dic","diciembre","dec","december"}};

    /** Valid complete Hevy date/time only. No extraction from unrelated or malformed prose. */
    static String date(String raw) {
        if (raw == null || raw.length() > 80) return null;
        String text = raw.trim().toLowerCase(Locale.ROOT);
        Matcher iso = ISO_DATE.matcher(text);
        if (iso.matches()) {
            try {
                if (iso.group(2) != null) java.time.LocalTime.parse(iso.group(2));
                if (iso.group(3) != null) java.time.ZoneOffset.of(iso.group(3).toUpperCase(Locale.ROOT));
                return LocalDate.parse(iso.group(1)).toString();
            } catch (RuntimeException invalid) { return null; }
        }
        Matcher m = DAY_MONTH_YEAR.matcher(text);
        if (!m.matches()) return null;
        String month = m.group(2);
        for (int i = 0; i < MONTHS.length; i++) for (String name : MONTHS[i]) if (month.equals(name)) {
            try {
                String time = m.group(4);
                if (time != null) java.time.LocalTime.parse(time.indexOf(':') == 1 ? "0" + time : time);
                return LocalDate.of(Integer.parseInt(m.group(3)), i + 1, Integer.parseInt(m.group(1))).toString();
            } catch (RuntimeException invalid) { return null; }
        }
        return null;
    }

    private static String key(Map<String, Integer> seen, String base) {
        int n = seen.merge(base, 1, Integer::sum);
        return n == 1 ? base : base + "#" + n;
    }

    private static String type(String raw) {
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.equals("failure") || t.equals("fallo")) return "fallo";
        if (t.equals("warmup") || t.equals("calentamiento")) return "calentamiento";
        if (t.equals("dropset") || t.equals("drop")) return "dropset";
        if (t.isEmpty() || t.equals("normal")) return "normal";
        throw new IllegalArgumentException("Tipo de serie no válido.");
    }

    private static String cell(List<String> row, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        return i == null || i >= row.size() ? "" : row.get(i).trim();
    }
    private static Double dbl(String s) {
        if (s.isEmpty()) return null;
        double value=Double.parseDouble(s.replace(',','.'));
        if(!Double.isFinite(value)||value<0)throw new IllegalArgumentException("Magnitud no válida.");
        return value;
    }
    private static Integer integer(String s) {
        if (s.isEmpty()) return null;
        double value=Double.parseDouble(s.replace(',','.'));
        if(!Double.isFinite(value)||value<0||value>Integer.MAX_VALUE||value!=Math.rint(value))throw new IllegalArgumentException("Entero no válido.");
        return (int)value;
    }
    private static int intOr(String s, int fallback) { Integer v = integer(s); return v == null ? fallback : v; }

    /** CSV RFC 4180: comillas, comillas dobles escapadas y saltos de línea dentro de un campo. */
    static List<List<String>> rows(String csv) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false, closedQuote = false, present = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else { quoted = false; closedQuote = true; }
                } else cur.append(c);
            } else if (c == ',') {
                addField(row, cur); closedQuote = false; present = false;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                addField(row, cur); addRow(rows, row); row = new ArrayList<>();
                closedQuote = false; present = false;
            } else if (closedQuote) throw new IllegalArgumentException("CSV contiene texto tras comillas cerradas.");
            else if (c == '"') {
                if (present) throw new IllegalArgumentException("CSV contiene comillas fuera de un campo.");
                quoted = true; present = true;
            } else { cur.append(c); present = true; }
            if (cur.length() > MAX_FIELD) throw new IllegalArgumentException("Campo CSV demasiado grande.");
        }
        if (quoted) throw new IllegalArgumentException("CSV incompleto.");
        if (present || closedQuote || cur.length() > 0 || !row.isEmpty()) { addField(row, cur); addRow(rows, row); }
        return rows;
    }
    private static void addField(List<String> row, StringBuilder cur) {
        if (row.size() >= MAX_COLUMNS) throw new IllegalArgumentException("Demasiadas columnas CSV.");
        row.add(cur.toString()); cur.setLength(0);
    }
    private static void addRow(List<List<String>> rows, List<String> row) {
        if (rows.size() >= MAX_ROWS) throw new IllegalArgumentException("Demasiadas filas CSV.");
        rows.add(row);
    }
}
