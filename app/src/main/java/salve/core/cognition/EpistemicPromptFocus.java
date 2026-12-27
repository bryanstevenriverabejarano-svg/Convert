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

    // Sufficiency can be the question itself, even when the observation is phrased
    // conversationally without the words "evidence" or "data".
    private static final String JUDGMENT = "(?:concluir|afirmar|inferir|demostrar|probar|asegurar|atribuir|decir)";
    private static final Pattern CAUSAL_EFFECT = Pattern.compile(
            "\\b(?:causas?|causan|causalidad|efecto causal|provocan?|producen?|generan?|influyen?|"
            + "hace que|hacen que|se debe a(?:l)?|responsable de|atribuir(?:le)? [^.!?]{1,60} a(?:l)?)\\b");
    private static final Pattern SUFFICIENCY_ASK = Pattern.compile(
            "\\b(?:(?:podemos|podriamos|puedo|se puede|se podria|es posible|es valido|es correcto)"
            + " (?:realmente )?" + JUDGMENT
            + "|(?:hay|tenemos|existe|disponemos de) (?:(?:evidencia|pruebas|datos) suficientes?"
            + "|suficientes? (?:evidencia|pruebas|datos))"
            + "|(?:basta|bastan|es suficiente|son suficientes)[^.!?]{0,48} para " + JUDGMENT
            + "|(?:correlacion|asociacion|observacion|diferencia) (?:demuestra|prueba|implica|garantiza) causalidad)\\b");

    // An explicit absence of experimental control is a distinct form of evidence limitation.
    private static final Pattern UNCONTROLLED = Pattern.compile(
            "\\b(?:no (?:controle|controlamos|controlaron|se controlo|se controlaron|medi|medimos|se midio|se midieron)"
            + "|sin (?:controlar|medir|igualar|ajustar)|(?:variable|variables|factores?) no controlad[oa]s?)\\b");
    private static final Pattern OBSERVATION_JUDGMENT = Pattern.compile(
            "\\b(?:observacion(?:es)?|diferencia|resultado(?:s)?|conclusion(?:es)?|inferencia(?:s)?)\\b");
    private static final Pattern CAUSAL_REASSESSMENT = Pattern.compile(
            "\\b(?:segur[oa]s?|justificad[oa]s?|(?:corrig|rectific|reevalu|atribuy|conclu|infer)\\p{L}*"
            + "|(?:podria|puede|podrian|pueden) (?:deberse|explicarse|influir)|se debe a)\\b");

    static boolean uncontrolledComparison(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && UNCONTROLLED.matcher(q).find()
                && OBSERVATION_JUDGMENT.matcher(q).find()
                && CAUSAL_REASSESSMENT.matcher(q).find()
                && (REQUEST.matcher(q).find() || q.matches(".*\\b(?:corrige|rectifica|reevalua)\\b.*"));
    }

    // A selected fragment can be valid evidence about its contents without establishing
    // completeness. This is cross-modal and only triggers on an explicit scope/sufficiency ask.
    private static final Pattern PARTIAL = Pattern.compile(
            "\\b(?:fragmentos?|extractos?|recortes?|recort(?:a|an|ada|ado|adas|ados|ar)|"
            + "parcial(?:es)?|incomplet[oa]s?|omit(?:e|en|ido|ida|idos|idas|ir)|"
            + "ocult(?:a|an|o|os|as|ar|ado|ada|ados|adas)|exclu(?:ye|yen|ido|ida|idos|idas|ir)|"
            + "solo (?:una |un |la |el )?(?:parte|tramo|muestra|seccion|intervalo|mitad)|"
            + "solo (?:[0-9]+|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|veinte|treinta) (?:segundos?|minutos?|horas?)|"
            + "fuera del? (?:encuadre|registro|campo|extracto|fragmento|intervalo)|"
            + "lo que no (?:se ve|se oye|se registro|se midio|se incluyo|observamos)|"
            + "sin (?:registrar|medir|mostrar|incluir) (?:el resto|todo|la otra parte))\\b");
    private static final Pattern SCOPE_SOURCE = Pattern.compile(
            "\\b(?:" + EVIDENCE_WORD + "|registro(?:s)?|documento(?:s)?|informe(?:s)?|fotografias?|fotos?|"
            + "imagenes?|videos?|entrevistas?|declaracion(?:es)?|transcripcion(?:es)?|grabacion(?:es)?|"
            + "lecturas?|sensores?|muestra(?:s)?|relato(?:s)?|testimonio(?:s)?|conversacion(?:es)?|audios?)\\b");
    private static final Pattern COMPLETENESS_ASK = Pattern.compile(
            "\\b(?:podemos|podriamos|puedo|puedes|se puede|se podria|es posible|es valido|es correcto|"
            + "basta|bastan|es suficiente|son suficientes|alcanza|alcanzan|sirve|sirven|"
            + "permite|permiten|demuestra|demuestran|prueba|prueban)"
            + "[^.!?]{0,110}\\b(?:(?:pruebas?|evidencias?) (?:complet[oa]s?|totales?|definitiv[oa]s?)|"
            + "(?:considerar(?:lo|la)?|tratar(?:lo|la)?|aceptar(?:lo|la)?|dar(?:lo|la)? por)[^.!?]{0,40}\\b"
            + "(?:registro(?:s)?|relato(?:s)?|informe(?:s)?|vision|version(?:es)?) (?:complet[oa]s?|totales?|definitiv[oa]s?)|"
            + "(?:sab(?:er|emos)|conoc(?:er|emos)|afirmar|inferir|concluir|deducir|determinar|"
            + "reconstruir|verificar|confirmar|demostrar|juzgar|asegurar)[^.!?]{0,65}\\b"
            + "(?:todo (?:lo que|el|la)|toda(?:s)? (?:la|las)|todos los|la totalidad|"
            + "por completo|en su totalidad|(?:el|la) (?:evento|situacion|conversacion|proceso|episodio|contexto|periodo) complet[oa]|"
            + "lo que no (?:se ve|se oye|se registro|se midio|se incluyo|observamos)))\\b");

    // A universal negative inferred from explicitly bounded evidence is a scope claim.
    private static final Pattern ABSENCE_ASK = Pattern.compile(
            "\\b(?:puedo|puedes|podemos|podria|podriamos|se puede|cabe|es valido) (?:realmente )?"
            + "(?:afirmar|concluir|inferir|asegurar|deducir|demostrar) [^.!?]{0,85}\\b"
            + "(?:nunca|jamas|nadie|ningun[oa]?|no (?:hay|habia|hubo|existe|existia|ocurrio|sucedio) nada)\\b");

    public static boolean partialEvidenceSufficiency(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && REQUEST.matcher(q).find() && PARTIAL.matcher(q).find()
                && SCOPE_SOURCE.matcher(q).find() && (COMPLETENESS_ASK.matcher(q).find() || ABSENCE_ASK.matcher(q).find());
    }

    public static boolean causalSufficiency(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && REQUEST.matcher(q).find()
                && CAUSAL_EFFECT.matcher(q).find() && SUFFICIENCY_ASK.matcher(q).find();
    }

    public static boolean relevant(String input) {
        String q = FastText.foldWords(input);
        if (causalSufficiency(input) || uncontrolledComparison(input) || partialEvidenceSufficiency(input)) return true;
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
    /** Evaluate the evidence, not the strength of an earlier model statement about it. */
    public static String instruction(String input) {
        if (uncontrolledComparison(input)) return "Separa la comparación observada de cualquier atribución causal. "
                + "Si el caso declara variables no controladas, no jerarquices causas ni su efecto sin evidencia; "
                + "explica qué control o comparación adicional permitiría distinguirlas. Reevalúa los datos, no la respuesta previa.";
        if (!causalSufficiency(input)) {
            if (partialEvidenceSufficiency(input))
                return "Responde directamente si el alcance observado basta. Delimita qué muestra la evidencia, qué queda fuera y qué sólo se infiere. "
                        + "No observar algo en una parte no demuestra su ausencia en el conjunto. No inventes contenido no observado.";
            return instruction();
        }
        return "Evalúa si lo observado permite inferir causalidad o sólo asociación. "
                + "Indica comparación, controles o alternativas que faltan si procede. Reevalúa datos actuales: "
                + "una respuesta previa no es prueba. No afirmes memoria persistente sin recibo.";
    }

}
