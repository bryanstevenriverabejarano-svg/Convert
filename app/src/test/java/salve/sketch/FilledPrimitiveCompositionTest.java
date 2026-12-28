package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilledPrimitiveCompositionTest {
    private static final String ACTUAL="Dibuja una composicion geometrica nueva sin usar el repertorio: un triangulo rojo a la izquierda, un circulo amarillo arriba a la derecha y un rectangulo azul abajo a la derecha. Colorea el interior de cada figura y muestra el dibujo en el chat. No lo guardes en recuerdos.";
    private static final String VALID="circle 75 20 12\nrect 63 65 25 15\npoly 12 32 28 52 8 52";

    @Test public void actualRequestHasThreeModelAuthoredContoursAndActualFillRegions() {
        FilledPrimitiveComposition plan=FilledPrimitiveComposition.parse(ACTUAL);
        assertNotNull(plan);
        assertTrue(CompositionGeometryEvidence.isClosedList(ACTUAL));
        String grammar=CompositionGeometryEvidence.closedPrimitiveGrammar(ACTUAL);
        assertTrue(grammar.startsWith("root ::= \"none\" | circle \"\\n\" rect \"\\n\" triangle"));
        assertTrue(OriginalSketchRequest.prompt(ACTUAL,"").contains("no dupliques contornos"));
        assertTrue(OriginalSketchRequest.prompt(ACTUAL,"").contains("mitad superior"));
        ShapeProgram.Result predicted=ShapeProgram.parse(VALID);
        ShapeProgram.Result verified=CompositionGeometryEvidence.fitClosedList(ACTUAL,predicted);
        assertNotNull(verified);
        assertEquals(3,verified.shapes);
        for(int i=0;i<3;i++)assertArrayEquals(predicted.strokes.get(i),verified.strokes.get(i),0);
        SketchScene scene=SketchScene.filledOriginalPreview(verified,plan);
        assertNotNull(scene);
        assertTrue(scene.isObservedPreview());
        assertEquals(3,scene.strokes.size());
        assertEquals(3,scene.paintRegions.size());
        int[] colors={0xFFFFFF00,0xFF0000FF,0xFFFF0000};
        for(int i=0;i<3;i++){
            SketchPaintProgram.Region region=scene.paintRegions.get(i);
            assertEquals(colors[i],region.argb);
            float[] points=region.points(),boundary=scene.strokes.get(i);
            assertEquals(boundary.length-2,points.length);
            for(int j=0;j<points.length;j+=2){
                assertEquals(boundary[j]/scene.width,points[j],.00002f);
                assertEquals(boundary[j+1]/scene.height,points[j+1],.00002f);
            }
        }
        assertTrue(scene.paintRegions.get(0).points().length>8);
        assertEquals(6,scene.paintRegions.get(2).points().length);
        assertSame(scene,TransientSketchPreview.resolve(scene.key));
    }

    @Test public void noSilentlyMergedOrMissingOrOverlappingShapes() {
        for(String invalid:new String[]{VALID+"\ncircle 75 20 12",
                VALID+"\ncircle 60 15 10",
                "circle 75 20 12\nrect 63 65 25 15",
                "circle 75 20 12\nrect 63 12 25 15\npoly 12 32 28 52 8 52",
                VALID+"\nline 4 5 7 9",
                VALID+"\npoly 1 1 2",
                "# dibujado\n"+VALID}){
            assertNull(invalid,CompositionGeometryEvidence.fitClosedList(ACTUAL,ShapeProgram.parse(invalid)));
        }
    }

    @Test public void independentColorsAndPositionsNoAppleOrInvalidCommands() {
        String q="Dibuja una composicion original: un cuadrado verde arriba y un circulo morado abajo. Rellena el interior de cada figura.";
        FilledPrimitiveComposition p=FilledPrimitiveComposition.parse(q);
        assertNotNull(p);
        ShapeProgram.Result result=CompositionGeometryEvidence.fitClosedList(q,ShapeProgram.parse("circle 50 75 10\nrect 40 10 20 20"));
        assertNotNull(result);
        SketchScene scene=SketchScene.filledOriginalPreview(result,p);
        assertNotNull(scene);
        assertEquals(0xFF800080,scene.paintRegions.get(0).argb);
        assertEquals(0xFF008000,scene.paintRegions.get(1).argb);
        assertNull(FilledPrimitiveComposition.parse("Dibuja una manzana nueva y pintala de rojo."));
        assertNull(FilledPrimitiveComposition.parse(ACTUAL.replace("amarillo","magico")));
        assertNull(FilledPrimitiveComposition.parse(ACTUAL.replace("rectangulo","circulo")));
        assertNull(FilledPrimitiveComposition.parse(ACTUAL.replace("abajo a la derecha","arriba a la derecha")));
        assertNull(FilledPrimitiveComposition.parse(ACTUAL.replace("No lo guardes en recuerdos.","Busca referencias en internet.")));
    }
}
