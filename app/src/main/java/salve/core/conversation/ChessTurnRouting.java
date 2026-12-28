package salve.core.conversation;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Recognizes requested chess moves, not legality or a verified board position. */
public final class ChessTurnRouting {
    private ChessTurnRouting() {}
    private static final Pattern MOVE = Pattern.compile(
            "^(?:[a-h][1-8][ -]?[a-h][1-8](?:[qrbn])?|[a-h](?:x[a-h])?[1-8](?:=[qrbn])?|"
            + "[kqrbnrcadt][a-h]?[1-8]?x?[a-h][1-8]|[o0]-[o0](?:-[o0])?)[+#]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED_MOVE = Pattern.compile(
            "^(?:muevo|mover|mueve|juego|jugar|capturo|capturar|captura)(?: (?:mi|el|la|un|una))? "
            + "(?:peon|caballo|alfil|torre|dama|reina|rey)(?: de [a-h][1-8])? (?:a|en) [a-h][1-8](?: por favor)?$");
    private static final Pattern STATUS = Pattern.compile(
            "^(?:como va (?:la|nuestra) partida|como esta el tablero|(?:muestrame|ensename|muestra) (?:el tablero|las jugadas)|"
            + "que jugadas (?:llevamos|hicimos)|estado (?:del ajedrez|de la partida)|"
            + "(?:que|cual es la) posicion (?:del tablero|de la partida))(?: de ajedrez)?$");

    public static boolean move(String input) {
        if (input == null) return false;
        String q = FastText.foldWords(input).replaceFirst("^(?:salve[,]? )", "").replaceFirst("[.!?]+$", "").trim();
        if (q.length() > 90) return false;
        return MOVE.matcher(q).matches() || NAMED_MOVE.matcher(q).matches();
    }
    public static boolean status(String input) {
        String q = FastText.collapseSpaces(FastText.fold(input).replaceAll("[^a-z0-9 ]", " ")).trim()
                .replaceFirst("^salve ", "");
        return STATUS.matcher(q).matches();
    }
}
