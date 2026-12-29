package salve.sketch;

import org.junit.Test;
import org.junit.Before;
import static org.junit.Assert.*;
import java.util.*;

public class RepeatedContourPaintTest {
    private static final int RED=0xFFFF0000, GREEN=0xFF008000, YELLOW=0xFFFFFF00, BLUE=0xFF0000FF, VIOLET=0xFF800080;
    @Before public void clear(){TransientSketchPreview.clearAll();}
    private static SketchScene paint(SketchScene s,String name,String color){return SingleContourPaintRequest.parse("Pinta la "+name+" de "+color).preview(s);}
    private static SketchScene motif(String name,float[]... strokes){return SketchScene.compose(Collections.singletonList(new SketchLibrary.Motif("fixture",name,SketchLibrary.Place.ANY,1f,false,Collections.emptyList(),strokes)));}
    private static void sameGeometry(SketchScene a,SketchScene b){assertNotNull(b);assertEquals(a.strokes.size(),b.strokes.size());for(int i=0;i<a.strokes.size();i++)assertArrayEquals(a.strokes.get(i),b.strokes.get(i),0);assertSame(a.motifs.get(0),b.motifs.get(0));}
    @Test public void actualAppleChangesThreeFillColorsAndPreservesPreviousCopies()throws Exception{
        SketchScene raw=SketchScene.fromKey(SketchTestAssets.library(),"manzana");
        SketchScene red=paint(raw,"manzana","rojo"),green=paint(red,"manzana","verde"),yellow=paint(green,"manzana","amarillo");
        sameGeometry(raw,red);sameGeometry(raw,green);sameGeometry(raw,yellow);
        assertEquals(RED,red.paintRegions.get(0).argb);assertEquals(GREEN,green.paintRegions.get(0).argb);assertEquals(YELLOW,yellow.paintRegions.get(0).argb);
        assertArrayEquals(red.paintRegions.get(0).points(),yellow.paintRegions.get(0).points(),0);assertEquals(1,yellow.paintRegions.size());
        assertEquals(red.title,yellow.title);assertNotEquals(red.key,green.key);assertNotEquals(green.key,yellow.key);assertTrue(raw.paintRegions.isEmpty());
    }
    @Test public void blueOutlineSurvivesVioletFillAndAnotherOutline()throws Exception{
        SketchScene raw=SketchScene.fromKey(SketchTestAssets.library(),"manzana");SketchScene red=paint(raw,"manzana","rojo");
        SketchScene blue=OutlineColorRequest.parse("Cambia solo el contorno de la manzana a azul y conserva el relleno rojo.").preview(red);assertNotNull(blue);
        SketchScene purple=paint(blue,"manzana","violeta");sameGeometry(raw,purple);assertEquals(VIOLET,purple.paintRegions.get(0).argb);
        int found=0;for(int i=0;i<raw.strokes.size();i++){assertEquals(blue.strokeColor(i,0),purple.strokeColor(i,0));if(purple.strokeColor(i,0)==BLUE)found++;}assertEquals(1,found);assertEquals(RED,blue.paintRegions.get(0).argb);
        SketchScene changed=OutlineColorRequest.parse("Cambia solo el contorno de la manzana a verde y conserva el relleno violeta.").preview(purple);assertNotNull(changed);assertEquals(VIOLET,changed.paintRegions.get(0).argb);
    }
    @Test public void refusesOtherSubjectExpiredAndAlteredRegion(){
        SketchScene raw=motif("manzana",new float[]{100,100,900,100,900,900,100,900,100,100});
        SketchScene red=paint(raw,"manzana","rojo");assertNotNull(red);assertNull(paint(red,"pera","verde"));
        float[] p=red.paintRegions.get(0).points();p[0]+=.01f;
        SketchScene wrong=SketchScene.paintedPreview(raw,new SketchPaintProgram.Result(Collections.singletonList(new SketchPaintProgram.Region(RED,p)),0));assertNull(paint(wrong,"manzana","verde"));
        SketchScene multi=SketchScene.paintedPreview(raw,new SketchPaintProgram.Result(Arrays.asList(red.paintRegions.get(0),new SketchPaintProgram.Region(RED,p)),0));assertNull(paint(multi,"manzana","verde"));
        TransientSketchPreview.expire(red.key);assertNull(paint(red,"manzana","verde"));
    }
}
