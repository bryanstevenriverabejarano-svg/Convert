package salve.core.cognition;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.conversation.ChatMessage;
import salve.core.devicecontrol.AppActionCommand;
import salve.core.text.FastText;

/**
 * Frases cortas que solo se entienden por el contexto: «dale», «ponla», «léemelo», «¿qué pone aquí?».
 * Salve las relaciona con lo que acaba de pasar (la música que Bryan le pidió hace un momento) o con
 * la app que tiene delante (Spotify abierto → «dale» es darle al play). Lógica pura; devuelve la
 * frase completa equivalente para los reconocedores de siempre, o null si no hay contexto claro.
 */
public final class ContextualIntent {
    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9 ]");
    private static final Pattern CALL = Pattern.compile("^(?:oye |hola |venga |vale )?(?:salve )?");
    private static final Pattern GO = Pattern.compile(
            "^(?:venga )?(?:dale|dale ahi|dale ya|dale tu|dale a eso|ponla|ponlo|ponmela|ponmelo|reproducela|reproducelo"
                    + "|esa|esa misma|hazlo|adelante|ponla ya|pon eso)$");
    private static final Pattern READ_THIS = Pattern.compile(
            "^(?:leemelo|leelo|leemela|lee esto|leeme esto|que pone aqui|que dice aqui|que pone|que dice esto|que pone esto"
                    + "|que es esto|que sale aqui|que me pone)$");
    /** Cuántos mensajes hacia atrás puede llegar la referencia («ponla» tras pedir una canción). */
    static final int LOOKBACK = 6;

    private ContextualIntent() { }

    /**
     * @param history conversación reciente; su último elemento es este mismo mensaje.
     * @param userApp paquete de la app que Bryan tenía delante (nunca su contenido), o null.
     */
    public static String resolve(String input, List<ChatMessage> history, String userApp) {
        String t = normalize(input);
        if (t.isEmpty() || t.split(" ").length > 5) return null;
        if (GO.matcher(t).matches()) {
            String music = recentMusicRequest(history);
            if (music != null) return music;
            if (isMusicApp(userApp)) return "dale play";
            return null;
        }
        if (READ_THIS.matcher(t).matches() && userApp != null) return "léeme la pantalla";
        return null;
    }

    /** La última petición de música de Bryan en los mensajes recientes (para volver a pedirla tal cual). */
    static String recentMusicRequest(List<ChatMessage> history) {
        if (history == null || history.size() < 2) return null;
        int last = history.size() - 1;
        for (int i = last - 1; i >= Math.max(0, last - LOOKBACK); i--) {
            ChatMessage m = history.get(i);
            if (m.getRole() != ChatMessage.Role.USER) continue;
            AppActionCommand action = AppActionCommand.parse(m.getContent());
            if (action == null) continue;
            switch (action.type) {
                case MUSIC: case LIKED: case PLAYLIST: return m.getContent();
                default: return null; // otra orden más reciente: «dale» ya no se refiere a la música
            }
        }
        return null;
    }

    static boolean isMusicApp(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.spotify.music") || p.contains("youtube.music") || p.contains("deezer")
                || p.contains("soundcloud") || p.contains("amazon.mp3") || p.contains("apple.android.music");
    }

    static String normalize(String value) {
        if (value == null) return "";
        String t = FastText.collapseSpaces(NON_WORD.matcher(FastText.stripMarks(Normalizer.normalize(
                value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        return CALL.matcher(t).replaceFirst("").replaceFirst(" (?:por favor|porfa|salve)$", "").trim();
    }
}
