package salve.core.memory;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Literal filters and bounded navigation commands, independent of model output or tools. */
public final class MemoryExplorerQuery {
    private static final Pattern WORDS = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern DATED = Pattern.compile("^(?:muestrame |busca |filtra )?(?:los )?recuerdos de (hoy|ayer|\\d{4}-\\d{2}-\\d{2})(?: sobre (.+))?$");
    private static final Pattern TEXT = Pattern.compile("^(?:filtra por|busca|recuerdos sobre) (.+)$");
    public final String text, expression;
    public final LocalDate day;
    public final long from, to;
    public final boolean hasText, dated;

    public MemoryExplorerQuery(String value, LocalDate day, ZoneId zone) {
        this.text = value == null ? "" : value.trim();
        if (text.length() > 160) throw new IllegalArgumentException("La búsqueda admite hasta 160 caracteres.");
        List<String> words = new ArrayList<>();
        Matcher matcher = WORDS.matcher(text);
        while (matcher.find()) {
            if (words.size() >= 20) throw new IllegalArgumentException("La búsqueda admite hasta 20 palabras.");
            words.add("\"" + matcher.group().toLowerCase(Locale.ROOT) + "\"");
        }
        if (!text.isEmpty() && words.isEmpty()) throw new IllegalArgumentException("Escribe alguna palabra para buscar.");
        hasText = !words.isEmpty();
        // Always a valid FTS expression, even when the SQL bypasses it.
        expression = hasText ? String.join(" ", words) : "\"salvefilterempty\"";
        this.day = day;
        dated = day != null;
        from = dated ? day.atStartOfDay(zone).toInstant().toEpochMilli() : 0;
        to = dated ? day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() : 0;
    }

    public enum Action { NEXT, PREVIOUS, FIRST, LAST, ORIGIN, COUNT, ALL, DAY, TEXT, DAY_AND_TEXT }
    public static final class Command {
        public final Action action;
        public final LocalDate day;
        public final String text;
        Command(Action action, LocalDate day, String text) { this.action = action; this.day = day; this.text = text; }
    }

    /** Only explicit whole requests match. Incidental words ("la siguiente canción") do not. */
    public static Command command(String raw, LocalDate today) {
        if (raw == null || raw.length() > 200) return null;
        String t = Normalizer.normalize(raw.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").trim().replaceAll("^[¿¡]+|[.?!]+$", "").trim().replaceAll("\\s+", " ");
        if (t.startsWith("salve ")) t = t.substring(6).trim();
        if (t.startsWith("salve, ")) t = t.substring(7).trim();
        switch(t) {
            case "siguiente": case "el siguiente": case "siguiente recuerdo": case "cual es el siguiente":
                return simple(Action.NEXT);
            case "anterior": case "el anterior": case "recuerdo anterior": case "vuelve al anterior":
                return simple(Action.PREVIOUS);
            case "primero": case "primer recuerdo": case "vuelve al primero":
                return simple(Action.FIRST);
            case "ultimo": case "ultimo recuerdo": case "ve al final":
                return simple(Action.LAST);
            case "origen": case "muestrame el origen": case "de donde viene este recuerdo":
                return simple(Action.ORIGIN);
            case "cuantos quedan": case "cuantos recuerdos quedan": case "hay mas": case "hemos terminado":
                return simple(Action.COUNT);
            case "todos": case "todos los recuerdos": case "quita los filtros": case "muestrame todos los recuerdos":
                return simple(Action.ALL);
            case "hoy": return new Command(Action.DAY, today, "");
            case "ayer": return new Command(Action.DAY, today.minusDays(1), "");
            default: break;
        }
        Matcher dated = DATED.matcher(t);
        if (dated.matches()) {
            LocalDate day;
            try {
                String date = dated.group(1);
                day = "hoy".equals(date) ? today : "ayer".equals(date) ? today.minusDays(1) : LocalDate.parse(date);
            } catch (RuntimeException invalid) { return null; }
            String text = dated.group(2);
            return new Command(text == null ? Action.DAY : Action.DAY_AND_TEXT, day, text == null ? "" : text);
        }
        Matcher text = TEXT.matcher(t);
        if (text.matches() && text.group(1).length() <= 160)
            return new Command(Action.TEXT, null, text.group(1));
        return null;
    }
    private static Command simple(Action action) { return new Command(action, null, ""); }
}
