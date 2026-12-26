package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
public class ObservedSketchIntentTest {
    @Test public void actualReferenceDrawing() {
        assertTrue(ObservedSketchIntent.requested("Dibuja lo que acabas de ver en la imagen de la Luna que abriste en la NASA. Haz tu propio boceto y comparalo con la imagen original. No busques otra imagen."));
        assertTrue(ObservedSketchIntent.forbidsSearch("No busques otra imagen."));
        assertTrue(ObservedSketchIntent.requested("Haz un boceto de la última imagen."));
        assertTrue(ObservedSketchIntent.forbidsSearch("Dibuja una montaña sin usar internet"));
    }
    @Test public void ordinaryTopicsAndNegationsStaySeparate() {
        assertFalse(ObservedSketchIntent.requested("Dibuja la Luna."));
        assertFalse(ObservedSketchIntent.requested("Describe la última imagen."));
        assertFalse(ObservedSketchIntent.requested("No dibujes la imagen original."));
        assertFalse(ObservedSketchIntent.forbidsSearch("Busca una imagen de la Luna."));
    }
}
