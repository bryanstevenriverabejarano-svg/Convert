package salve.sketch;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Actual Android Canvas colors, not just model text or region metadata. */
@RunWith(AndroidJUnit4.class)
public class OutlineColorRenderDeviceTest {
    @Test public void actualCanvasContainsRedFillAndBlueMainBoundary() {
        SketchLibrary.Motif motif=new SketchLibrary.Motif("fixture","cometa",
                SketchLibrary.Place.ANY,1f,false,Collections.emptyList(),new float[][]{
                {500,100,900,500,500,850,100,500,500,100},{500,850,620,930}});
        SketchScene src=SingleContourPaintRequest.parse("Pinta cometa de rojo.")
                .preview(SketchScene.compose(Collections.singletonList(motif)));
        assertNotNull(src);
        SketchScene changed=OutlineColorRequest.parse("Cambia el contorno de cometa a azul y conserva el relleno rojo.").preview(src);
        assertNotNull(changed);
        Bitmap bitmap=Bitmap.createBitmap(500,500,Bitmap.Config.ARGB_8888);
        try {
            bitmap.eraseColor(0xFF0B1628);
            new SketchPainter(2f).draw(new Canvas(bitmap),new SketchAnimation(changed),1e6f,
                    new RectF(0,0,500,500),1f,false);
            int center=bitmap.getPixel(250,250);
            assertTrue(Color.red(center)>220&&Color.green(center)<30&&Color.blue(center)<30);
            int blue=0,red=0;
            int[] pixels=new int[500*500];
            bitmap.getPixels(pixels,0,500,0,0,500,500);
            for(int p:pixels) {
                if(Color.blue(p)>200&&Color.red(p)<40&&Color.green(p)<40)blue++;
                if(Color.red(p)>220&&Color.green(p)<30&&Color.blue(p)<30)red++;
            }
            assertTrue("actual blue outline pixel count="+blue,blue>100);
            assertTrue("actual red interior pixel count="+red,red>10000);
        } finally {bitmap.recycle();}
    }
}
