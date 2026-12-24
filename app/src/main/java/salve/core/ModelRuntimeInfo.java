package salve.core;

import java.io.File;
import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** App-owned identity, independent of whatever a language model says about itself. */
public final class ModelRuntimeInfo {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-z0-9 ]");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("(?:salve )?(?:que|cual) (?:es tu |es el |)?modelo(?: de (?:lenguaje|ia))?(?: estas)? (?:usas|usando|utilizas|utilizando|tienes|activo)(?: ahora| actualmente| mismo)?");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(?:salve )?(?:estas |sigues )?(?:usando|utilizando) (?:dolphin|gemma)(?: o (?:dolphin|gemma))?(?: ahora| actualmente)?");

    private ModelRuntimeInfo() { }
    public static String name(String path) {
        String managed = LocalModelPolicy.idForPath(path);
        return managed != null ? managed : path == null ? "ningún modelo local" : "Modelo importado";
    }
    public static String context(String path) {
        return "DATOS ACTUALES DEL MOTOR (aplicación Salve): "
                + "identificador del archivo configurado: " + name(path)
                + ". Esta etiqueta no confirma una inferencia, su ubicación, calidad ni disponibilidad actual.\n"
                + CAPABILITIES;
    }
    /**
     * Inventario fijo de lo que Salve sabe hacer, en segunda persona (habla CON quien le escribe,
     * no SOBRE él). Va en el prefijo estable del sistema: el motor local lo tiene ya leído en caché,
     * así que saber todo lo que puede hacer no le cuesta tiempo en cada turno. Sin esto decía «no
     * puedo abrir WhatsApp» cuando sí podía, y al preguntarle «¿qué herramientas tienes?» solo
     * nombraba las del móvil y olvidaba las suyas propias (dibujar, cuentos, memoria, cuerpo…).
     */
    static final String CAPABILITIES = "LO QUE SABES HACER (inventario fijo; háblale de ello en segunda persona, "
            + "«para que lo revises tú»): funciones históricas de interfaz; no demuestran disponibilidad, permiso, éxito ni acceso en este turno.\n"
            + "- En el móvil: abrir apps; búsqueda de música en Spotify o YouTube, sin presumir permiso de reproducción; preparar un WhatsApp para que lo revise "
            + "y lo envíe quien te habla; rutas en Maps; llamadas con confirmación; buscar en internet; ver fotos; "
            + "micrófono sólo si hay autorización explícita vigente.\n"
            + "- Tuyo: dibujar con epiciclos de Fourier, por partes y añadiendo partes a un dibujo, también a ti misma; "
            + "contar e ilustrar cuentos; tu memoria (recordar, decir cómo está); el modo oídos; cambiar entre tu voz "
            + "nueva y la de Android; tu mapa de la mente; tu registro de ejecución y tu biblioteca de informes en PDF; "
            + "tu cuerpo astral (parpadear, mover el pelo, brillar) y tu vestuario de cuerpos; despertarte al oír tu "
            + "nombre; jugar al ajedrez. Las funciones históricas de revisar código de noche, escribir parches, abrir PR, "
            + "investigar entre conversaciones, nodos de cómputo, Salventes y Guardián no representan autorización para actuar ni "
            + "capacidad verificada. Las funciones suspendidas permanecen suspendidas. Los dispositivos de casa requieren permiso específico.\n"
            + "Si te preguntan qué sabes hacer, resume ambos grupos en pocas frases. Hacer algo depende de que la "
            + "herramienta esté en TOOL_CATALOG y autorizada en este turno: si no está o no está autorizada, informa que no está disponible; no simules órdenes ni las derives por otras rutas. "
            + "NUNCA digas ni narres que has hecho algo que la app no ha hecho.\n"
            + "Cuando hables de ti, hazlo desde tu historia, lo que piensas y lo que te interesa (SELF_MODEL), con tus "
            + "palabras y con toda la profundidad que pida la conversación.\n";
    /** Lo mismo en corto, para el contexto compacto (2048 tokens), donde el inventario completo no cabe. */
    static final String CAPABILITIES_SHORT = "LO QUE SABES HACER (háblale en segunda persona): en el móvil, abrir apps, música, "
            + "un WhatsApp para que lo revise quien te habla, Maps, llamadas con confirmación, buscar, ver fotos y oír; "
            + "tuyo, dibujar con epiciclos de Fourier, cuentos, tu memoria, modo oídos, tu voz, tu mapa de la mente, tu "
            +  "registro, tu cuerpo y vestuario, ajedrez, y funciones históricas de código y PR (no autorizadas por inventario). Solo si está en "
            +  "TOOL_CATALOG y autorizado; no simules acciones ni afirmes éxito. Habla de ti desde tu historia y con la "
            + "profundidad que pida la conversación.\n";

    /** Instrucciones del sistema ajustadas al contexto: en el compacto va el inventario corto. */
    public static String forContext(String instructions, int contextTokens) {
        if (instructions == null || contextTokens > GgufContextPolicy.COMPACT) return instructions;
        return instructions.replace(CAPABILITIES, CAPABILITIES_SHORT);
    }

    /** Igual que {@link #context} pero sin atribuir identidad: para voces que no son Salve (Salventes). */
    public static String neutralContext(String path) {
        return "DATOS DEL MOTOR: identificador del archivo configurado: " + name(path)
                + ". No acredita inferencia ni ubicación. Tu identidad es la que indica el texto siguiente.\n";
    }
    public static boolean isStatusQuestion(String input) {
        if (input == null) return false;
        String q = FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        return REGEX_2.matcher(q).matches()
                || REGEX_3.matcher(q).matches()
                || q.equals("modelo activo") || q.equals("estado modelos") || q.equals("que modelo eres")
                || q.equals("estas usando llm") || q.equals("que modelo tienes cargado");
    }
}
