package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class PrimitiveCanvasRequestTest {
    @Test public void actualRequestDoesNotSelectAnIconOrExtraContour(){
        PrimitiveCanvasRequest r=PrimitiveCanvasRequest.parse("Dibuja un triangulo azul sobre un fondo blanco.");
        assertNotNull(r); SketchScene s=r.preview(); assertNotNull(s);
        assertEquals(1,s.strokes.size()); assertEquals(1,s.motifs.size());
        assertEquals("geometry",s.motifs.get(0).source);
        assertEquals(0xFFFFFFFF,s.paintRegions.get(0).argb);assertEquals(0xFF0000FF,s.paintRegions.get(1).argb);
        assertEquals(0xFF0000FF,s.strokeColor(0,0));
        assertEquals(CompositionGeometryEvidence.Form.TRIANGLE,CompositionGeometryEvidence.classify(s.strokes.get(0)));
        assertTrue(s.isObservedPreview()); assertSame(s,TransientSketchPreview.resolve(s.key));
    }
    @Test public void arbitrarySupportedColorPairsAndShapesShareOneContract(){
        String[] forms={"triangulo","circulo","cuadrado","rectangulo"};
        String[] colors={"rojo","amarillo","azul","verde","naranja","morado","rosa","negro","blanco","gris"};
        int checked=0;
        for(String shape:forms)for(String foreground:colors)for(String background:colors){
            PrimitiveCanvasRequest r=PrimitiveCanvasRequest.parse("Salve, traza un "+shape+" de color "+foreground+" con fondo de color "+background+".");
            assertNotNull(r);
            if(foreground.equals(background)){assertNull(r.preview());continue;}
            SketchScene s=r.preview(); assertNotNull(s);assertEquals(1,s.strokes.size());assertEquals(2,s.paintRegions.size());
            assertEquals(CompositionGeometryEvidence.form(shape),CompositionGeometryEvidence.classify(s.strokes.get(0)));
            assertEquals(SingleContourPaintRequest.color(background),s.paintRegions.get(0).argb);
            assertEquals(SingleContourPaintRequest.color(foreground),s.paintRegions.get(1).argb);
            float[] stroke=s.strokes.get(0), region=s.paintRegions.get(1).points();assertEquals(stroke.length-2,region.length);
            for(int i=0;i<region.length;i++)assertEquals(region[i],stroke[i]/1000f,.00001f);
            checked++;
        }
        assertEquals(360,checked);
    }
    @Test public void unrelatedCompoundEditsNegationsAndReferencesAreNotCaptured(){
        for(String text:new String[]{"Dibuja una estrella azul sobre fondo blanco", "Dibuja un triangulo azul y un cuadrado verde sobre fondo blanco", "No dibujes un triangulo azul sobre fondo blanco", "Dibuja un triangulo azul sobre fondo blanco y busca referencias", "Cambia el triangulo azul sobre fondo blanco", "Dibuja un triangulo azul sobre fondo blanco. Guárdalo", "Dibuja un triangulo sobre fondo blanco", "Dibuja un triangulo azul sobre fondo transparente", "Dibuja un triangulo azul de la foto sobre fondo blanco", "Dibuja un triangulo azul encima de un circulo blanco", "Dibuja un triangulo azul sobre fondo blanco, luego cambia mi nombre", "Dibuja un triangulo azul sobre fondo blanco o negro"})assertNull(text,PrimitiveCanvasRequest.parse(text));
    }
    @Test public void actualStudioRoutesTheLiteralContractBeforeRepertoire() throws Exception {
        java.nio.file.Path source=java.nio.file.Paths.get("src/main/java/salve/core/DrawingStudio.java");
        if(!java.nio.file.Files.exists(source))source=java.nio.file.Paths.get("app/src/main/java/salve/core/DrawingStudio.java");
        String code=new String(java.nio.file.Files.readAllBytes(source),java.nio.charset.StandardCharsets.UTF_8);
        int start=code.indexOf("PrimitiveCanvasRequest primitive"),end=code.indexOf("OutlineColorRequest outline",start);
        assertTrue(start>=0&&end>start&&code.indexOf("SketchRequest request",end)>end);
        String route=code.substring(start,end);
        assertTrue(route.contains("drawingNoSearch.set(true)"));assertTrue(route.contains("primitive.preview()"));
        assertTrue(route.contains("empezarDibujo(scene)"));assertFalse(route.contains("Sketches.library"));
        assertFalse(route.contains("guardarRecuerdo"));assertFalse(route.contains("generateResult"));
    }
}
