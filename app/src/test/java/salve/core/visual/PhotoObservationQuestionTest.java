package salve.core.visual;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoObservationQuestionTest {
    @Test public void actualCameraAndFollowup() {
        assertTrue(PhotoObservationQuestion.matches("Que es ??"));
        assertTrue(PhotoObservationQuestion.matches("Describeme lo que evws en la foto del chat"));
        assertTrue(PhotoObservationQuestion.matches("¿Qué ves?"));
        assertTrue(PhotoObservationQuestion.matches("Describe esta foto."));
    }
    @Test public void attachmentSuppliesMissingReference() {
        String q = "Describe las tres formas y colores de izquierda a derecha y lee el texto negro.";
        assertTrue(PhotoObservationQuestion.matchesAttached(q));
        assertFalse(PhotoObservationQuestion.matches(q));
        assertFalse(PhotoObservationQuestion.matchesAttached("Guarda el objeto"));
    }
    @Test public void concreteVisualQuestions() {
        assertTrue(PhotoObservationQuestion.matches("¿Qué pone en la etiqueta?"));
        assertTrue(PhotoObservationQuestion.matches("Lee el texto de la imagen"));
        assertTrue(PhotoObservationQuestion.matches("¿De qué color es el envase?"));
    }
    @Test public void notActionsOrMemory() {
        assertFalse(PhotoObservationQuestion.matches("Guarda la foto"));
        assertFalse(PhotoObservationQuestion.matches("Dime qué recuerdas de mi familia en la foto"));
        assertFalse(PhotoObservationQuestion.matches("Describe esta foto y envía el resultado"));
        assertFalse(PhotoObservationQuestion.matches("¿Quién es esta persona en la foto?"));
        assertFalse(PhotoObservationQuestion.matches("Analízala en la nube"));
        assertFalse(PhotoObservationQuestion.matches("¿Qué tal estás?"));
        assertFalse(PhotoObservationQuestion.matches(null));
    }
    @Test public void regionalObservationUsesSameDirectPhotoRoute() {
        assertTrue(PhotoObservationQuestion.matches("Amplía la esquina superior de la foto"));
        assertTrue(PhotoObservationQuestion.matches("Haz zoom"));
        assertTrue(PhotoObservationQuestion.matchesAttached("Mira de cerca el texto pequeño"));
        assertFalse(PhotoObservationQuestion.matches("Amplía el informe"));
        assertFalse(PhotoObservationQuestion.matches("Amplía la foto y envía el resultado"));
        assertFalse(PhotoObservationQuestion.matches("Amplía la foto para saber quién es"));
    }
    @Test public void directPromptGroundsAnswerInPixels() {
        String prompt = PhotoObservationQuestion.prompt("¿Qué ves?");
        assertTrue(prompt.contains("píxeles"));
        assertTrue(prompt.contains("No inventes"));
        assertTrue(prompt.endsWith("¿Qué ves?"));
        assertFalse(prompt.contains("TOOL_CATALOG"));
    }
}
