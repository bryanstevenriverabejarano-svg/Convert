package salve.presentation.ui;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import salve.core.scene.ParametricSceneLab;
@RunWith(AndroidJUnit4.class)
public class ParametricCanvasLabDeviceTest {
    static final int RED=0xFFFF775C,BLUE=0xFF48BDF1,GREEN=0xFF75D99D,BG=ParametricCanvasLab.BACKGROUND;
    static ParametricSceneLab scene(String q){ParametricSceneLab s=ParametricSceneLab.parse(q,()->true);assertNotNull(s);return s;}
    static Bitmap render(ParametricSceneLab scene){
        Bitmap b=Bitmap.createBitmap(1000,1000,Bitmap.Config.ARGB_8888);ParametricCanvasLab.draw(new Canvas(b),scene,1000,1000);return b;
    }
    @Test public void actualRectangleNotSquare(){
        ParametricSceneLab s=scene("GEO2\nO R RECT RED 200 200 0 120 60 ON");
        Bitmap b=render(s);try{assertEquals(RED,b.getPixel(250,220));assertEquals(BG,b.getPixel(200,245));assertEquals(BG,b.getPixel(270,200));}finally{b.recycle();}
    }
    @Test public void ellipseUsesActualAspectAndCurvature(){
        ParametricSceneLab s=scene("GEO2\nO E ELLIPSE BLUE 500 500 0 100 40 ON");
        Bitmap b=render(s);try{assertEquals(BLUE,b.getPixel(540,500));assertEquals(BLUE,b.getPixel(500,515));assertEquals(BG,b.getPixel(540,518));assertEquals(BG,b.getPixel(500,530));}finally{b.recycle();}
    }
    @Test public void concavePolygonNotchIsEmpty(){
        ParametricSceneLab s=scene("GEO2\nO P POLYGON GREEN 400 400 0 - 0,0;80,0;80,20;20,20;20,80;0,80 ON");
        Bitmap b=render(s);try{assertEquals(GREEN,b.getPixel(410,450));assertEquals(GREEN,b.getPixel(450,410));assertEquals(BG,b.getPixel(450,450));}finally{b.recycle();}
    }
    @Test public void rotationScaleAndColorUseSameVerifiedGeometry(){
        ParametricSceneLab s=scene("GEO2\nO R RECT RED 300 300 0 120 60 ON\nO P REGULAR GREEN 700 700 0 5 35 ON");
        assertEquals(ParametricSceneLab.Status.APPLIED,s.apply(0,"EDIT2\nROTATE R 90\nSCALE R 2 0.5\nCOLOR R BLUE").status);
        Bitmap b=render(s);try{assertEquals(BLUE,b.getPixel(300,400));assertEquals(BG,b.getPixel(330,300));assertEquals(GREEN,b.getPixel(700,700));assertEquals(BG,b.getPixel(740,700));}finally{b.recycle();}
    }
    @Test public void revokedSceneNoLongerRendersShapes(){
        AtomicBoolean gate=new AtomicBoolean(true);
        ParametricSceneLab s=ParametricSceneLab.parse("GEO2\nO R RECT RED 300 300 0 120 60 ON",gate::get);assertNotNull(s);
        Bitmap b=render(s);try{assertEquals(RED,b.getPixel(300,300));}finally{b.recycle();}
        gate.set(false);b=render(s);try{assertEquals(BG,b.getPixel(300,300));assertTrue(s.snapshot().isEmpty());}finally{b.recycle();}
    }
}
