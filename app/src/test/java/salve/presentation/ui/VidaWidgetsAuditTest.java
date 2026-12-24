package salve.presentation.ui;
import static org.junit.Assert.*;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import salve.services.VideoAnalysisManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VidaWidgetsAuditTest {
    private void draw(View v,int w,int h) {
        v.layout(0,0,w,h);
        Bitmap bmp=Bitmap.createBitmap(Math.max(1,w),Math.max(1,h),Bitmap.Config.ARGB_8888);
        try { v.draw(new Canvas(bmp)); } finally { bmp.recycle(); }
    }
    @Test public void malformedAndTinyChartsRemainSafe() {
        Context c=RuntimeEnvironment.getApplication();VidaChartView chart=new VidaChartView(c);
        chart.setData(null,null,null); draw(chart,300,150);
        assertEquals("Datos no disponibles",chart.getContentDescription().toString());
        chart.setData(new double[]{10,Double.NaN},new String[]{"a","b"},"kg");draw(chart,300,150);
        assertEquals("Datos no disponibles",chart.getContentDescription().toString());
        chart.setData(new double[]{10},new String[]{"a","wrong"},"kg");draw(chart,10,10);
        assertFalse(chart.getContentDescription().toString().contains("wrong"));
        assertTrue(chart.getContentDescription().toString().contains("10 kg"));
    }
    @Test public void ringsAndLinesDoNotDrawInvalidGeometry() {
        Context c=RuntimeEnvironment.getApplication();
        VidaWidgets.Ring r=new VidaWidgets.Ring(c,VidaUi.BLUE);r.set(Float.NaN,null);draw(r,10,10);draw(r,100,100);
        assertEquals("Progreso no disponible",r.getContentDescription().toString());
        r.set(.2f,null);draw(r,100,100);assertEquals("Progreso: 20%",r.getContentDescription().toString());
        VidaWidgets.Bars bars=new VidaWidgets.Bars(c);bars.set(null);draw(bars,100,30);
        bars.set(new float[]{0,0,2});draw(bars,100,30);
        VidaWidgets.Line line=new VidaWidgets.Line(c,VidaUi.BLUE);line.set(Float.NaN);draw(line,100,5);
        assertEquals("Progreso no disponible",line.getContentDescription().toString());
    }
    @Test public void legacyContinuousCameraIsInertEvenWithModes() {
        VideoAnalysisManager manager=VideoAnalysisManager.getInstance();
        manager.startAnalysis(null,null);manager.setMode(VideoAnalysisManager.Mode.ENROLL);
        assertTrue(manager.getRecentFrames().isEmpty());
        manager.setMode(VideoAnalysisManager.Mode.VERIFY);manager.clearBuffer();
        assertTrue(manager.getRecentFrames().isEmpty());
    }
}
