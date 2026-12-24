package salve.core.sensors;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Los sentidos del teléfono como una sola percepción para Salve.
 *
 * {@link SensorSnapshot} cubría cinco lecturas dentro de una sesión pedida a mano. Esto amplía el
 * alcance a todos los sensores físicos habituales (entorno, movimiento, orientación) y al estado del
 * propio dispositivo (energía y sistema), y lo ofrece al modelo como herramienta de solo lectura:
 * una ráfaga breve que mide, se interpreta con unidades y se descarta. No guarda historial, no infiere
 * emociones y no afirma nada que el teléfono no haya medido en ese instante.
 *
 * Sin Android: el servicio {@code SistemaSensorial} entrega los valores; aquí solo se interpretan.
 */
public final class DeviceSenses {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(?:que sensores|cuantos sensores|lista de sensores|tus sensores)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(?:bateria|cargando|enchufad[oa])\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\b(?:almacenamiento|espacio|ram|wifi|conexion|internet|datos|cobertura|red|volumen|brillo|calentando|caliente)\\b.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(?:moviendo|quieto|movimiento|caminando|pasos|giroscopio|acelerometro)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*\\b(?:brujula|rumbo|norte|apunt\\w+|postura|boca|vertical|horizontal|apaisado)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\b(?:luz|oscuro|oscuras|iluminacion|altitud|altura|presion|barometro|humedad|temperatura|magnetico|magnetometro)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("[^a-z0-9 ]+");

    public static final String TOOL = "device.sense";

    public enum Group {
        TODO("todo"), ENTORNO("luz, proximidad, temperatura, humedad, presión, campo magnético"),
        MOVIMIENTO("aceleración, giro, pasos"), ORIENTACION("postura y rumbo de brújula"),
        ENERGIA("batería y carga"), SISTEMA("RAM, almacenamiento, red, volumen, brillo, calor"),
        INVENTARIO("lista de sensores que tiene este teléfono");

        public final String covers;
        Group(String covers) { this.covers = covers; }
    }

    /** Cómo se reduce una muestra a un número. */
    enum Shape { SCALAR, MAGNITUDE, POSTURE }

    /** Sensores físicos reconocidos; {@code type} es la constante {@code android.hardware.Sensor.TYPE_*}. */
    public enum Kind {
        LIGHT(5, Group.ENTORNO, "Luz", "lux", Shape.SCALAR),
        PROXIMITY(8, Group.ENTORNO, "Proximidad", "cm", Shape.SCALAR),
        AMBIENT_TEMPERATURE(13, Group.ENTORNO, "Temperatura ambiente", "°C", Shape.SCALAR),
        HUMIDITY(12, Group.ENTORNO, "Humedad relativa", "%", Shape.SCALAR),
        PRESSURE(6, Group.ENTORNO, "Presión atmosférica", "hPa", Shape.SCALAR),
        MAGNETIC_FIELD(2, Group.ENTORNO, "Campo magnético", "µT", Shape.MAGNITUDE),
        ACCELEROMETER(1, Group.MOVIMIENTO, "Aceleración total (con gravedad)", "m/s²", Shape.MAGNITUDE),
        LINEAR_ACCELERATION(10, Group.MOVIMIENTO, "Aceleración propia (sin gravedad)", "m/s²", Shape.MAGNITUDE),
        GYROSCOPE(4, Group.MOVIMIENTO, "Giro", "rad/s", Shape.MAGNITUDE),
        STEP_COUNTER(19, Group.MOVIMIENTO, "Pasos desde que se encendió el teléfono", "pasos", Shape.SCALAR),
        GRAVITY(9, Group.ORIENTACION, "Postura del teléfono", "", Shape.POSTURE);

        public final int type;
        public final Group group;
        final String label, unit;
        final Shape shape;

        Kind(int type, Group group, String label, String unit, Shape shape) {
            this.type = type; this.group = group; this.label = label; this.unit = unit; this.shape = shape;
        }

        public static Kind of(int androidType) {
            for (Kind kind : values()) if (kind.type == androidType) return kind;
            return null;
        }
    }

    private DeviceSenses() { }

    // ------------------------------------------------------------------ cuándo se ofrece

    private static final Pattern ASKS = Pattern.compile("\\b(?:"
            + "sensor(?:es)?|que (?:percibes|detectas|mides)|tus sentidos|tu entorno|a tu alrededor"
            + "|bateria|cargando|enchufad[oa]"
            + "|(?:cuanta|hay|que|poca|mucha) luz|esta oscuro|a oscuras|iluminacion"
            + "|brujula|rumbo|donde esta el norte|hacia donde (?:apunt\\w+|mir\\w+|estoy mirando)"
            + "|altitud|a que altura|presion|barometro|humedad|proximidad"
            + "|temperatura (?:del|de mi|de tu|de la|aqui|ambiente)|se esta calentando|esta caliente el"
            + "|me estoy moviendo|estoy quieto|estoy en movimiento|estoy caminando|cuantos pasos"
            + "|postura|boca arriba|boca abajo|en vertical|en horizontal|apaisado"
            + "|como esta (?:el|mi|tu) (?:movil|telefono|dispositivo|cuerpo fisico)"
            + "|estado del (?:movil|telefono|dispositivo)"
            + "|almacenamiento|espacio (?:libre|disponible)|ram"
            + "|(?:tengo|hay|tienes) (?:wifi|conexion|internet|datos|cobertura)|estoy conectado|a que red|que red"
            + "|(?:a que|que|cual es el|como esta el) (?:volumen|brillo)"
            + "|campo magnetico|giroscopio|acelerometro|magnetometro"
            + ")\\b");

    private static final Pattern OBSERVE_NOW = Pattern.compile("\\b(?:"
            + "cuant[oa]s?|hay|tengo|tienes|te queda|me queda|queda|disponible|libre"
            + "|que (?:percibes|detectas|mides|sensores|red)|como esta|estado del"
            + "|me estoy|estoy|esta oscuro|a oscuras|donde esta|hacia donde|a que"
            + "|cual es|mide|consulta|lee|comprueba|revisa|dime|detecta"
            + "|tu entorno|tu alrededor|tus sentidos|tus sensores|lista de sensores"
            + "|boca arriba|boca abajo|en vertical|en horizontal|apaisado"
            + ")\\b");

    /** ¿El turno pregunta por algo que el teléfono puede medir? Solo decide si se ofrece; no mide nada. */
    public static boolean offered(String input) {
        String s = normalize(input);
        return !s.isEmpty() && s.length() <= 300 && ASKS.matcher(s).find() && OBSERVE_NOW.matcher(s).find()
                && !s.matches(".*\\b(?:no|nunca|jamas|excepto|sin (?:leer|consultar|medir|usar|acceder))\\b.*");
    }

    public static String description() {
        // Corta a propósito: cada carácter del catálogo se lee en cada inferencia y quita sitio a otras herramientas.
        return "{grupo:'TODO'|'ENTORNO'|'MOVIMIENTO'|'ORIENTACION'|'ENERGIA'|'SISTEMA'|'INVENTARIO'}: mide AHORA con los sensores "
                + "y el estado del teléfono (solo lectura). El grupo lo autoriza la pregunta; si es ambiguo pide aclaración. TODO solo si pide todos los grupos.";
    }

    /** El grupo propuesto por el modelo no confiere autoridad. Un alcance ambiguo se aclara. */
    public static Group resolve(String input, String proposed) {
        return groupFor(input);
    }

    static Group groupFor(String input) {
        String s = normalize(input);
        if (s.isEmpty() || s.length() > 300 || !offered(input)) return null;
        // “Todos los sensores” no autoriza leer el sistema (RAM, red...) ni la energía.
        // TODO abarca esos datos adicionales: solamente una solicitud literal de todos los grupos.
        if (s.matches(".*\\b(?:todos los grupos de sensores|todos los grupos de percepcion|todos los grupos de sentidos)\\b.*")
                && !s.matches(".*\\b(?:no|excepto|sin|menos|solo|solamente)\\b.*")) return Group.TODO;
        boolean inventory = REGEX_1.matcher(s).matches();
        boolean energy = REGEX_2.matcher(s).matches();
        boolean system = REGEX_3.matcher(s).matches() || s.matches(".*\\b(?:como esta (?:el|mi|tu) (?:movil|telefono|dispositivo)|estado del (?:movil|telefono|dispositivo))\\b.*");
        boolean motion = REGEX_4.matcher(s).matches();
        boolean pose = REGEX_5.matcher(s).matches();
        boolean world = REGEX_6.matcher(s).matches() || s.matches(".*\\b(?:tu entorno|a tu alrededor|proximidad)\\b.*");
        int hits = (inventory ? 1 : 0) + (energy ? 1 : 0) + (system ? 1 : 0) + (motion ? 1 : 0) + (pose ? 1 : 0) + (world ? 1 : 0);
        if (hits != 1) return null;
        return inventory ? Group.INVENTARIO : energy ? Group.ENERGIA : system ? Group.SISTEMA : motion ? Group.MOVIMIENTO : pose ? Group.ORIENTACION : Group.ENTORNO;
    }

    /** Recibo explícito: disponer de un sensor o recibir una denegación no equivale a una lectura. */
    public static final class Observation {
        public final boolean measured;
        public final boolean denied;
        public final String text;
        private Observation(boolean measured, boolean denied, String text) {
            this.measured = measured; this.denied = denied; this.text = text;
        }
        public static Observation denied(String reason) { return new Observation(false, true, reason); }
        public static Observation unavailable(String reason) { return new Observation(false, false, reason); }
        public String receipt() {
            return (denied ? "PERCEPCION_DENEGADA" : measured ? "PERCEPCION_REAL (medido ahora, no guardado)" : "PERCEPCION_SIN_LECTURA")
                    + ":\n" + text;
        }
    }

    /** Estados de batería según las constantes de BatteryManager, sin extrapolar desconocidos. */
    public static String batteryCharge(int status) {
        switch (status) {
            case 2: return "cargando";
            case 3: return "descargándose";
            case 4: return "sin cargar";
            case 5: return "llena";
            default: return "estado de carga desconocido";
        }
    }

    /** Ventana de una sola ráfaga; un cierre o pérdida de contexto la invalida irreversiblemente. */
    public static final class CaptureWindow {
        private final long startedNanos;
        private final long durationNanos;
        private final java.util.function.BooleanSupplier context;
        private boolean cancelled;
        public CaptureWindow(long startedNanos, long durationNanos, java.util.function.BooleanSupplier context) {
            this.startedNanos = startedNanos; this.durationNanos = durationNanos; this.context = context;
        }
        public synchronized boolean active(long now) {
            if (cancelled || context == null || Thread.currentThread().isInterrupted()
                    || now < startedNanos || now - startedNanos > durationNanos) {
                cancelled = true; return false;
            }
            try { if (!context.getAsBoolean()) cancelled = true; }
            catch (RuntimeException revoked) { cancelled = true; }
            return !cancelled;
        }
        public synchronized boolean accepts(long sampledAt, long now) {
            return active(now) && sampledAt >= startedNanos && sampledAt <= now;
        }
        public synchronized void cancel() { cancelled = true; }
    }

    // ------------------------------------------------------------------ una percepción

    /** Lo medido en una ráfaga. La rellena el servicio Android y se descarta al devolver el texto. */
    public static final class Perception {
        private final EnumMap<Kind, Boolean> present = new EnumMap<>(Kind.class);
        private final EnumMap<Kind, float[]> samples = new EnumMap<>(Kind.class);
        private final EnumMap<Group, List<String>> facts = new EnumMap<>(Group.class);
        private final List<String> inventory = new ArrayList<>();
        private Float headingDegrees;
        private boolean compassPresent;
        private final EnumMap<Group, List<String>> notices = new EnumMap<>(Group.class);

        /** El teléfono tiene (o no) ese sensor. */
        public synchronized void present(Kind kind, boolean available) { if (kind != null) { present.put(kind, available); if (!available) samples.remove(kind); } }

        /** Última muestra del sensor; valores no finitos o incompletos se ignoran. */
        public synchronized void sample(Kind kind, float[] values) {
            if (kind == null || values == null || !Boolean.TRUE.equals(present.get(kind))) return;
            int needed = kind.shape == Shape.SCALAR ? 1 : 3;
            if (values.length < needed) return;
            float[] copy = new float[needed];
            for (int i = 0; i < needed; i++) {
                if (!Float.isFinite(values[i])) { samples.remove(kind); return; }
                copy[i] = values[i];
            }
            float value = copy[0];
            if (kind.shape == Shape.SCALAR && ((kind == Kind.HUMIDITY && (value < 0 || value > 100))
                    || (kind == Kind.PRESSURE && value <= 0) || (kind == Kind.AMBIENT_TEMPERATURE && value < -273.15f)
                    || (kind != Kind.AMBIENT_TEMPERATURE && value < 0))) { samples.remove(kind); return; }
            if (kind.shape != Shape.SCALAR && !Float.isFinite(magnitude(copy))) { samples.remove(kind); return; }
            samples.put(kind, copy);
        }

        /** La disponibilidad no destruye una muestra válida recibida durante el registro. */
        public synchronized void headingPresent(boolean available) {
            compassPresent = available;
            if (!available) headingDegrees = null;
        }

        /** Rumbo de la parte superior del teléfono, en grados desde el norte magnético. */
        public synchronized void heading(boolean available, float degrees) {
            headingPresent(available);
            if (available && Float.isFinite(degrees)) headingDegrees = ((degrees % 360f) + 360f) % 360f;
        }

        /** Dato del sistema ya medido (batería, RAM, red...), una línea con su unidad. */
        public synchronized void fact(Group group, String line) {
            if (group == null || line == null || line.trim().isEmpty()) return;
            List<String> lines = facts.get(group);
            if (lines == null) facts.put(group, lines = new ArrayList<>());
            if (lines.size() < 32 && line.length() <= 400) lines.add(line.trim());
        }

        public synchronized void notice(Group group, String line) {
            if (group == null || line == null || line.trim().isEmpty()) return;
            List<String> lines = notices.get(group);
            if (lines == null) notices.put(group, lines = new ArrayList<>());
            if (lines.size() < 32 && line.length() <= 400) lines.add(line.trim());
        }

        /** La señal de éxito se deriva de datos válidos en el alcance pedido, no de texto arbitrario. */
        public synchronized Observation observation(Group group) {
            if (group == null) return Observation.denied("Elige un grupo de sensores concreto.");
            boolean data = false;
            for (Kind kind : samples.keySet()) if (group == Group.TODO || kind.group == group) data = true;
            if ((group == Group.ORIENTACION || group == Group.TODO) && headingDegrees != null) data = true;
            if ((group == Group.INVENTARIO || group == Group.TODO) && !inventory.isEmpty()) data = true;
            for (Group g : facts.keySet())
                if ((group == Group.TODO || g == group) && !facts.get(g).isEmpty()) data = true;
            return new Observation(data, false, render(group));
        }

        public synchronized void inventory(String sensorName) {
            if (sensorName != null && !sensorName.trim().isEmpty() && inventory.size() < 80) inventory.add(sensorName.trim());
        }

        public synchronized boolean has(Kind kind) { return samples.containsKey(kind); }

        public synchronized String render(Group wanted) {
            if (wanted == null) return "Sin lecturas: elige un grupo de sensores concreto.";
            Group group = wanted;
            StringBuilder out = new StringBuilder();
            for (Group section : new Group[]{Group.ENTORNO, Group.MOVIMIENTO, Group.ORIENTACION, Group.ENERGIA, Group.SISTEMA}) {
                if (group != Group.TODO && group != section) continue;
                List<String> lines = new ArrayList<>();
                for (Kind kind : Kind.values()) {
                    if (kind.group != section) continue;
                    String line = describe(kind);
                    // En el resumen completo se omiten los sensores que este teléfono no tiene.
                    if (line != null && !(group == Group.TODO && line.endsWith("no disponible en este teléfono."))) lines.add(line);
                }
                if (section == Group.ORIENTACION) {
                    if (headingDegrees != null) lines.add("Rumbo: " + Math.round(headingDegrees) + "° (" + compass(headingDegrees)
                            + "), hacia donde apunta el borde superior del teléfono; orientativo si hay metal o imanes cerca.");
                    else if (group != Group.TODO) lines.add(compassPresent ? "Rumbo: sin lectura en esta ráfaga."
                            : "Rumbo: no disponible en este teléfono.");
                }
                List<String> extra = facts.get(section);
                if (extra != null) lines.addAll(extra);
                List<String> failed = notices.get(section);
                if (failed != null) lines.addAll(failed);
                if (lines.isEmpty()) continue;
                out.append(section.name()).append(": ");
                for (int i = 0; i < lines.size(); i++) out.append(i == 0 ? "" : " ").append(lines.get(i));
                out.append('\n');
            }
            if (group == Group.INVENTARIO || group == Group.TODO) {
                if (!inventory.isEmpty()) {
                    out.append("INVENTARIO: ").append(inventory.size()).append(" sensores");
                    if (group == Group.INVENTARIO) {
                        out.append(": ");
                        for (int i = 0; i < inventory.size(); i++) out.append(i == 0 ? "" : "; ").append(inventory.get(i));
                    }
                    out.append(".\n");
                } else if (group == Group.INVENTARIO) out.append("INVENTARIO: Android no entregó la lista de sensores.\n");
            }
            if (out.length() == 0) return "Sin lecturas: ningún sensor de ese grupo respondió en esta ráfaga.";
            return out.toString().trim();
        }

        private String describe(Kind kind) {
            Boolean available = present.get(kind);
            if (available == null) return null;
            if (!available) return kind.label + ": no disponible en este teléfono.";
            float[] v = samples.get(kind);
            if (v == null) return kind.label + ": sin lectura en esta ráfaga"
                    + (kind == Kind.STEP_COUNTER ? " (necesita permiso de actividad física o dar algún paso)." : ".");
            switch (kind) {
                case LIGHT: return line(kind, v[0], light(v[0]));
                case PROXIMITY: return line(kind, v[0], v[0] < 1f ? "algo tapa el sensor (mano, bolsillo o boca abajo)" : "despejado");
                case PRESSURE: return line(kind, v[0], "≈ " + Math.round(altitudeMeters(v[0]))
                        + " m de altitud con atmósfera estándar; orientativo, cambia con el tiempo");
                case MAGNETIC_FIELD: {
                    float m = magnitude(v);
                    return line(kind, m, m > 100f ? "muy alto: imán o metal cerca" : m < 20f ? "muy bajo: apantallado" : "normal para el campo terrestre");
                }
                case ACCELEROMETER: return line(kind, magnitude(v), null);
                case LINEAR_ACCELERATION: return line(kind, magnitude(v), movement(magnitude(v)));
                case GYROSCOPE: { float g = magnitude(v); return line(kind, g, g < .05f ? "sin girar" : g < 1f ? "girando despacio" : "girando rápido"); }
                case STEP_COUNTER: return kind.label + ": " + Math.round(v[0]) + ".";
                case GRAVITY: return kind.label + ": " + posture(v[0], v[1], v[2]) + ".";
                default: return line(kind, v[0], null);
            }
        }

        private static String line(Kind kind, float value, String meaning) {
            return kind.label + ": " + String.format(Locale.ROOT, value >= 100f ? "%.0f" : "%.1f", value) + " " + kind.unit
                    + (meaning == null ? "" : " (" + meaning + ")") + ".";
        }
    }

    // ------------------------------------------------------------------ interpretación (pura)

    static float magnitude(float[] v) { return (float) Math.sqrt((double) v[0] * v[0] + (double) v[1] * v[1] + (double) v[2] * v[2]); }

    static String light(float lux) {
        if (lux < 10f) return "a oscuras";
        if (lux < 200f) return "luz tenue de interior";
        if (lux < 2000f) return "interior bien iluminado";
        if (lux < 20000f) return "exterior nublado o a la sombra";
        return "pleno sol";
    }

    static String movement(float metersPerSecondSquared) {
        if (metersPerSecondSquared < .3f) return "aceleración propia baja; no prueba inmovilidad";
        if (metersPerSecondSquared < 1.5f) return "movimiento suave";
        return "movimiento brusco";
    }

    /** Fórmula barométrica internacional con 1013,25 hPa al nivel del mar. */
    static float altitudeMeters(float hPa) {
        if (!(hPa > 0)) return Float.NaN;
        return (float) (44330.0 * (1.0 - Math.pow(hPa / 1013.25, 1.0 / 5.255)));
    }

    /** Postura según la gravedad en los ejes del teléfono (x a la derecha, y hacia arriba, z saliendo de la pantalla). */
    static String posture(float gx, float gy, float gz) {
        float g = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (!(g > 1f)) return "en caída libre o sin gravedad medible";
        float x = gx / g, y = gy / g, z = gz / g;
        if (z > .85f) return "tumbado boca arriba (pantalla hacia el techo)";
        if (z < -.85f) return "tumbado boca abajo (pantalla hacia el suelo)";
        if (y > .7f) return "en vertical";
        if (y < -.7f) return "en vertical, cabeza abajo";
        if (Math.abs(x) > .7f) return "apaisado, apoyado sobre su lado " + (x > 0 ? "izquierdo" : "derecho");
        return "inclinado, como en la mano";
    }

    static String compass(float degrees) {
        String[] names = {"norte", "noreste", "este", "sureste", "sur", "suroeste", "oeste", "noroeste"};
        return names[Math.round((((degrees % 360f) + 360f) % 360f) / 45f) % 8];
    }

    static String normalize(String value) {
        if (value == null) return "";
        return FastText.collapseSpaces(REGEX_7.matcher(FastText.stripMarks(Normalizer.normalize(value, Normalizer.Form.NFD))
                .toLowerCase(Locale.ROOT)).replaceAll(" ")).trim();
    }
}
