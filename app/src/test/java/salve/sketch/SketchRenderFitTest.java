package salve.sketch;

import org.junit.Test;
import salve.core.visual.VisualViewport;
import static org.junit.Assert.*;

public class SketchRenderFitTest {
    private static void assertContained(SketchRenderFit.Fit f,float l,float t,float r,float b,float w,float h,float required){
        assertNotNull(f);
        assertTrue(f.left-required>=l-.001f);
        assertTrue(f.top-required>=t-.001f);
        assertTrue(f.left+w*f.scale+required<=r+.001f);
        assertTrue(f.top+h*f.scale+required<=b+.001f);
        assertEquals((l+r)/2,f.left+w*f.scale/2,.001f);
        assertEquals((t+b)/2,f.top+h*f.scale/2,.001f);
    }

    @Test public void extremeSceneContoursHavePhysicalHaloMarginInFullscreenAndChat(){
        // Full normalized bounds x/y=0..1000, Android high-density viewport.
        float d=3.0f,halo=SketchRenderFit.GLOW_DP*StrokeWeight.CONTOUR*d/2+1;
        SketchRenderFit.Fit fullscreen=SketchRenderFit.fit(30,30,1050,1050,1000,1000,d,false);
        assertContained(fullscreen,30,30,1050,1050,1000,1000,halo);
        SketchRenderFit.Fit chat=SketchRenderFit.fit(36,24,864,600,1000,500,d,true);
        assertContained(chat,36,24,864,600,1000,500,halo+SketchRenderFit.TIP_GLOW_RADIUS_DP*d);
        SketchRenderFit.Fit portrait=SketchRenderFit.fit(20,40,500,850,500,1000,2,false);
        assertContained(portrait,20,40,500,850,500,1000,SketchRenderFit.margin(2,false));
    }

    @Test public void atZoomAndPanLimitOutermostStrokeRemainsReachable(){
        VisualViewport viewport=new VisualViewport();
        viewport.resize(1000,750,1000,500);
        viewport.zoomBy(8,500,375);
        viewport.panBy(100000,100000);
        float margin=SketchRenderFit.margin(3,false);
        SketchRenderFit.Fit left=SketchRenderFit.fit(viewport.left(),viewport.top(),viewport.right(),viewport.bottom(),1000,500,3,false);
        assertNotNull(left);assertTrue(left.left-margin>=-.001f);
        viewport.panBy(-200000,-200000);
        SketchRenderFit.Fit right=SketchRenderFit.fit(viewport.left(),viewport.top(),viewport.right(),viewport.bottom(),1000,500,3,false);
        assertNotNull(right);assertTrue(right.left+1000*right.scale+margin<=1000.001f);
        assertTrue(right.top+500*right.scale+margin<=750.001f);
    }

    @Test public void renderingFitDoesNotChangeSceneOrGeometricEvidence(){
        String brief="Dibuja una composicion original de dos figuras separadas: un triangulo a la izquierda y un circulo a la derecha.";
        ShapeProgram.Result raw=ShapeProgram.parse("poly 5 10 5 40 30 40\ncircle 80 50 20");
        ShapeProgram.Result verified=CompositionGeometryEvidence.fitClosedList(brief,raw);
        assertNotNull(verified);SketchScene scene=SketchScene.originalPreview(verified);
        assertNotNull(scene);
        float[] original=scene.strokes.get(0).clone();
        String key=scene.cacheKey;
        String geometry=CompositionGeometryEvidence.check(brief,verified.strokes).measurements();
        assertNotNull(SketchRenderFit.fit(0,0,320,240,scene.width,scene.height,2,true));
        assertArrayEquals(original,scene.strokes.get(0),0f);assertEquals(key,scene.cacheKey);
        assertEquals(geometry,CompositionGeometryEvidence.check(brief,verified.strokes).measurements());
        assertNull(SketchRenderFit.fit(0,0,2,2,1000,1000,3,false));
        assertNull(SketchRenderFit.fit(0,0,320,240,Float.NaN,1000,3,false));
    }
}
