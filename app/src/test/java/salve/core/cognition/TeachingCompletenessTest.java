package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;

public class TeachingCompletenessTest {
    private static final String S384 = "Salve, sin hablar de los ejemplos anteriores, como explicarias a una persona la diferencia entre observar algo y proponer una hipotesis? Usa un ejemplo sencillo de la vida diaria.";
    private static final String INCOMPLETE = "Observar algo y proponer una hipótesis son dos pasos distintos en el proceso de entender el mundo. Observar es el acto de percibir y registrar los hechos tal como son, sin interpretarlos. Es la recopilación de datos brutos. Por ejemplo, observarías que el césped del jardín de tu vecino está completamente seco y marrón. Eso es un hecho observable.";
    @Test public void actualOmittedSideTriggersReview() {
        assertTrue(SensoryEvidenceFocus.independentExercise(S384));
        assertNotNull(SensoryEvidenceFocus.problem(S384, INCOMPLETE));
    }
    @Test public void fullContrastAndImplicitParaphraseAreNotRejected() {
        assertNull(SensoryEvidenceFocus.problem(S384, INCOMPLETE + " Una hipótesis es una explicación provisional: quizá no haya llovido."));
        assertNull(SensoryEvidenceFocus.problem(S384, INCOMPLETE + " En cambio, que alguien olvidó regarlo es una explicación sin confirmar."));
        assertNull(SensoryEvidenceFocus.problem(S384, "Ves césped marrón; sospechas falta de agua, pero necesitarías comprobarlo."));
    }
    @Test public void novelConceptPairNotHardcoded() {
        String q = "Sin usar los ejemplos anteriores, explica la diferencia entre masa y peso? Usa un ejemplo cotidiano.";
        assertNotNull(SensoryEvidenceFocus.problem(q, "Masa y peso son dos magnitudes diferentes. La masa es la cantidad de materia de una piedra."));
        assertNull(SensoryEvidenceFocus.problem(q, "Masa y peso son dos magnitudes diferentes. La masa es la cantidad de materia de una piedra. El peso es la fuerza gravitatoria sobre esa piedra."));
    }
    @Test public void ordinaryFollowupAndCreativeCasesRemainOrdinary() {
        assertNull(SensoryEvidenceFocus.problem("Explica la diferencia entre observar algo y proponer una hipotesis? Usa un ejemplo sencillo.", INCOMPLETE));
        assertNull(SensoryEvidenceFocus.problem("Continua el ejemplo de antes", INCOMPLETE));
        assertNull(SensoryEvidenceFocus.problem(S384, "Observar algo y proponer una hipótesis son dos ideas distintas. Observar es registrar lo que hay y la otra consiste en buscar una explicación."));
    }
    @Test public void actualS388PromptRequiresSharedExampleButDoesNotAssertSemanticAbsence() {
        String q = "Sin usar los ejemplos anteriores, explica la diferencia entre medir una temperatura y estimar una temperatura? Da un ejemplo cotidiano.";
        String partial = "La diferencia fundamental entre medir una temperatura y estimar una temperatura radica en la precisión y el método utilizado para obtener el valor. Medir una temperatura implica utilizar un instrumento o un método calibrado para obtener una lectura directa y cuantificable del estado térmico de un sistema. Esto se hace con un equipo diseñado para esa función, asegurando una alta fiabilidad. Por otro lado, estimar una temperatura es un proceso donde se calcula o se infiere un valor basado en observaciones parciales, suposiciones o modelos, sin tener un sensor directo o una medición exacta.";
        assertTrue(SensoryEvidenceFocus.independentExercise(q));
        assertTrue(SensoryEvidenceFocus.independentScopeInstruction(q).contains("aplica los dos al mismo ejemplo cotidiano"));
        // Semantic omission is not certifiable by this high-precision surface check.
        assertNull(SensoryEvidenceFocus.incompleteTeachingContrast(q, partial));
        assertNull(SensoryEvidenceFocus.incompleteTeachingContrast(q, "El termómetro marca la temperatura de un café; acercando la mano a la taza solo puedes hacerte una idea de lo caliente que está."));
    }
}
