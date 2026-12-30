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

    public static boolean causalSufficiency(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && REQUEST.matcher(q).find()
                && CAUSAL_EFFECT.matcher(q).find() && SUFFICIENCY_ASK.matcher(q).find();
    }

    // Conversational comparisons can be epistemic without technical vocabulary.
    // Require an explicit observed contrast, concurrent variation, or matched
    // condition plus a question evaluating the evidence or a future outcome.
    private static final Pattern OBSERVED_CONTRAST = Pattern.compile(
            "\\b(?:observo|observamos|vemos|veo|observaste|observan)\\b[^.!?]{1,130}\\b(?:mas|menos)\\b[^.!?]{1,100}\\b(?:que|frente a)\\b");
    private static final Pattern COVARY = Pattern.compile(
            "\\b(?:cambian|varian|aumentan|disminuyen|se modifican) (?:a la vez|simultaneamente|junt[oa]s|al mismo tiempo)\\b");
    private static final Pattern MATCHED_CONTRAST = Pattern.compile(
            "\\b(?:mism[oa]s?|igual(?:es)?)\\b[^.!?]{1,90}\\bpero\\b[^.!?]{1,90}\\b(?:distint[oa]s?|diferente(?:s)?|mas|menos)\\b");
    private static final Pattern CONTRAST_JUDGMENT = Pattern.compile(
            "\\b(?:que (?:dato|datos|medicion|mediciones|prueba|pruebas) (?:falt\\p{L}*|necesit\\p{L}*)"
            + "|que (?:podria|podriamos|puedo|podemos) concluir|(?:sabes|sabemos|podemos saber) cual|"
            + "(?:que|cual) (?:resultado|efecto) (?:tendria|habria|se observaria)|"
            + "(?:puedo|podemos) (?:asegurar|concluir|afirmar|demostrar|inferir))\\b");

    static boolean experimentalContrast(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && REQUEST.matcher(q).find()
                && !DIRECT_OPERATION.matcher(q).find()
                && CONTRAST_JUDGMENT.matcher(q).find()
                && (OBSERVED_CONTRAST.matcher(q).find()
                    || COVARY.matcher(q).find() || MATCHED_CONTRAST.matcher(q).find());
    }

    private static String experimentalContrastInstruction() {
        return "Distingue lo observado de una predicción aún no medida. Una diferencia observada no identifica por sí sola "
                + "la causa cuando varían varios factores. Controlar un factor no prueba que todos los demás sean iguales. "
                + "Si el caso no da el resultado, no inventes su dirección ni magnitud: formula una hipótesis condicional, "
                + "di qué falta medir y qué comparación permitiría distinguir las explicaciones. Responde la pregunta concreta.";
    }

    // Citation fidelity is an evidence question, not an instruction to open or
    // save documents. Both available and absent originals must be considered.
    private static final Pattern QUOTATION = Pattern.compile(
            "\\b(?:cit(?:a|as|ar|arlo|arla|arlas|arlos|acion|aciones)|entre comillas|comillas|transcribir(?:lo|la)?|reproducir literalmente)\\b");
    private static final Pattern SOURCE_FORM = Pattern.compile(
            "\\b(?:original(?:es)?|resumen(?:es)?|parafrasis|parafrase(?:o|ado|ada)|"
            + "transcripcion(?:es)?|palabras (?:exactas|literales)|texto literal|cita (?:textual|literal)|fuente primaria|grabacion(?:es)?)\\b");
    private static final Pattern QUOTE_ASSESS = Pattern.compile(
            "\\b(?:podemos|podriamos|puedo|puede|pueden|debo|deberia|debemos|deberiamos|podria|"
            + "es (?:correcto|valido|legitimo|fiel|una cita)|seria (?:correcto|valido|fiel)|"
            + "que tipo de cita|diferencia entre|como distinguir|conviene)\\b");

    private static final Pattern QUOTE_NONQUESTION = Pattern.compile("^(?:por favor )?(?:inventa|escribe|escribeme|crea|narra|traduce|repite)\\b");

    static boolean citationFidelity(String input) {
        String q = FastText.foldWords(input);
        return q.length() <= 1200 && REQUEST.matcher(q).find()
                && !QUOTE_NONQUESTION.matcher(q).find()
                && QUOTATION.matcher(q).find() && SOURCE_FORM.matcher(q).find()
                && QUOTE_ASSESS.matcher(q).find();
    }

    // Source monitoring: temporal proximity and chain of custody are evidence
    // properties. Sensory vividness is not a provenance or accuracy test.
    private static final Pattern PROVENANCE_RECORD = Pattern.compile(
            "\\b(?:fotos?|fotografias?|imagenes?|capturas?|audios?|videos?|grabacion(?:es)?|registros?|"
            + "notas?|diarios?|documentos?|informes?|etiquetas?|actas?|testimonios?|fuentes?|archivos?|original(?:es)?)\\b");
    private static final Pattern PROVENANCE_TIME = Pattern.compile(
            "\\b(?:fecha(?:d[oa]s?|s)?|original(?:es)?|contemporane[oa]s?|previas?|posterior(?:es)?"
            + "|despues|mas tarde|dias despues|en el momento|reconstruid[oa]s?|reconstruccion(?:es)?)\\b");
    private static final Pattern DERIVED = Pattern.compile(
            "\\b(?:interpretacion(?:es)?|reconstruccion(?:es)?|resumen(?:es)?|recuerdo(?:s)?"
            + "|hipotesis|inferencias?|explicacion(?:es)?|comentarios?|relato(?:s)?|informes?|analisis)\\b");
    private static final Pattern PROVENANCE_ASSESS = Pattern.compile(
            "\\b(?:fuentes?|procedencia|origen|primari[oa]s?|secundari[oa]s?|"
            + "disting\\p{L}*|separ\\p{L}*|marc\\p{L}*|etiquet\\p{L}*|clasific\\p{L}*|"
            + "demuestr\\p{L}*|demostr\\p{L}*|verific\\p{L}*|contrast\\p{L}*|fiabl\\p{L}*|certeza|credibilidad|exactitud|prueba(?:s)?)\\b");
    private static final Pattern VIVIDNESS = Pattern.compile(
            "\\b(?:vividez|vivid[oa]s?|intensidad|emocion(?:es)?|emocional(?:es)?|sensacion(?:es)?"
            + "|nitidez|sensori(?:al|ales)|conviccion|confianza)\\b");
    private static final Pattern REMEMBERED = Pattern.compile("\\b(?:recuerdos?|memoria|record\\p{L}*)\\b");
    private static final Pattern DIRECT_OPERATION = Pattern.compile(
            "^(?:por favor )?(?:salve[,: ]+)?(?:busca|consulta|recupera|guarda|archiva|borra|"
            + "abre|descarga|adjunta|envia|muestra|muestrame|inventa|escribe|escribeme|crea|narra|traduce|repite)\\b");

    private static final Pattern COMPARISON_ENTITY = Pattern.compile(
            "\\b(?:medicion(?:es)?|lecturas?|registros?|valores?|resultados?|muestras?)\\b");
    private static final Pattern COMPARISON_LIMIT = Pattern.compile(
            "\\b(?:no sabemos si|no consta si|no (?:se )?(?:confirmo|verifico|comprobo) si|"
            + "desconocemos si|sin saber si)\\b[^.!?]{0,100}\\b(?:mism[oa]s? (?:muestras?|objetos?|"
            + "sujetos?|momentos?|unidades?|instrumentos?|condiciones?|lugares?)|comparables?)\\b");

    static boolean memorySourceProvenance(String input) {
        String q = FastText.foldWords(input);
        if (q.length() > 1200 || !REQUEST.matcher(q).find() || DIRECT_OPERATION.matcher(q).find()) return false;
        if (!PROVENANCE_ASSESS.matcher(q).find() && !ASSESS.matcher(q).find()) return false;
        return (PROVENANCE_RECORD.matcher(q).find() && PROVENANCE_TIME.matcher(q).find()
                && DERIVED.matcher(q).find())
                || (REMEMBERED.matcher(q).find() && VIVIDNESS.matcher(q).find())
                || (COMPARISON_ENTITY.matcher(q).find() && COMPARISON_LIMIT.matcher(q).find());
    }

    private static String provenanceInstruction() {
        return "Distingue procedencia, fecha, contenido observado, inferencia e hipótesis. Cuando existan original contemporáneo e "
                + "interpretación posterior, marca cada uno por su naturaleza y enlázalos sin confundirlos. "
                + "La vividez, emoción o confianza no prueban exactitud. Una fecha tampoco garantiza autenticidad: "
                + "evalúa integridad, atribución, límites y corroboración. Diferencias entre registros no prueban cambios del fenómeno: "
                + "comprueba si describen el mismo objeto, momento y medición; conserva las unidades declaradas sin completarlas. "
                + "Reevalúa la conclusión anterior con los datos actuales. No inventes fuentes ni verificaciones.";
    }

    public static boolean relevant(String input) {
        String q = FastText.foldWords(input);
        if (PlanEvidenceFocus.relevant(input) || FictionProvenanceFocus.relevant(input)) return true;
        if (memorySourceProvenance(input) || SensoryEvidenceFocus.relevant(input) || citationFidelity(input) || causalSufficiency(input) || uncontrolledComparison(input) || experimentalContrast(input)) return true;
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
        if (PlanEvidenceFocus.relevant(input) && FictionProvenanceFocus.relevant(input)) return PlanEvidenceFocus.instruction()+" "+FictionProvenanceFocus.instruction();
        if (PlanEvidenceFocus.relevant(input)) return PlanEvidenceFocus.instruction();
        if (FictionProvenanceFocus.relevant(input)) return FictionProvenanceFocus.instruction();
        if (memorySourceProvenance(input)) return provenanceInstruction();
        String sensory = SensoryEvidenceFocus.instruction(input);
        if (sensory != null) return sensory;
        if (uncontrolledComparison(input)) return "Separa la comparación observada de cualquier atribución causal. "
                + "Si el caso declara variables no controladas, no jerarquices causas ni su efecto sin evidencia; "
                + "explica qué control o comparación adicional permitiría distinguirlas. Reevalúa los datos, no la respuesta previa.";
        if (experimentalContrast(input)) return experimentalContrastInstruction();
        if (citationFidelity(input)) return "Distingue cita literal y resumen o paráfrasis: las palabras exactas requieren el original verificable. "
                + "Si sólo existe una síntesis, atribúyela como tal, sin presentarla como palabras textuales. "
                + "Si el texto literal está disponible, respeta sus límites y atribución. Responde la pregunta y comprueba que tu conclusión concuerda con tu explicación.";
        if (!causalSufficiency(input)) return instruction();
        return "Evalúa si lo observado permite inferir causalidad o sólo asociación. "
                + "Indica comparación, controles o alternativas que faltan si procede. Reevalúa datos actuales: "
                + "una respuesta previa no es prueba. No afirmes memoria persistente sin recibo.";
    }

}
