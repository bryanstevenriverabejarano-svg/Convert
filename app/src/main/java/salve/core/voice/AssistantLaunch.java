package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Salve como asistente del móvil: qué lanzamientos abren la voz y cómo pedirlo con palabras. */
public final class AssistantLaunch {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,]");

    public static final String ACTION_ASSIST = "android.intent.action.ASSIST";
    public static final String ACTION_VOICE_COMMAND = "android.intent.action.VOICE_COMMAND";
    /** La palabra de activación «Salve» (WakeWordService); EXTRA_REQUEST lleva lo dicho tras el nombre. */
    public static final String ACTION_WAKE = "salve.action.WAKE_WORD";
    public static final String EXTRA_REQUEST = "salve.extra.WAKE_REQUEST";

    private AssistantLaunch() { }

    /** Botón lateral / gesto (ASSIST) o botón de voz de unos auriculares (VOICE_COMMAND). */
    public static boolean isVoiceLaunch(String action) {
        return ACTION_ASSIST.equals(action) || ACTION_VOICE_COMMAND.equals(action) || ACTION_WAKE.equals(action);
    }

    /** «Hazte mi asistente», «quiero que seas el asistente del móvil»… */
    public static boolean asksToBecomeAssistant(String input) {
        if (input == null || input.length() > 160 || input.contains("?") || input.contains("¿")) return false;
        String t = FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        return t.matches("(?:salve )?(?:hazte|ponte como|configurate como|conviertete en|quiero que seas|puedes ser|se|como te pongo de|como te hago) "
                + "(?:mi |el |la )?(?:asistente|asistenta)(?: digital| del (?:movil|telefono)| predeterminad[oa]| por defecto| de voz)*(?: del (?:movil|telefono))?");
    }

    public static boolean asksHowTo(String input) {
        if (input == null || input.length()>160) return false;
        String t = FastText.foldWords(input, REGEX_1);
        return t.matches("^(?:salve )?como te (?:pongo|hago) de asistente(?: digital| del movil| del telefono| predeterminado| por defecto)*$");
    }

    public static final String HOW_TO = "Para que te abra al mantener pulsado el botón lateral: te abro los ajustes de "
            + "aplicaciones predeterminadas; entra en «Aplicación de asistente digital» y elige Salve. En el Galaxy, en "
            + "Ajustes → Funciones avanzadas → Botón lateral, pon «Mantener pulsado» en «Asistente digital». Así también "
            + "funciona el botón de voz de muchos auriculares Bluetooth. Al abrirme así, entro directamente en la conversación por voz.";
}
