package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class SketchReferenceDisplayIntentTest {
    @Test public void exactReferenceDisplayIsNotADrawingRequest() {
        assertTrue(SketchReferenceDisplayIntent.requested("Muéstrame en el chat la fotografía exacta que utilizaste como referencia para el dibujo de la casa. No busques otra foto."));
        assertTrue(SketchReferenceDisplayIntent.requested("¿Podrías mostrarme la imagen de referencia que utilizaste para ese boceto?"));
        assertTrue(SketchReferenceDisplayIntent.requested("Enséñame la foto de referencia de lo que dibujaste"));
    }
    @Test public void explicitOtherSubjectDoesNotReplayLatest() {
        assertTrue(SketchReferenceDisplayIntent.matchesLastSubject("Muéstrame la foto de referencia del dibujo de la casa de campo", "casa de campo"));
        assertTrue(SketchReferenceDisplayIntent.matchesLastSubject("Muéstrame la foto de referencia del último dibujo", "casa de campo"));
        assertFalse(SketchReferenceDisplayIntent.matchesLastSubject("Muéstrame la foto de referencia del dibujo de la iglesia", "casa de campo"));
        assertFalse(SketchReferenceDisplayIntent.matchesLastSubject("Muéstrame la foto de referencia del dibujo de la casa de campo roja", "casa de campo"));
    }
    @Test public void unrelatedAndActualDrawRequestsDoNotMatch() {
        assertFalse(SketchReferenceDisplayIntent.requested("Dibuja otra casa usando una foto de referencia para tu dibujo"));
        assertFalse(SketchReferenceDisplayIntent.requested("Muéstrame el dibujo"));
        assertFalse(SketchReferenceDisplayIntent.requested("Muéstrame una foto de una casa"));
        assertFalse(SketchReferenceDisplayIntent.requested("No me muestres la foto de referencia del dibujo"));
        assertFalse(SketchReferenceDisplayIntent.requested("Explícame cómo dibujaste usando foto de referencia"));
    }
}
