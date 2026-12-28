package salve.sketch;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class SingleContourPaintRequestTest {
    private static final String[] ACTUAL={
            "Pinta de rojo el interior de la manzana que acabas de dibujar. Muestra el resultado en el chat. No lo guardes en recuerdos.",
            "Pinta la manzana de rojo. Muestra el dibujo pintado en el chat. No lo guardes en recuerdos."};

    @Test public void actualPreviouslyDisplayedFactoryAssetIsFilledWithoutRedrawing() throws Exception {
        SketchScene apple=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        assertNotNull(apple);
        assertEquals(3,apple.strokes.size());
        for(String q:ACTUAL){
            SingleContourPaintRequest request=SingleContourPaintRequest.parse(q);
            assertNotNull(q,request);
            assertEquals("manzana",request.subject);
            assertTrue(request.matches(apple));
            SketchScene preview=request.preview(apple);
            assertNotNull(preview);
            assertTrue(preview.isObservedPreview());
            assertEquals(1,preview.paintRegions.size());
            assertEquals(0xFFFF0000,preview.paintRegions.get(0).argb);
            assertEquals(0,apple.paintRegions.size());
            for(int i=0;i<apple.strokes.size();i++)assertArrayEquals(apple.strokes.get(i),preview.strokes.get(i),0);
            float[] region=preview.paintRegions.get(0).points(),body=apple.strokes.get(0);
            assertEquals(body.length-2,region.length);
            for(int i=0;i<region.length;i+=2){
                assertEquals(body[i]/apple.width,region[i],.0011f);
                assertEquals(body[i+1]/apple.height,region[i+1],.0011f);
            }
            assertSame(preview,TransientSketchPreview.resolve(preview.key));
        }
    }

    private static SketchScene motif(String name,float[][] strokes) {
        SketchLibrary.Motif m=new SketchLibrary.Motif("fixture",name,SketchLibrary.Place.ANY,1f,false,Collections.emptyList(),strokes);
        return SketchScene.compose(Collections.singletonList(m));
    }

    @Test public void transferDifferentObjectAndColorNoGuessingBoundary() {
        SingleContourPaintRequest q=SingleContourPaintRequest.parse("Colorea el cometa de azul.");
        assertNotNull(q);
        float[] diamond={500,100,900,500,500,750,100,500,500,100};
        SketchScene valid=motif("un cometa",new float[][]{diamond,{500,750,650,900}});
        SketchScene filled=q.preview(valid);
        assertNotNull(filled);
        assertEquals(0xFF0000FF,filled.paintRegions.get(0).argb);
        assertNull(q.preview(motif("otra cosa",new float[][]{diamond})));
        assertNull(q.preview(motif("un cometa",new float[][]{{100,100,900,100,900,900,100,900}})));
        assertNull(q.preview(motif("un cometa",new float[][]{{100,100,900,900,100,900,900,100,100,100}})));
        assertNull(q.preview(motif("un cometa",new float[][]{{100,100,450,100,450,800,100,800,100,100},{550,100,900,100,900,800,550,800,550,100}})));
    }

    @Test public void exactPaintPreemptsGenericDrawAndKeepsExistingAuthorization() throws Exception {
        java.nio.file.Path source=java.nio.file.Paths.get("src/main/java/salve/core/DrawingStudio.java");
        if(!java.nio.file.Files.exists(source))source=java.nio.file.Paths.get("app/src/main/java/salve/core/DrawingStudio.java");
        String sourceText=new String(java.nio.file.Files.readAllBytes(source),java.nio.charset.StandardCharsets.UTF_8);
        int start=sourceText.indexOf("SingleContourPaintRequest paintObject"),end=sourceText.indexOf("SketchPaintProgram.requestedSubject",start);
        assertTrue(start>=0&&end>start);
        String guarded=sourceText.substring(start,end);
        assertTrue(guarded.contains("drawingNoSearch.set(true)"));
        assertTrue(guarded.contains("privateAccess()"));
        assertTrue(guarded.contains("paintObject.matches(original)"));
        assertTrue(guarded.contains("paintObject.preview(original)"));
        assertTrue(guarded.contains("empezarDibujo(painted)"));
        assertFalse(guarded.contains("Sketches.library"));
        assertFalse(guarded.contains("guardarRecuerdo"));
        assertFalse(guarded.contains("generatePaintPlan"));
    }

    @Test public void ordinaryCreationOrExternalActionNotIntercepted() {
        for(String q:Arrays.asList("Dibuja una manzana nueva y pintala de rojo.", "Pinta un paisaje de rojo y azul.",
                "Pinta la manzana de rojo. Busca otra imagen.", "Pinta el dibujo.", "Pinta la manzana de un color brillante.")) {
            assertNull(q,SingleContourPaintRequest.parse(q));
        }
    }
}
