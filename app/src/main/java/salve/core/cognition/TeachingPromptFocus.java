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

    // Only classify an unmistakable promise with ceremonial/framing text and no delivered example
    // or explanation. Unknown sentences make this check abstain rather than reject useful teaching.
    private static final Pattern COURTESY = Pattern.compile(
            "^(?:hola(?: [a-z]+)?|(?:muchas )?gracias|claro(?: que si)?|por supuesto|"
            + "(?:me encanta|me alegra|es un placer) (?:que quieras (?:aprender|comprender|entender)(?: conmigo)?|"
            + "ayudarte(?: a (?:aprender|comprender|entender))?))$");
    private static final Pattern GENERIC_FRAME = Pattern.compile(
            "^.{1,110} (?:es|son) (?:un |una |unos |unas )?(?:conceptos?|principios?|ideas?|temas?) "
            + "(?:fundamental(?:es)?|importante(?:s)?|interesante(?:s)?)(?: para (?:entender|comprender|aprender) [^:;.!?]{1,65})?$");
    private static final Pattern PROMISE = Pattern.compile(
            "^(?:(.+?) y )?(?:te )?(?:(?:lo|la|los|las) )?"
            + "(?:explicare|ensenare|mostrare|ilustrare|describire|abordare|voy a (?:explicar(?:te)?|ensenar(?:te)?|mostrar(?:te)?))"
            + "(?: (?:esto|eso))?(?: (?:con|mediante|usando|en|de|por|a|una|un|el|la|los|las|su|sus|y|e|"
            + "ademas|primero|despues|luego|finalmente|analogia(?:s)?|ejemplo(?:s)?|cotidiana(?:s)?|cotidiano(?:s)?|"
            + "limite(?:s)?|aplicacion(?:es)?|diferente(?:s)?|nuevo(?:s)?|nueva(?:s)?|otro(?:s)?|otra(?:s)?|"
            + "principio(?:s)?|explicacion(?:es)?|clara(?:s)?|claro(?:s)?|sencilla(?:s)?|sencillo(?:s)?|"
            + "breve(?:s)?|forma|manera|paso(?:s)?|frase(?:s)?|oracion(?:es)?|parrafo(?:s)?|dos|tres|cuatro|cinco|seis|[0-9]+))*$");

    /**
     * A high-precision surface check, not a judge of scientific accuracy or completeness.
     * An explicit teaching request must not be presented as complete if the reply only
     * greets and announces the requested explanation. Actual content or uncertain cases pass.
     */
    public static boolean promiseOnly(String input, String draft) {
        if (!relevant(input) || draft == null || draft.length() > 800 || draft.contains(":")) return false;
        String cleaned = FastText.fold(draft).replaceAll("[¡¿,;]", " ");
        boolean promised = false;
        for (String part : cleaned.split("[.!?\\n]+")) {
            String sentence = FastText.collapseSpaces(part).trim();
            if (sentence.isEmpty() || COURTESY.matcher(sentence).matches()
                    || GENERIC_FRAME.matcher(sentence).matches()) continue;
            java.util.regex.Matcher m = PROMISE.matcher(sentence);
            if (!m.matches() || (m.group(1) != null && !GENERIC_FRAME.matcher(m.group(1)).matches()))
                return false;
            promised = true;
        }
        return promised;
    }

    /** Help the model teach a transferable idea, not certify a learned skill or prescribe facts. */
    public static String instruction() {
        return "Entrega ahora la explicación, no anuncies que la harás. Explica el principio y sus límites. Si cabe, usa un ejemplo o analogía, y una aplicación nueva "
                + "o prueba para comprobar si se transfiere. Distingue lo comprobado de una hipótesis; una analogía no es una prueba. "
                + "No afirmes aprendizaje persistente ni guardado sin evidencia.";
    }
}
