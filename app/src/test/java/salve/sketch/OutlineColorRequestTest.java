package salve.sketch;

import org.junit.Test;
import org.junit.Before;
import static org.junit.Assert.*;
import java.util.*;

public class OutlineColorRequestTest {
    private static final float[] DIAMOND={500,100,900,500,500,850,100,500,500,100};
    private static final float[] DETAIL={500,850,620,930};
    private static final int RED=0xFFFF0000, BLUE=0xFF0000FF, GREEN=0xFF008000;
    @Before public void clear(){TransientSketchPreview.clearAll();}
    private static SketchScene motif(String name,float[]... strokes) {
        SketchLibrary.Motif m=new SketchLibrary.Motif("fixture",name,SketchLibrary.Place.ANY,1f,false,Collections.emptyList(),strokes);
        return SketchScene.compose(Collections.singletonList(m));
    }
    private static SketchScene filled(String name,float[]... strokes) {
        SketchScene raw=motif(name,strokes);
        return SingleContourPaintRequest.parse("Pinta "+name+" de rojo.").preview(raw);
    }
    private static OutlineColorRequest request(String name) {
        return OutlineColorRequest.parse("Cambia solo el contorno de "+name+" a azul y conserva el relleno rojo.");
    }
    @Test public void actualProposalAndDifferentObjectUseSameOperation() {
        OutlineColorRequest actual=OutlineColorRequest.parse("Haz tu propuesta con la manzana: cambia solo el contorno a azul y conserva el relleno rojo.");
        assertNotNull(actual);assertEquals("manzana",actual.subject);assertEquals(BLUE,actual.outlineArgb);assertEquals(RED,actual.expectedFillArgb);
        for(String name:Arrays.asList("manzana","cometa","taza")) {
            SketchScene src=filled(name,DIAMOND,DETAIL);
            assertNotNull(src);
            SketchScene edited=request(name).preview(src);
            assertNotNull(edited);
            assertEquals(RED,edited.paintRegions.get(0).argb);
            assertArrayEquals(src.paintRegions.get(0).points(),edited.paintRegions.get(0).points(),0f);
            assertEquals(BLUE,edited.strokeColor(0,0));assertEquals(0,edited.strokeColor(1,0));
            assertEquals(0,src.strokeColor(0,0));
            assertNotSame(src.strokes.get(0),edited.strokes.get(0));
            for(int i=0;i<src.strokes.size();i++)assertArrayEquals(src.strokes.get(i),edited.strokes.get(i),0);
            assertNotEquals(src.key,edited.key);
            assertSame(edited,TransientSketchPreview.resolve(edited.key));
        }
    }
    @Test public void factoryAppleReceivesBlueBoundaryWithoutChangingAnyPoint() throws Exception {
        SketchScene original=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        SketchScene filled=SingleContourPaintRequest.parse("Pinta la manzana de rojo.").preview(original);
        assertNotNull(filled);
        SketchScene edited=OutlineColorRequest.parse("Haz tu propuesta con la manzana: cambia solo el contorno a azul y conserva el relleno rojo.").preview(filled);
        assertNotNull(edited);
        assertEquals(1,edited.paintRegions.size());assertEquals(RED,edited.paintRegions.get(0).argb);
        int count=0;
        for(int i=0;i<original.strokes.size();i++){
            assertArrayEquals(original.strokes.get(i),edited.strokes.get(i),0);
            if(edited.strokeColor(i,0)==BLUE)count++;
        }
        assertEquals(1,count);
    }
    @Test public void preservesExactFillAndRejectsMismatchedColor() {
        SketchScene src=filled("cometa",DIAMOND,DETAIL);
        assertNull(OutlineColorRequest.parse("Cambia el contorno de cometa a azul y conserva el relleno verde.").preview(src));
        SketchScene edited=OutlineColorRequest.parse("Pinta el contorno del cometa de azul.").preview(src);
        assertNotNull(edited); assertEquals(RED,edited.paintRegions.get(0).argb);
        assertNotNull(OutlineColorRequest.parse("Pinta el contorno de cometa de azul.").preview(src));
    }
    @Test public void latestExactNameAndLiveReferenceRequired() {
        SketchScene src=filled("cometa",DIAMOND,DETAIL);
        assertNull(request("manzana").preview(src));
        assertNull(request("cometa").preview(motif("cometa",DIAMOND)));
        TransientSketchPreview.expire(src.key);
        assertNull(request("cometa").preview(src));
    }
    @Test public void repeatedEditMaintainsFillAndFirstCopy() {
        SketchScene src=filled("cometa",DIAMOND,DETAIL);
        SketchScene blue=request("cometa").preview(src);
        SketchScene green=OutlineColorRequest.parse("Colorea el contorno de cometa de verde.").preview(blue);
        assertNotNull(green);assertEquals(GREEN,green.strokeColor(0,0));
        assertEquals(BLUE,blue.strokeColor(0,0));
        assertEquals(RED,green.paintRegions.get(0).argb);
        assertEquals(0,green.strokeColor(1,0));
    }
    @Test public void rejectsDuplicateClosedBoundariesAndUnmatchedPolygon() {
        SketchScene raw=motif("cometa",DIAMOND,DIAMOND.clone());
        float[] p=Arrays.copyOf(raw.strokes.get(0),raw.strokes.get(0).length-2);
        for(int i=0;i<p.length;i+=2){p[i]/=raw.width;p[i+1]/=raw.height;}
        SketchScene dup=SketchScene.paintedPreview(raw,new SketchPaintProgram.Result(
                Collections.singletonList(new SketchPaintProgram.Region(RED,p)),0));
        assertNull(request("cometa").preview(dup));
        p[0]+=0.01f;
        SketchScene changed=SketchScene.paintedPreview(raw,new SketchPaintProgram.Result(
                Collections.singletonList(new SketchPaintProgram.Region(RED,p)),0));
        assertNull(request("cometa").preview(changed));
    }
    @Test public void animationSourceIndexPreservesColorAfterSkippingDegenerateStroke() {
        SketchScene src=filled("cometa",new float[]{100,100,100,100},DIAMOND,DETAIL);
        SketchScene edited=request("cometa").preview(src);
        assertNotNull(edited);assertEquals(BLUE,edited.strokeColor(1,0));assertEquals(0,edited.strokeColor(0,0));
        SketchAnimation animation=new SketchAnimation(edited);
        assertEquals(1,animation.sourceStrokeIndex(0));
        assertEquals(BLUE,edited.strokeColor(animation.sourceStrokeIndex(0),0));
        assertEquals(0,edited.strokeColor(animation.sourceStrokeIndex(1),0));
    }
    @Test public void refusesQuotationsQuestionsNewActionsOrAmbiguousColor() {
        for(String q:Arrays.asList("¿Puedes cambiar el contorno de cometa a azul?",
                "Imagina que cambias el contorno de cometa a azul",
                "Cambia solo el contorno de cometa a azul y borra mis recuerdos",
                "Cambia el contorno de cometa a azul o verde",
                "Cambia el contorno a azul","Cambia el contorno de cometa a azul. Abre otra aplicación.",
                "Cambia el contorno de cometa a azul usando una foto","Pinta cometa de rojo")) {
            assertNull(q,OutlineColorRequest.parse(q));
        }
    }
    @Test public void explicitRouteKeepsAuthorizationAndNoOutsideTools() throws Exception {
        java.nio.file.Path source=java.nio.file.Paths.get("src/main/java/salve/core/DrawingStudio.java");
        if(!java.nio.file.Files.exists(source))source=java.nio.file.Paths.get("app/src/main/java/salve/core/DrawingStudio.java");
        String text=new String(java.nio.file.Files.readAllBytes(source),java.nio.charset.StandardCharsets.UTF_8);
        int start=text.indexOf("OutlineColorRequest outline"),end=text.indexOf("CompositionGeometryEvidence.explicitPrimitiveExercise",start);
        assertTrue(start>=0&&end>start);
        String route=text.substring(start,end);
        assertTrue(route.contains("drawingNoSearch.set(true)"));
        assertTrue(route.contains("privateAccess()"));
        assertTrue(route.contains("outline.preview(original)"));
        assertTrue(route.contains("lastDrawnScene != original"));
        assertTrue(route.contains("empezarDibujo(edited)"));
        assertTrue(route.contains("lastDrawnScene != edited"));
        assertFalse(route.contains("Sketches.library"));
        assertFalse(route.contains("guardarRecuerdo"));
    }
}
