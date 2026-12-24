package salve.core.vida;

import java.text.Normalizer;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Diálogo determinista en español del módulo Vida. No llama al modelo ni guarda nada:
 * devuelve el registro siguiente y el servicio lo persiste antes de responder.
 * Solo frases explícitas cambian datos; las consultas nunca los modifican.
 */
public final class VidaConversation {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(?:salve[,:]?\\s+)");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[¿?¡!.;]+$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^[¿¡]+");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(?:dia|dias|todos los dias)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("0+$");


    private static final String NUM = "(\\d{1,4}(?:[.,]\\d{1,2})?)";
    private static final Pattern SET = Pattern.compile(
            "^(?:anota |apunta |registra )?(?:una )?(?:serie (?:de |en )?)?([a-zñ][a-zñ0-9 ()/-]{2,60}?)[, ]+" + NUM
                    + " ?(?:kg|kilos?)[, ]*(?:x|por|a|y|con)? ?(\\d{1,3}) ?(?:reps?|repeticiones)(?: al fallo)?$");
    private static final Pattern SLEEP = Pattern.compile(
            "^(?:anoche |ayer )?me (?:acoste|dormi) a las? (\\d{1,2})(?:[:.](\\d{2})| y (media|cuarto))?(?: de la (?:noche|madrugada|manana))?"
                    + "(?:,)? y me (?:levante|desperte) a las? (\\d{1,2})(?:[:.](\\d{2})| y (media|cuarto))?(?: de la (?:manana|tarde))?$");
    private static final Pattern MEAL = Pattern.compile("^(?:hoy )?(?:he |ya he )?(desayunado|comido|almorzado|merendado|cenado) (.{2,200})$");
    private static final String MENU_DAY = "(lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo)";
    private static final String MENU_SLOT = "(desayuno|comida|almuerzo|merienda|cena)";
    private static final String MENU_PREFIX = "(?:salve[,:]?\\s+)?";
    private static final int MENU_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern MENU_EDIT = Pattern.compile("^" + MENU_PREFIX
            + "(?:cambia|sustituye|reemplaza) (?:el |la )?([^;!?\\r\\n]{2,100}?) del "
            + MENU_DAY + " por ([^;!?\\r\\n]{2,120}?)\\.?$", MENU_FLAGS);
    private static final Pattern MENU_READ = Pattern.compile("^"
            + MENU_PREFIX + "¿?qu[eé] tengo (?:de " + MENU_SLOT
            + "|para (desayunar|comer|almorzar|merendar|cenar)) (?:el )?" + MENU_DAY + "[?.]?$", MENU_FLAGS);
    private static final Pattern MENU_EXTRA_ACTION = Pattern.compile(
            "\\b(?:y|luego|despu[eé]s|tambi[eé]n)\\s+(?:cambia|pon|a[nñ]ade|quita|borra|sustituye|reemplaza)\\b",
            MENU_FLAGS);

    private static Matcher menuEdit(String input) {
        Matcher edit = MENU_EDIT.matcher(input.trim());
        return edit.matches() && !MENU_EXTRA_ACTION.matcher(edit.group(3)).find() ? edit : null;
    }

    private static final Pattern BLOCK = Pattern.compile(
            "^(?:anade|pon|agrega|mete) (?:al|a mi|en mi) horario (.{2,60}?) (?:los|el|cada) (.+?) a las (\\d{1,2})(?:[:.](\\d{2}))?"
                    + "(?: (?:durante|de|por) (\\d{1,3}) ?(minutos?|min|horas?|h))?$");
    private static final Pattern REMOVE_BLOCK = Pattern.compile("^(?:quita|borra|elimina) (.{2,60}) (?:del|de mi) horario$");
    private static final Pattern HISTORY = Pattern.compile("^(?:historial|progreso|como voy) (?:de|en|con) (?:el |la |mi )?(.{3,60})$");
    private static final Pattern TODAY = Pattern.compile("^(?:que tengo hoy|mi (?:dia|horario) de hoy|plan de hoy|que me toca hoy)$");
    private static final Pattern WEEK = Pattern.compile("^(?:resumen (?:de vida|semanal|de la semana)|como voy esta semana|estadisticas de vida|mis estadisticas)$");
    private static final Pattern SCHEDULE = Pattern.compile("^(?:mi horario|ensename mi horario|muestra mi horario|horario semanal)$");
    private static final Pattern HELP = Pattern.compile("^(?:modulo vida|ayuda (?:de |con )?vida|que puedes hacer con vida)$");
    private static final Pattern CLEAR = Pattern.compile("^(?:borra|olvida|elimina) (?:todos )?mis datos de vida$");
    private static final Pattern UNDO = Pattern.compile("^(?:deshaz|borra|quita) (?:la )?ultima anotacion(?: de vida)?$");

    private static final String[] DAYS = {"lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo"};
    private static final String[] HOUR_WORDS = {"una", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez", "once", "doce"};

    static final String HELP_TEXT = "Módulo Vida: lo guardo en este móvil y, si tienes pCloud conectado, una copia en Salve/vida/vida.tsv.\n"
            + "• Gym: «curl predicador, 15 kilos, 8 reps» o compárteme el CSV que exporta Hevy.\n"
            + "• Sueño: «me acosté a la una y me levanté a las ocho».\n"
            + "• Comidas: «he comido lentejas con arroz» o «cambia la comida del martes por salmón».\n"
            + "• Horario: «añade al horario gym los lunes, martes y jueves a las 19:00 durante 60 minutos».\n"
            + "• Consultas: «qué tengo hoy», «mi horario», «resumen semanal», «historial de curl predicador».\n"
            + "• «deshaz la última anotación», «recupera mis datos de vida» o «borra mis datos de vida».";

    public static final class Response {
        public final String reply;
        public final VidaLog next;   // null = sin cambios
        public final boolean clearAll;
        Response(String reply, VidaLog next, boolean clearAll) { this.reply = reply; this.next = next; this.clearAll = clearAll; }
        public boolean changed() { return next != null || clearAll; }
    }

    private final Clock clock;
    /** Último tipo dictado en esta sesión ("serie" o "comida"), para que «deshaz» acierte con empates de hora. */
    private VidaLog.GymSet lastVoiceSet;
    private VidaLog.Meal lastVoiceMeal;
    public VidaConversation() { this(Clock.systemDefaultZone()); }
    public VidaConversation(Clock clock) { this.clock = clock; }

    /**
     * @param knownExercise dice si un texto coincide con un ejercicio ya registrado; las consultas
     *                      de historial solo se capturan entonces, para no secuestrar otras charlas
     *                      («cómo voy con el trabajo»).
     */
    public static boolean handles(String input, java.util.function.Predicate<String> knownExercise) {
        if (input == null || input.length() > 300) return false;
        if ((explicitMutation(input) && menuEdit(input) != null) || MENU_READ.matcher(input.trim()).matches()) return true;
        String t = normalize(input);
        if (t.isEmpty()) return false;
        Matcher history = HISTORY.matcher(t);
        if (history.matches()) return knownExercise != null && knownExercise.test(history.group(1));
        if (TODAY.matcher(t).matches() || WEEK.matcher(t).matches() || SCHEDULE.matcher(t).matches()
                || HELP.matcher(t).matches()) return true;
        return explicitMutation(input) && (SET.matcher(t).matches() || SLEEP.matcher(t).matches()
                || MEAL.matcher(t).matches() || BLOCK.matcher(t).matches() || REMOVE_BLOCK.matcher(t).matches()
                || CLEAR.matcher(t).matches() || UNDO.matcher(t).matches());
    }

    /** Coincidencia exacta o parcial con un ejercicio del registro. */
    public static boolean knows(VidaLog log, String query) { return !matchingExercises(log, query).isEmpty(); }

    /** Raw input still carries ambiguity that normalize() would strip. */
    static boolean explicitMutation(String input) {
        return input != null && input.length() <= 300 && !input.contains("?") && !input.contains("¿")
                && input.indexOf('"') < 0 && !input.contains("«") && !input.contains("»")
                && !input.contains("“") && !input.contains("”") && !input.contains("‘") && !input.contains("’")
                && input.codePoints().noneMatch(c -> (Character.isISOControl(c) && c != 9)
                    || Character.getType(c) == Character.FORMAT
                    || Character.getType(c) == Character.LINE_SEPARATOR
                    || Character.getType(c) == Character.PARAGRAPH_SEPARATOR);
    }

    public Response handle(String input, VidaLog log) {
        if (log == null) throw new IllegalArgumentException("Falta el registro actual.");
        if (input == null || input.length() > 300) return same(HELP_TEXT);
        Matcher edit = menuEdit(input);
        if (edit != null && explicitMutation(input)) return invalidateUndoOnChange(editMenu(log, edit));
        Matcher query = MENU_READ.matcher(input.trim());
        if (query.matches()) return readMenu(log, query);
        String t = normalize(input);
        LocalDate today = LocalDate.now(clock);
        Matcher m;
        if (HELP.matcher(t).matches()) return same(HELP_TEXT);
        if (TODAY.matcher(t).matches()) return same(today(log, today));
        if (WEEK.matcher(t).matches()) return same(week(log, today));
        if (SCHEDULE.matcher(t).matches()) return same(schedule(log));
        if ((m = HISTORY.matcher(t)).matches()) return same(history(log, m.group(1)));
        if (!explicitMutation(input)) return same("No he cambiado tu registro de Vida. Indica una petición concreta.");
        if (CLEAR.matcher(t).matches()) { clearUndo(); return new Response("He borrado todos tus datos de Vida de este móvil.", null, true); }
        if (UNDO.matcher(t).matches()) return undo(log, today);
        if ((m = SLEEP.matcher(t)).matches()) return invalidateUndoOnChange(sleep(log, today, m));
        if ((m = BLOCK.matcher(t)).matches()) return invalidateUndoOnChange(block(log, m));
        if ((m = REMOVE_BLOCK.matcher(t)).matches()) return invalidateUndoOnChange(removeBlock(log, m.group(1)));
        if ((m = MEAL.matcher(t)).matches()) return meal(log, today, m);
        if ((m = SET.matcher(t)).matches()) return set(log, today, m);
        return same(HELP_TEXT);
    }

    // ---------------------------------------------------------------- registros

    private static Response editMenu(VidaLog log, Matcher request) {
        int day = menuDay(request.group(2));
        String selector = normalize(request.group(1)), dish = request.group(3).trim();
        if (dish.length() < 2 || !dish.codePoints().anyMatch(Character::isLetter))
            return same("No he cambiado el menú. Dime el nombre del plato.");
        String kind = menuKind(selector);
        if (kind == null) {
            String phrase = " " + selector + " ";
            if (selector.length() < 3)
                return same("No he cambiado el menú. Dime qué comida del día quieres cambiar.");
            for (String candidate : VidaPlanner.MEAL_KINDS) {
                String saved = normalize(VidaPlanner.planned(log, day, candidate));
                if (!(" " + saved + " ").contains(phrase)) continue;
                if (kind != null)
                    return same("Hay más de una coincidencia. Dime qué comida quieres cambiar: desayuno, comida, merienda o cena.");
                kind = candidate;
            }
            if (kind == null)
                return same("No encontré ese plato el " + menuDayLabel(day) + ". No he cambiado el menú.");
        }
        String slot = "el " + menuDayLabel(day) + ", " + kind + ": " + dish;
        if (dish.equals(VidaPlanner.planned(log, day, kind))) return same("Ya estaba así en tu menú: " + slot + ".");
        return new Response("Guardado en Vida, Comidas: " + slot + ".",
                VidaPlanner.setPlanned(log, day, kind, dish), false);
    }

    private static Response readMenu(VidaLog log, Matcher query) {
        int day = menuDay(query.group(3));
        String kind = menuKind(normalize(query.group(1) != null ? query.group(1) : query.group(2)));
        String dish = VidaPlanner.planned(log, day, kind);
        if (dish == null) return same("No hay ningún plato previsto para " + kind + " el " + menuDayLabel(day) + ".");
        return same("El " + menuDayLabel(day) + ", " + kind + ": " + dish + ".");
    }

    private static int menuDay(String day) { return Arrays.asList(DAYS).indexOf(normalize(day)) + 1; }
    private static String menuDayLabel(int day) { return VidaPlanner.dayName(day); }

    private static String menuKind(String word) {
        switch (word) {
            case "desayuno": case "desayunar": return "desayuno";
            case "comida": case "almuerzo": case "comer": case "almorzar": return "comida";
            case "merienda": case "merendar": return "merienda";
            case "cena": case "cenar": return "cena";
            default: return null;
        }
    }

    private Response set(VidaLog log, LocalDate today, Matcher m) {
        String exercise = capitalize(m.group(1).trim());
        double kg = Double.parseDouble(m.group(2).replace(',', '.'));
        int reps = Integer.parseInt(m.group(3));
        if (kg <= 0 || kg > 1000 || reps <= 0) return same("No he guardado esa serie: el peso o las repeticiones no son válidos.");
        String date = today.toString();
        String existing = canonicalExercise(log, exercise);
        if (existing == null && matchingExercises(log, exercise).size() > 1)
            return same("No he guardado esa serie: hay más de un ejercicio con ese nombre. Indica el nombre completo.");
        String name = existing != null ? existing : exercise;
        int index = 0;
        for (VidaLog.GymSet row : log.sets) if (row.date.equals(date) && sameExercise(row.exercise, name))
            index = Math.max(index, row.setIndex + 1);
        List<VidaLog.GymSet> next = new ArrayList<>(log.sets);
        VidaLog.GymSet added = new VidaLog.GymSet(date, "", name, index, "normal", kg, reps, null, null, "voz",
                "voz|" + date + "|" + LocalTime.now(clock).withNano(0) + "|" + name + "|" + index);
        clearUndo();
        if (log.sets.stream().noneMatch(row -> row.key.equals(added.key))) lastVoiceSet = added;
        next.add(added);
        return new Response("Anotado: " + name + ", serie " + (index + 1) + " — " + fmt(kg) + " kg × " + reps + ".",
                VidaPlanner.syncGymHabit(log.withSets(next)), false);
    }

    private Response sleep(VidaLog log, LocalDate today, Matcher m) {
        int bedH = Integer.parseInt(m.group(1)), wakeH = Integer.parseInt(m.group(4));
        int bedM = minutes(m.group(2), m.group(3)), wakeM = minutes(m.group(5), m.group(6));
        if (bedH > 23 || wakeH > 23 || bedM>59 || wakeM>59) return same("No he guardado el sueño: la hora no es válida.");
        // Hablando, «a las once» es de noche: entre 7 y 12 se interpreta como p. m. si el despertar es antes.
        if (bedH >= 7 && bedH <= 12 && wakeH < bedH) bedH = (bedH + 12) % 24;
        int bed = bedH * 60 + bedM, wake = wakeH * 60 + wakeM;
        int total = Math.floorMod(wake - bed, 24 * 60);
        if (total < 60 || total > 16 * 60) return same("No he guardado el sueño: me salen " + hours(total) + ", ¿puedes decirme las horas con formato 24 h?");
        List<VidaLog.SleepEntry> next = new ArrayList<>();
        for (VidaLog.SleepEntry e : log.sleep) if (!e.date.equals(today.toString())) next.add(e);
        next.add(new VidaLog.SleepEntry(today.toString(), clock(bed), clock(wake), total));
        return new Response("Anotado: dormiste " + hours(total) + " (" + clock(bed) + " → " + clock(wake) + ").", VidaPlanner.syncSleepHabit(log.withSleep(next)), false);
    }

    private Response meal(VidaLog log, LocalDate today, Matcher m) {
        String kind;
        switch (m.group(1)) {
            case "desayunado": kind = "desayuno"; break;
            case "merendado": kind = "merienda"; break;
            case "cenado": kind = "cena"; break;
            default: kind = "comida";
        }
        String text = m.group(2).trim();
        List<VidaLog.Meal> next = new ArrayList<>(log.meals);
        VidaLog.Meal added = new VidaLog.Meal(today.toString(), LocalTime.now(clock).withNano(0).withSecond(0).toString(), kind, text);
        clearUndo();
        if (log.meals.stream().noneMatch(row -> sameMeal(row, added))) lastVoiceMeal = added;
        next.add(added);
        return new Response("Anotado en " + kind + ": " + text + ".", log.withMeals(next), false);
    }

    private Response block(VidaLog log, Matcher m) {
        String title = m.group(1).trim();
        TreeSet<Integer> days = days(m.group(2));
        if (days.isEmpty()) return same("No he entendido los días. Prueba: «los lunes y jueves» o «cada día».");
        int h = Integer.parseInt(m.group(3)), min = m.group(4) == null ? 0 : Integer.parseInt(m.group(4));
        if (h > 23 || min > 59) return same("No he guardado el bloque: la hora no es válida.");
        int duration = 60;
        if (m.group(5) != null) {
            duration = Integer.parseInt(m.group(5));
            if (m.group(6).startsWith("h")) duration *= 60;
        }
        if (duration <= 0 || duration > 16 * 60 || h * 60 + min + duration > 1440)
            return same("No he guardado el bloque: la duración o el final del día no son válidos.");
        String time = clock(h * 60 + min);
        List<VidaLog.Block> next = new ArrayList<>();
        for (VidaLog.Block b : log.blocks) if (!(sameExercise(b.title, title) && days.contains(b.day))) next.add(b);
        for (int d : days) next.add(new VidaLog.Block(capitalize(title), d, time, duration));
        StringBuilder names = new StringBuilder();
        for (int d : days) { if (names.length() > 0) names.append(", "); names.append(DAYS[d - 1]); }
        return new Response("Añadido al horario: " + capitalize(title) + " — " + names + " a las " + time + " (" + duration + " min).",
                log.withBlocks(next), false);
    }

    private Response removeBlock(VidaLog log, String title) {
        List<VidaLog.Block> next = new ArrayList<>();
        for (VidaLog.Block b : log.blocks) if (!sameExercise(b.title, title.trim())) next.add(b);
        if (next.size() == log.blocks.size()) return same("No encuentro «" + title.trim() + "» en tu horario.");
        return new Response("Quitado del horario: " + title.trim() + ".", log.withBlocks(next), false);
    }

    private Response invalidateUndoOnChange(Response response) {
        if (response.changed()) clearUndo();
        return response;
    }
    private void clearUndo() { lastVoiceSet = null; lastVoiceMeal = null; }
    private static boolean sameMeal(VidaLog.Meal a, VidaLog.Meal b) {
        return a.date.equals(b.date) && a.time.equals(b.time) && a.kind.equals(b.kind) && a.text.equals(b.text);
    }
    private Response undo(VidaLog log, LocalDate today) {
        // Never guess that an unrelated manual or imported row was recorded by this session.
        VidaLog.GymSet knownSet = lastVoiceSet;
        VidaLog.Meal knownMeal = lastVoiceMeal;
        clearUndo();
        if (knownSet != null && knownSet.date.equals(today.toString())) {
            List<VidaLog.GymSet> next = new ArrayList<>(log.sets);
            int found = -1;
            for (int i = 0; i < next.size(); i++) {
                VidaLog.GymSet row = next.get(i);
                if (!row.key.equals(knownSet.key)) continue;
                if (found >= 0 || !"voz".equals(row.source)
                        || !row.exercise.equals(knownSet.exercise) || !java.util.Objects.equals(row.kg, knownSet.kg)
                        || !java.util.Objects.equals(row.reps, knownSet.reps)) return same("No puedo confirmar qué anotación deshacer.");
                found = i;
            }
            if (found >= 0) {
                VidaLog.GymSet gone = next.remove(found);
                return new Response("Deshecho: " + gone.exercise + " " + fmt(gone.kg) + " kg × " + gone.reps + ".", VidaPlanner.syncGymHabit(log.withSets(next)), false);
            }
        }
        if (knownMeal != null && knownMeal.date.equals(today.toString())) {
            List<VidaLog.Meal> next = new ArrayList<>(log.meals);
            int found = -1;
            for (int i = 0; i < next.size(); i++) if (sameMeal(next.get(i), knownMeal)) {
                if (found >= 0) return same("No puedo confirmar qué anotación deshacer.");
                found = i;
            }
            if (found >= 0) {
                VidaLog.Meal gone = next.remove(found);
                return new Response("Deshecho: " + gone.kind + " — " + gone.text + ".", log.withMeals(next), false);
            }
        }
        return same("No tengo una anotación por voz de esta sesión que pueda deshacer con seguridad.");
    }

    // ---------------------------------------------------------------- consultas

    private String today(VidaLog log, LocalDate today) {
        StringBuilder out = new StringBuilder("Hoy, " + DAYS[today.getDayOfWeek().getValue() - 1] + ":\n");
        List<VidaLog.Block> blocks=new ArrayList<>(VidaPlanner.blocksOn(log,today));
        blocks.sort(Comparator.comparing(b -> b.time));
        if (blocks.isEmpty()) out.append("• Sin bloques en el horario.\n");
        for (VidaLog.Block b : blocks) out.append("• ").append(b.time).append(" ").append(b.title).append(" (").append(b.minutes).append(" min)\n");
        Map<String, Integer> exercises = new LinkedHashMap<>();
        for (VidaLog.GymSet s : log.sets) if (s.date.equals(today.toString())) exercises.merge(s.exercise, 1, Integer::sum);
        if (!exercises.isEmpty()) {
            out.append("• Gym: ");
            boolean first = true;
            for (Map.Entry<String, Integer> e : exercises.entrySet()) { if (!first) out.append(", "); out.append(e.getKey()).append(" (").append(e.getValue()).append(")"); first = false; }
            out.append("\n");
        }
        for (VidaLog.Meal m : log.meals) if (m.date.equals(today.toString())) out.append("• ").append(capitalize(m.kind)).append(": ").append(m.text).append("\n");
        for (VidaLog.SleepEntry e : log.sleep) if (e.date.equals(today.toString())) out.append("• Anoche dormiste ").append(hours(e.minutes)).append("\n");
        String hint = sleepHint(log, today, blocks);
        if (hint != null) out.append(hint);
        return out.toString().trim();
    }

    private String sleepHint(VidaLog log, LocalDate today, List<VidaLog.Block> blocks) {
        for (VidaLog.SleepEntry e : log.sleep) {
            if (!e.date.equals(today.toString()) || e.minutes >= 6 * 60) continue;
            for (VidaLog.Block b : blocks)
                if (normalize(b.title).contains("gym") || normalize(b.title).contains("entreno"))
                    return "Dormiste poco y hoy tienes gym: baja un poco el peso o el volumen.";
        }
        return null;
    }

    private String week(VidaLog log, LocalDate today) {
        LocalDate from = today.minusDays(6);
        TreeSet<String> gymDays = new TreeSet<>();
        int sets = 0; double volume = 0;
        for (VidaLog.GymSet s : log.sets) {
            LocalDate d = LocalDate.parse(s.date);
            if (d.isBefore(from) || d.isAfter(today)) continue;
            gymDays.add(s.date); sets++; volume += s.volume();
        }
        int sleepDays = 0, sleepTotal = 0;
        for (VidaLog.SleepEntry e : log.sleep) {
            LocalDate d = LocalDate.parse(e.date);
            if (d.isBefore(from) || d.isAfter(today)) continue;
            sleepDays++; sleepTotal += e.minutes;
        }
        int meals = 0;
        for (VidaLog.Meal m : log.meals) { LocalDate d = LocalDate.parse(m.date); if (!d.isBefore(from) && !d.isAfter(today)) meals++; }
        int plannedGym = 0;
        for (VidaLog.Block b : log.blocks) if (normalize(b.title).contains("gym") || normalize(b.title).contains("entreno")) plannedGym++;
        StringBuilder out = new StringBuilder("Últimos 7 días:\n");
        out.append("• Gym: ").append(gymDays.size()).append(gymDays.size() == 1 ? " día" : " días");
        if (plannedGym > 0) out.append(" de ").append(plannedGym).append(" planificados");
        out.append(", ").append(sets).append(" series, ").append(fmt(volume)).append(" kg de volumen.\n");
        out.append("• Sueño: ").append(sleepDays == 0 ? "sin registros" : "media de " + hours(sleepTotal / sleepDays) + " (" + sleepDays + " noches)").append(".\n");
        out.append("• Comidas anotadas: ").append(meals).append(".");
        if (sleepDays > 0 && sleepTotal / sleepDays < 7 * 60) out.append("\nEstás por debajo de 7 horas de media: es lo primero que mejoraría.");
        return out.toString();
    }

    private String schedule(VidaLog log) {
        if (log.blocks.isEmpty()) return "Tu horario está vacío. Prueba: «añade al horario gym los lunes y jueves a las 19:00».";
        List<VidaLog.Block> sorted = new ArrayList<>(log.blocks);
        sorted.sort(Comparator.comparingInt((VidaLog.Block b) -> b.day).thenComparing(b -> b.time));
        StringBuilder out = new StringBuilder("Tu horario semanal:");
        int day = 0;
        for (VidaLog.Block b : sorted) {
            if (b.day != day) { day = b.day; out.append("\n").append(capitalize(DAYS[day - 1])).append(":"); }
            out.append(" ").append(b.time).append(" ").append(b.title).append(" (").append(b.minutes).append(" min);");
        }
        return out.toString();
    }

    private String history(VidaLog log, String query) {
        String name = canonicalExercise(log, query);
        if (name == null && matchingExercises(log, query).size() > 1)
            return "Hay más de un ejercicio con ese nombre. Indica el nombre completo.";
        if (name == null) return "No tengo series de «" + query.trim() + "». Anótalas por voz o compárteme el CSV de Hevy.";
        // Mejor serie (más peso, luego más reps) de cada sesión, por fecha.
        Map<String, VidaLog.GymSet> top = new java.util.TreeMap<>();
        for (VidaLog.GymSet s : log.sets) {
            if (!s.exercise.equals(name) || s.kg == null || s.reps == null || "calentamiento".equals(s.type)) continue;
            VidaLog.GymSet best = top.get(s.date);
            if (best == null || s.kg > best.kg || (s.kg.equals(best.kg) && s.reps > best.reps)) top.put(s.date, s);
        }
        if (top.isEmpty()) return name + ": hay registros pero sin peso y repeticiones (quizá es cardio).";
        List<VidaLog.GymSet> sessions = new ArrayList<>(top.values());
        VidaLog.GymSet record = sessions.get(0);
        for (VidaLog.GymSet s : sessions) if (s.kg > record.kg || (s.kg.equals(record.kg) && s.reps > record.reps)) record = s;
        VidaLog.GymSet last = sessions.get(sessions.size() - 1);
        StringBuilder out = new StringBuilder(name + ": " + sessions.size() + " sesiones.\n");
        out.append("• Mejor serie: ").append(fmt(record.kg)).append(" kg × ").append(record.reps).append(" (").append(record.date).append(").\n");
        out.append("• Última sesión: ").append(fmt(last.kg)).append(" kg × ").append(last.reps).append(" (").append(last.date).append(").");
        String advice = progression(sessions);
        if (advice != null) out.append("\n").append(advice);
        return out.toString();
    }

    /** Sobrecarga progresiva simple: tres sesiones seguidas con el mismo peso y ≥ 8 reps → subir. */
    static String progression(List<VidaLog.GymSet> sessions) {
        if (sessions.size() < 3) return null;
        List<VidaLog.GymSet> last = sessions.subList(sessions.size() - 3, sessions.size());
        double kg = last.get(0).kg;
        for (VidaLog.GymSet s : last) if (s.kg != kg || s.reps < 8) return null;
        double step = kg < 20 ? 1.25 : 2.5;
        return "Llevas 3 sesiones con " + fmt(kg) + " kg y 8 o más reps: prueba " + fmt(kg + step) + " kg en la primera serie.";
    }

    // ---------------------------------------------------------------- utilidades

    static String normalize(String input) {
        if (input == null) return "";
        String t = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        t = FastText.stripMarks(t); // sin tildes ni eñes: «añade» = «anade»
        t = FastText.collapseSpaces(REGEX_3.matcher(REGEX_2.matcher(REGEX_1.matcher(t).replaceFirst("")).replaceAll("")).replaceAll("")).trim();
        for (int i = 0; i < HOUR_WORDS.length; i++) t = t.replaceAll("\\b(a las?) " + HOUR_WORDS[i] + "\\b", "$1 " + (i + 1));
        return t;
    }

    private static TreeSet<Integer> days(String text) {
        TreeSet<Integer> out = new TreeSet<>();
        if (REGEX_4.matcher(text).matches()) { for (int d = 1; d <= 7; d++) out.add(d); return out; }
        if (text.contains("entre semana") || text.contains("laborables")) { for (int d = 1; d <= 5; d++) out.add(d); return out; }
        if (text.contains("fin de semana") || text.contains("findes")) { out.add(6); out.add(7); return out; }
        for (int i = 0; i < DAYS.length; i++) if (text.matches(".*\\b" + DAYS[i] + "s?\\b.*")) out.add(i + 1);
        return out;
    }

    private static java.util.Map<String,String> matchingExercises(VidaLog log, String query) {
        String q = normalize(query);
        java.util.Map<String,String> matches = new LinkedHashMap<>();
        for (VidaLog.GymSet row : log.sets) {
            String name = normalize(row.exercise);
            if (name.equals(q)) {
                java.util.Map<String,String> exact = new LinkedHashMap<>();
                exact.put(name,row.exercise); return exact;
            }
            if (q.length() >= 4 && (name.startsWith(q) || name.contains(" " + q))) matches.putIfAbsent(name,row.exercise);
        }
        return matches;
    }
    private static String canonicalExercise(VidaLog log, String query) {
        java.util.Map<String,String> matches = matchingExercises(log,query);
        return matches.size() == 1 ? matches.values().iterator().next() : null;
    }

    private static boolean sameExercise(String a, String b) { return normalize(a).equals(normalize(b)); }
    private static int minutes(String digits, String word) {
        if(digits!=null)return Integer.parseInt(digits);
        if ("media".equals(word)) return 30;
        if ("cuarto".equals(word)) return 15;
        return 0;
    }
    private static String clock(int minutes) { return String.format(Locale.ROOT, "%02d:%02d", minutes / 60 % 24, minutes % 60); }
    static String hours(int minutes) { return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min"); }
    static String fmt(Double v) {
        if (v == null) return "-";
        return v == Math.rint(v) ? String.valueOf(v.longValue()) : REGEX_5.matcher(String.format(Locale.ROOT, "%.2f", v)).replaceAll("").replace('.', ',');
    }
    private static String capitalize(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    private static Response same(String reply) { return new Response(reply, null, false); }

    /** Para pruebas: día de la semana en español. */
    static String dayName(DayOfWeek d) { return DAYS[d.getValue() - 1]; }
}
