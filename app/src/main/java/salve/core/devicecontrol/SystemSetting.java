package salve.core.devicecontrol;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Recognizes explicit Android settings requests. Privileged execution has been retired: guidance only. */
public final class SystemSetting {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9 ]+");

    public static final String TOOL = "device.setting";

    public enum Action {
        WIFI_ON("wifi"),
        WIFI_OFF("wifi"),
        BLUETOOTH_ON("Bluetooth"),
        BLUETOOTH_OFF("Bluetooth"),
        MOBILE_DATA_ON("datos móviles"),
        MOBILE_DATA_OFF("datos móviles"),
        AIRPLANE_ON("modo avión"),
        AIRPLANE_OFF("modo avión"),
        DND_ON("no molestar"),
        DND_OFF("no molestar"),
        BRIGHTNESS_AUTO_ON("brillo automático"),
        BRIGHTNESS_AUTO_OFF("brillo automático"),
        BRIGHTNESS_SET("brillo");
        public final String label;
        Action(String label) { this.label = label; }
    }

    public static final class Command {
        public final Action action;
        /** Solo para BRIGHTNESS_SET: 0..100. */
        public final int value;
        Command(Action action, int value) { this.action = action; this.value = value; }
    }

    private SystemSetting() { }

    /** Compatibility: no shell commands or privileged verification calls are provided. */
    @Deprecated public static String[][] commands(int actionOrdinal, int value) { return null; }
    @Deprecated public static String[] verification(int actionOrdinal) { return null; }

    /** Lo que significa la lectura del sistema, en palabras; nunca afirma más de lo leído. */
    public static String explain(Action action, String read) {
        String v = read == null ? "" : read.trim();
        if (!validRead(action, v)) return action.label + ": Android no devolvió un estado válido; no hay cambio confirmado.";
        switch (action) {
            case BRIGHTNESS_SET: {
                try { return "brillo: nivel " + v + " de 255 (≈ " + Math.round(Integer.parseInt(v) * 100f / 255f) + " %)."; }
                catch (NumberFormatException odd) { return "brillo: el sistema devolvió «" + v + "»."; }
            }
            case DND_ON: case DND_OFF:
                return "no molestar: " + (v.equals("0") ? "desactivado." : "activado.");
            default:
                return action.label + ": " + (v.equals("0") ? "desactivado." : "activado.") + " (el sistema informa " + v + ")";
        }
    }

    private static boolean validRead(Action action, String read) {
        if (read == null) return false;
        if (action == Action.BRIGHTNESS_SET) {
            try { int n = Integer.parseInt(read.trim()); return n >= 1 && n <= 255; }
            catch (RuntimeException invalid) { return false; }
        }
        return action == Action.DND_ON || action == Action.DND_OFF ? read.trim().matches("[0-3]") : read.trim().matches("[01]");
    }

    /** Verification is not equivalent to a command returning exit 0. */
    public enum Verification { MATCHED, DIFFERENT, UNKNOWN }
    public static Verification verify(Command command, String read) {
        if (command == null || !validRead(command.action, read)) return Verification.UNKNOWN;
        int n = Integer.parseInt(read.trim());
        boolean matches;
        if (command.action == Action.BRIGHTNESS_SET)
            matches = Math.abs(n - Math.max(1, Math.round(command.value * 255f / 100f))) <= 1;
        else matches = command.action.name().endsWith("_OFF") ? n == 0 : n != 0;
        return matches ? Verification.MATCHED : Verification.DIFFERENT;
    }

    // ---------------------------------------------------------------- lo que pidió Bryan

    private static final String ON = "(?:activa|enciende|prende|pon|conecta|habilita)(?:me)?";
    private static final String OFF = "(?:desactiva|apaga|quita|desconecta|deshabilita)(?:me)?";
    private static final Pattern NEGATED = Pattern.compile(
            "\\b(?:no|nunca|jamas)\\s+(?:(?:me|te|le|lo|la)\\s+)?(?:actives|enciendas|prendas|pongas|conectes|desactives|apagues|"
            + "quites|desconectes|subas|bajes|cambies|toques)\\b");
    private static final Pattern BRIGHTNESS = Pattern.compile(
            "\\b(?:pon|sube|baja|ajusta|deja)(?:me)? (?:el |tu )?brillo (?:al|a|en) (?:(\\d{1,3})(?: por ciento)?|(maximo|minimo|la mitad))\\b");
    private static final Object[][] SWITCHES = {
            {"(?:el |la )?wi ?fi", Action.WIFI_ON, Action.WIFI_OFF},
            {"(?:el )?bluetooth", Action.BLUETOOTH_ON, Action.BLUETOOTH_OFF},
            {"(?:los )?datos(?: moviles)?", Action.MOBILE_DATA_ON, Action.MOBILE_DATA_OFF},
            {"(?:el )?modo avion", Action.AIRPLANE_ON, Action.AIRPLANE_OFF},
            {"(?:el )?(?:modo )?no molestar", Action.DND_ON, Action.DND_OFF},
            {"(?:el )?brillo automatico", Action.BRIGHTNESS_AUTO_ON, Action.BRIGHTNESS_AUTO_OFF},
    };
    /** Patrones de SWITCHES compilados una vez: [i][0] = apagar, [i][1] = encender. */
    private static final Pattern[][] SWITCH_PATTERNS = new Pattern[SWITCHES.length][];
    static {
        for (int i = 0; i < SWITCHES.length; i++) {
            SWITCH_PATTERNS[i] = new Pattern[]{
                    Pattern.compile("\\b" + OFF + " " + SWITCHES[i][0] + "\\b"),
                    Pattern.compile("\\b" + ON + " " + SWITCHES[i][0] + "\\b")};
        }
    }

    /**
     * El ajuste pedido en este turno, o null si no pidió ninguno (o lo prohibió). Si no es la frase
     * exacta pero su modelo de significado lo entendió («corta el wifi»), vale su frase canónica.
     */
    public static Command parse(String input) {
        Command exact = parseExact(input);
        if (exact != null || input == null || !imperativeSetting(input)) return exact;
        String canonical = salve.core.cognition.ActionMeaning.canonicalFor(input, TOOL);
        return canonical == null ? null : parseExact(canonical);
    }

    /** Solo la frase exacta: lo único que el controlador puede exigir sin que lo elija el modelo. */
    public static boolean offeredExact(String input) { return parseExact(input) != null; }

    static Command parseExact(String input) {
        String s = settingWords(input);
        if (!imperativeSetting(input)) return null;
        Matcher brightness = BRIGHTNESS.matcher(s);
        if (brightness.matches()) {
            int percent = brightness.group(1) != null ? Integer.parseInt(brightness.group(1))
                    : brightness.group(2).equals("maximo") ? 100 : brightness.group(2).equals("minimo") ? 5 : 50;
            return percent > 100 ? null : new Command(Action.BRIGHTNESS_SET, percent);
        }
        for (int i = 0; i < SWITCHES.length; i++) {
            Object[] row = SWITCHES[i];
            if (SWITCH_PATTERNS[i][0].matcher(s).matches()) return new Command((Action) row[2], 0);
            if (SWITCH_PATTERNS[i][1].matcher(s).matches()) return new Command((Action) row[1], 0);
        }
        return null;
    }

    private static String settingWords(String input) {
        if (input == null || input.length() > 200) return "";
        return FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(
                input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)).replace("%", " por ciento")).replaceAll(" ")).trim()
                .replaceFirst("^(?:oye )?salve +", "").replaceFirst("^por favor +", "")
                .replaceFirst(" +por favor$", "");
    }
    private static boolean imperativeSetting(String input) {
        if (input == null || input.indexOf('?') >= 0 || input.indexOf('¿') >= 0 || input.indexOf('"') >= 0
                || input.indexOf('«') >= 0 || input.indexOf('»') >= 0 || input.indexOf('\n') >= 0) return false;
        String s = settingWords(input);
        return !s.isEmpty() && !NEGATED.matcher(s).find()
                && !s.matches(".*\\b(y|o|luego|despues|si|cuando|pero|porque|que)\\b.*")
                && s.matches("^(?:" + ON + "|" + OFF + "|corta(?:me)?|sube|baja|ajusta|deja) +.+");
    }
    public static boolean offered(String input) { return parse(input) != null; }

    public static String description(String input) {
        Command command = parse(input);
        if (command == null) throw new IllegalArgumentException("Sin ajuste pedido.");
        return "{accion:'" + command.action.name() + "'}: ofrece orientación para cambiar " + command.action.label
                + " manualmente en Android. No cambia el sistema ni confirma ningún efecto.";
    }

    /** El modelo nunca convierte «apaga» en «enciende» ni cambia de ajuste. */
    public static Command verified(String input, String proposed) {
        Command expected = parse(input);
        if (expected == null || proposed == null || !expected.action.name().equalsIgnoreCase(proposed.trim()))
            throw new IllegalArgumentException("Ajuste distinto de la petición original.");
        return expected;
    }
}
