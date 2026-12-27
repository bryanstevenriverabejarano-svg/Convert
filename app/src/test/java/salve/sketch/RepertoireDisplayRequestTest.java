package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class RepertoireDisplayRequestTest {
    private static final String ACTUAL="Para una prueba de guardado, ensename un cuadrado sencillo de tu repertorio, sin buscar ni crear otro.";
    private static SketchLibrary withSquare(){
        return SketchLibrary.parse("{\"motifs\":[{\"id\":\"cuadrado\",\"name\":\"cuadrado\",\"words\":[\"cuadrado\"],\"strokes\":[[0,0,500,0,500,500,0,500,0,0]]},{\"id\":\"repertorio\",\"name\":\"repertorio\",\"words\":[\"repertorio\"],\"strokes\":[[0,0,500,500]]},{\"id\":\"concepto\",\"name\":\"composición original\",\"words\":[\"composicion original\"],\"strokes\":[[0,0,500,500]]}]}");
    }
    @Test public void actualNamedDrawingIsNotAbilityCatalog(){
        String subject=RepertoireDisplayRequest.subject("Muestrame el dibujo repertorio.");
        assertEquals("repertorio",subject);
        SketchLibrary.Motif motif=RepertoireDisplayRequest.resolve(subject,withSquare());
        assertNotNull(motif);assertEquals("repertorio",motif.id);
        SketchScene scene=SketchScene.compose(java.util.Collections.singletonList(motif));
        assertEquals("repertorio",scene.title);assertFalse(SketchProtocol.tag(scene).isEmpty());
        assertEquals("rombo inventado",RepertoireDisplayRequest.subject("Muestrame el dibujo rombo inventado."));
        assertNull(RepertoireDisplayRequest.resolve("rombo inventado",withSquare()));
        assertNull(RepertoireDisplayRequest.subject("Muestrame el repertorio."));
        assertNull(RepertoireDisplayRequest.subject("¿Qué dibujos sabes dibujar?"));
        assertEquals(SketchRequest.Kind.LIST,SketchRequest.parse("¿Qué dibujos sabes dibujar?",withSquare()).kind);
        assertNull(RepertoireDisplayRequest.subject("Muestrame el dibujo anterior."));
        assertNull(RepertoireDisplayRequest.subject("No me muestres el dibujo repertorio."));
    }
    @Test public void actualTargetNeverBecomesLastDrawing(){
        String subject=RepertoireDisplayRequest.subject(ACTUAL);
        assertEquals("cuadrado sencillo",subject);
        SketchLibrary.Motif motif=RepertoireDisplayRequest.resolve(subject,withSquare());
        assertNotNull(motif);assertEquals("cuadrado",motif.id);
        assertEquals(1,motif.strokeCount());
        float[] before=motif.stroke(0);
        SketchScene scene=SketchScene.compose(java.util.Collections.singletonList(motif));
        assertEquals("cuadrado",scene.title);
        assertFalse(SketchProtocol.tag(scene).isEmpty());
        assertArrayEquals(before,motif.stroke(0),0f);
    }
    @Test public void absentOrPartialTargetDoesNotSelectNearbyMotif() throws Exception {
        assertNull(RepertoireDisplayRequest.resolve("rombo inexistente",withSquare()));
        assertNull(RepertoireDisplayRequest.resolve("cuadrado azul",withSquare()));
        assertNull(RepertoireDisplayRequest.resolve("cuadrado junto a una composición original",withSquare()));
        assertNull(RepertoireDisplayRequest.resolve("composición inventada",withSquare()));
        assertNull(RepertoireDisplayRequest.resolve("cuadrado sencillo",null));
    }
    @Test public void explicitStoredDisplayAndOtherIntentsAreSeparate(){
        assertEquals("composicion original",RepertoireDisplayRequest.subject("Salve, muéstrame tu composición original de tu repertorio."));
        assertEquals("gato",RepertoireDisplayRequest.subject("Quiero ver un dibujo de un gato de tus dibujos guardados."));
        assertNull(RepertoireDisplayRequest.subject("Dibuja un cuadrado de tu repertorio."));
        assertNull(RepertoireDisplayRequest.subject("No me enseñes un cuadrado de tu repertorio."));
        assertNull(RepertoireDisplayRequest.subject("Enséñame un cuadrado de tu repertorio y crea otro."));
        assertNull(RepertoireDisplayRequest.subject("Muéstrame el último dibujo."));
    }
}
