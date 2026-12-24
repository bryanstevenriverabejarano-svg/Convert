package salve.core.mind;

import java.text.Normalizer;
import java.util.Locale;
import salve.core.text.FastText;

/** Órdenes explícitas de Bryan sobre el estado interno. Coincidencia exacta, no palabras sueltas. */
public final class MindCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,;:]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("^\\s*salve\\s+");

    public enum Action { CHESS_REPORT, CHESS_TRANSFER, REOPEN, INTERESTS, CONTINUITY, AUDIT, COMPARE_CODE, COMPARE_CREATIVE, COMPARE_RESEARCH, COMPARE_CHAT, COMPARE_DAILY, COMPARE_MATH, COMPARE_LOGIC, RESULTS, RESET, DISPUTES, DESCRIBE, ACCEPT_NARRATIVE, REJECT_NARRATIVE, PAUSE, RESUME, DREAM_NOW, EXPORT,
        RESTORE_NARRATIVE, SELF_DISCOVER_NOW, IDENTITY_AUTONOMY_ON, IDENTITY_AUTONOMY_OFF, WHAT_I_DID }

    private MindCommand() {}

    public static boolean laboratory(String input) {
        Action a = parse(input);
        return a != null && a.name().startsWith("COMPARE_") || a == Action.REOPEN || a == Action.INTERESTS
                || a == Action.AUDIT || a == Action.CONTINUITY || a == Action.RESULTS
                || a == Action.RESET || a == Action.DISPUTES || a == Action.CHESS_REPORT || a == Action.CHESS_TRANSFER;
    }

    public static Action parse(String input) {
        if(input==null||input.length()>400||input.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))return null;
        String raw=input.trim();
        if(raw.startsWith("\"")||raw.startsWith("«")||raw.startsWith("“")||raw.startsWith("'")||raw.startsWith("`"))return null;
        String t = normalize(input);
        // Keep exact read-only questions, never convert a question into a mutation.
        if((raw.contains("?")||raw.contains("¿"))&&!t.matches("(?:que|como|en que) .+"))return null;
        if (t.matches("reabre hipotesis b[1-9][0-9]{0,15}")) return Action.REOPEN;
        switch (t) {
            case "analiza tus partidas": case "que aprendiste del ajedrez": case "muestrame tus partidas": return Action.CHESS_REPORT;
            case "transfiere lo aprendido del ajedrez": case "investiga el aprendizaje del ajedrez": return Action.CHESS_TRANSFER;
            case "revisa tus intereses": return Action.INTERESTS;
            case "revisa tu continuidad": return Action.CONTINUITY;
            case "revisa tus fallos": return Action.AUDIT;
            case "compara tus estrategias de programacion": return Action.COMPARE_CODE;
            case "compara tus estrategias de creatividad": return Action.COMPARE_CREATIVE;
            case "compara tus estrategias de investigacion": return Action.COMPARE_RESEARCH;
            case "compara tus estrategias de conversacion": return Action.COMPARE_CHAT;
            case "compara tus estrategias de vida diaria": return Action.COMPARE_DAILY;
            case "compara tus estrategias": case "compara tus estrategias de logica": return Action.COMPARE_LOGIC;
            case "compara tus estrategias de calculo": return Action.COMPARE_MATH;
            case "muestrame tus experimentos": case "resultados del laboratorio": return Action.RESULTS;
            case "restablece tus estrategias de razonamiento": return Action.RESET;
            case "revisa tus contradicciones": return Action.DISPUTES;
            case "tu mente": case "estado de tu mente": case "que hay en tu mente": case "en que has pensado":
            case "que has pensado": case "que has estado pensando": case "que crees de ti": case "que crees sobre ti":
            case "muestrame tu mente": case "tu modelo interno":
                return Action.DESCRIBE;
            case "acepta tu nueva identidad": case "acepta tu nueva narrativa":
                return Action.ACCEPT_NARRATIVE;
            case "rechaza tu nueva identidad": case "rechaza tu nueva narrativa":
                return Action.REJECT_NARRATIVE;
            case "pausa tu mente": case "deja de pensar":
                return Action.PAUSE;
            case "reanuda tu mente": case "vuelve a pensar":
                return Action.RESUME;
            case "suena ahora": case "consolida tus recuerdos": case "duerme y consolida":
                return Action.DREAM_NOW;
            case "exporta tu mente": case "exporta tu mente para entrenar":
                return Action.EXPORT;
            case "recupera tu narrativa anterior": case "vuelve a tu narrativa anterior": case "recupera tu identidad anterior":
                return Action.RESTORE_NARRATIVE;
            case "examinate": case "descubre quien eres": case "busca quien eres": case "piensa en quien eres":
            case "conocete a ti misma": case "analizate":
                return Action.SELF_DISCOVER_NOW;
            case "decide tu quien eres": case "toma el control de quien eres": case "elige tu propia identidad":
            case "activa tu autonomia de identidad":
                return Action.IDENTITY_AUTONOMY_ON;
            case "no cambies tu identidad sin preguntarme": case "desactiva tu autonomia de identidad":
                return Action.IDENTITY_AUTONOMY_OFF;
            case "que has hecho": case "que has hecho hoy": case "que sabes hacer": case "como sabes lo que haces":
            case "que has hecho tu": case "tu registro de acciones":
                return Action.WHAT_I_DID;
            default:
                return null;
        }
    }

    public static String reopenId(String input) {
        return parse(input) == Action.REOPEN ? normalize(input).substring("reabre hipotesis ".length()) : null;
    }

    static String normalize(String value) {
        if (value == null) return "";
        return FastText.collapseSpaces(REGEX_2.matcher(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).replaceAll(" "))
                .trim();
    }
}
