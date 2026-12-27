package salve.core.cognition;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Detects an explicit epistemic question with a stated evidence limit or tension.
 * This is a prompt focus, not a truth classifier, source adjudicator, or tool permission.
 */
public final class EpistemicPromptFocus {
    private EpistemicPromptFocus() { }

    private static final Pattern CLAIM = Pattern.compile(
            "\\b(?:conclusion(?:es)?|hipotesis|teorias?|interpretacion(?:es)?|resultados?|afirmacion(?:es)?"
            + "|explicacion(?:es)?|prediccion(?:es)?|inferencias?|causas?|version(?:es)?)\\b");
    private static final String EVIDENCE_WORD = "(?:datos|evidencias?|pruebas?|observacion(?:es)?|medicion(?:es)?|experimentos?|fuentes?)";
    private static final Pattern EVIDENCE = Pattern.compile("\\b" + EVIDENCE_WORD + "\\b");
    private static final Pattern ASSESS = Pattern.compile(
            "\\b(?:verdad|verdader[oa]s?|ciert[oa]s?|correct[oa]s?|valid[oa]s?|fiables?|real(?:es)?|exact[oa]s?"
            + "|(?:confirm|demostr|verific|comprob|consider|decid|eleg|deduc|conclu|disting|evalu|contrast|"
            + "atribuy|afirm|creer)\\p{L}*)\\b");
    private static final Pattern REQUEST = Pattern.compile(
            "\\?|\\b(?:explica|compara|evalua|contrasta|dime|razona|justifica|analiza)\\b");
    private static final Pattern CONFLICT = Pattern.compile(
            "\\b(?:opuest[oa]s?|contradictori[oa]s?|incompatibles?|discordantes?|discrepan|discrepancia"
            + "|(?:conclusiones|hipotesis|interpretaciones|resultados|explicaciones) (?:distint[oa]s?|diferentes?))\\b");
    private static final Pattern LIMIT = Pattern.compile(
            "\\b(?:sin (?:mas |nuev[oa]s? |suficientes? |otras? )?" + EVIDENCE_WORD
            + "|(?:faltan?|no (?:hay|tenemos|existen|disponemos de|contamos con)) (?:mas |nuev[oa]s? |suficientes? |otras? )?"
            + EVIDENCE_WORD + "|" + EVIDENCE_WORD + " (?:insuficientes?|limitad[oa]s?|incomplet[oa]s?)"
            + "|(?:mism[oa]s?|identic[oa]s?|iguales?) " + EVIDENCE_WORD
            + "|no (?:basta|alcanzan|permiten|sabemos|podemos) (?:para |si |distinguir|determinar|decidir|concluir))\\b");

    private static final Pattern MEASUREMENT = Pattern.compile(
            "\\b(?:medicion(?:es)?|lecturas?|instrumentos?|sensores?|medidores?|registros?|termometros?|balanzas?)\\b");
    private static final Pattern UNCHECKED_MEASUREMENT = Pattern.compile(
            "\\b(?:sin (?:calibracion|calibrar|verificacion|verificar|referencias?|patron|control|comprobar|validacion|contrastar)"
            + "|no (?:sabemos|conocemos) (?:si |la )?(?:calibracion|calibrad[oa]s?|referencia|exactitud)"
            + "|no (?:esta|estan) calibrad[oa]s?)\\b");

    public static boolean relevant(String input) {
        String q = FastText.foldWords(input);
        if (q.length() > 1200 || !ASSESS.matcher(q).find() || !REQUEST.matcher(q).find()) return false;
        return (CLAIM.matcher(q).find() && EVIDENCE.matcher(q).find()
                && (LIMIT.matcher(q).find() || CONFLICT.matcher(q).find()))
                || (MEASUREMENT.matcher(q).find() && UNCHECKED_MEASUREMENT.matcher(q).find());
    }

    /** Preserve room for the model's own provisional judgment; do not prescribe a conclusion. */
    public static String instruction() {
        return "Separa datos, hipótesis y hechos comprobados. No conviertas una explicación posible en hecho necesario. "
                + "Menciona los datos concretos del caso y qué comprobación distinguiría opciones; admite incertidumbre y criterio provisional sin inventar pruebas.";
    }
}
