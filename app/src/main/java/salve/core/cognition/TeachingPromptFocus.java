package salve.core.cognition;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit learning/teaching and conceptual-transfer requests, not every explanation. */
public final class TeachingPromptFocus {
    private TeachingPromptFocus() { }

    private static final Pattern TEACH = Pattern.compile(
            "\\b(?:ensename|ensenanos|quiero que me ensenes|ayudame a (?:aprender|comprender|entender)|"
            + "quiero (?:aprender|comprender|entender)|me gustaria aprender|puedes ensenarme|podrias ensenarme)\\b");
    private static final Pattern SHOW = Pattern.compile(
            "\\b(?:ensename|ensenanos|ensenarme) (?:una |un |la |el |las |los |tu |tus |mis |mi |esa |ese )?"
            + "(?:fotos?|imagenes?|dibujo(?:s)?|archivo(?:s)?|pantalla|mapa|recuerdos?|chat|registro|galeria|"
            + "informe|lista|perfil|video(?:s)?)\\b");
    private static final Pattern DECLINED = Pattern.compile(
            "\\b(?:no quiero (?:aprender|comprender|entender)|no me ensenes|no me gustaria aprender)\\b");
    private static final Pattern ANALOGY = Pattern.compile(
            "\\b(?:dame|ponme|propon|explica|explicame) (?:una |con una )?analogia\\b"
            + "|\\bexplicame [^.!?]{1,120} con una analogia\\b");
    private static final Pattern PRINCIPLE = Pattern.compile(
            "\\b(?:principio(?:s)?|reglas? general(?:es)?|idea central|concepto(?:s)?|"
            + "abstraer|abstrae|abstraccion|generalizar|generaliza|leccion(?:es)?)\\b");
    private static final Pattern TRANSFER = Pattern.compile(
            "\\b(?:aplicar|aplicarlo|aplicarla|aplicarias|aplicariamos|transferir|transferencia|"
            + "otro (?:tema|contexto|caso|problema|ejemplo)|otra (?:situacion|disciplina)|caso nuevo|"
            + "ejemplo nuevo|situacion nueva|analogia|analogias|generalizar|generaliza)\\b");
    private static final Pattern REQUEST = Pattern.compile(
            "\\?|\\b(?:explica|explicame|dime|describe|abstrae|generaliza|muestrame|propon|propone|dame)\\b");

    public static boolean relevant(String input) {
        String q = FastText.foldWords(input);
        if (q.length() > 1200 || SHOW.matcher(q).find() || DECLINED.matcher(q).find()) return false;
        return TEACH.matcher(q).find() || ANALOGY.matcher(q).find()
                || (PRINCIPLE.matcher(q).find() && TRANSFER.matcher(q).find() && REQUEST.matcher(q).find());
    }

    /** Help the model teach a transferable idea, not certify a learned skill or prescribe facts. */
    public static String instruction() {
        return "Explica el principio y sus límites con claridad. Si cabe, usa un ejemplo o analogía, y una aplicación nueva "
                + "o prueba para comprobar si se transfiere. Distingue lo comprobado de una hipótesis; una analogía no es una prueba. "
                + "No afirmes aprendizaje persistente ni guardado sin evidencia.";
    }
}
