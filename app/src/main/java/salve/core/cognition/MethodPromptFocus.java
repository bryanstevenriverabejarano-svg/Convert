package salve.core.cognition;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit requests for a measurement or fair-comparison method, not general curiosity. */
public final class MethodPromptFocus {
    private MethodPromptFocus() { }

    private static final Pattern DIRECT_MEASUREMENT = Pattern.compile(
            "\\bcomo (?:medir|medirias|mediriamos|mediremos|mediras)\\b");
    private static final Pattern TEST_METHOD = Pattern.compile(
            "\\bcomo (?:comprobar|comprobarias|comprobariamos|verificar|verificarias|contrastarias|"
            + "distinguirias|controlarias|disenarias|probarias)\\b");
    private static final Pattern COMPARE_METHOD = Pattern.compile(
            "\\bcomo (?:comparar|compararias|comparariamos|compararemos|evaluar|evaluarias|evaluariamos)\\b");
    private static final Pattern MEASURABLE = Pattern.compile(
            "\\b(?:medicion(?:es)?|medidas?|metricas?|medir|mediriamos|condiciones|controles?|experimento|"
            + "prueba controlada|resultado observable|cuanto tardan?|cuanto tardaria|duracion|de manera justa|de forma justa|"
            + "comparacion justa|en igualdad de condiciones|hipotesis|efecto|variables?|influye|resultado)\\b");
    private static final Pattern REQUESTED_MEASURE = Pattern.compile(
            "\\b(?:que|cual) (?:medicion|medida|metrica|prueba|experimento)"
            + "(?: concret[oa]s?| observable(?:s)?| especific[oa]s?)? (?:harias|hariamos|usarias|usariamos|"
            + "tomarias|tomariamos|compararias|comparariamos|medirias|mediriamos|elegirias|"
            + "elegiriamos|aplicarias|aplicariamos|permitiria|permitirian)\\b");
    private static final Pattern REQUESTED_CONTROLS = Pattern.compile(
            "\\bque (?:condiciones|variables|controles) (?:mantendrias|mantendriamos) (?:iguales|constantes)\\b");
    private static final Pattern REQUEST = Pattern.compile(
            "\\?|\\b(?:explica|compara|disena|describe|propone|propon|dime|analiza)\\b");

    public static boolean relevant(String input) {
        String q = FastText.foldWords(input);
        if (q.length() > 1200 || !REQUEST.matcher(q).find()) return false;
        return REQUESTED_MEASURE.matcher(q).find() || REQUESTED_CONTROLS.matcher(q).find()
                || DIRECT_MEASUREMENT.matcher(q).find()
                || ((COMPARE_METHOD.matcher(q).find() || TEST_METHOD.matcher(q).find())
                    && MEASURABLE.matcher(q).find());
    }

    /** Procedure and outcome are selected by the model from the task, not by this instruction. */
    public static String instruction() {
        return "Describe el método: qué resultado observable se pide medir (criterio y unidad si procede), "
                + "qué factor cambia y qué condiciones mantendrías iguales. Distingue la predicción de la medición real.";
    }
}
