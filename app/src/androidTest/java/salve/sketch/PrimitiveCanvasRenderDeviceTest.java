package salve.sketch;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Pixel checks against the actual Android renderer, separate from model/repertoire. */
@RunWith(AndroidJUnit4.class)
public class PrimitiveCanvasRenderDeviceTest {
    @Test public void actualPixelsHonorBothLiteralColorsForFourShapes(){
        String[] commands={"Dibuja un triangulo azul sobre fondo blanco", "Dibuja un circulo rojo sobre fondo gris", "Dibuja un cuadrado verde sobre fondo amarillo", "Dibuja un rectangulo rosa sobre fondo negro"};
        for(String command:commands){
            PrimitiveCanvasRequest req=PrimitiveCanvasRequest.parse(command); assertNotNull(req);
            SketchScene scene=req.preview();assertNotNull(scene);
            Bitmap bitmap=Bitmap.createBitmap(500,500,Bitmap.Config.ARGB_8888);
            try {
                bitmap.eraseColor(0xFF0B1628);
                new SketchPainter(2f).draw(new Canvas(bitmap),new SketchAnimation(scene),1e6f,new RectF(0,0,500,500),1f,false);
                assertEquals(command+" center",req.foreground,bitmap.getPixel(250,250));
                assertEquals(command+" background",req.background,bitmap.getPixel(60,60));
                assertEquals(command+" far background",req.background,bitmap.getPixel(440,440));
            } finally {bitmap.recycle();}
        }
    }
}
