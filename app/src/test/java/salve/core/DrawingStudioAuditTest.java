package salve.core;

import org.junit.Test;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.sketch.SketchLibrary;
import salve.sketch.SketchScene;
import static org.junit.Assert.*;

/** Exercises actual drawing helpers on the JVM; never opens camera, network or Android UI. */
public class DrawingStudioAuditTest {
    private static Object invoke(String name,Class<?>[] types,Object... args) throws Exception {
        Method method=DrawingStudio.class.getDeclaredMethod(name,types);
        method.setAccessible(true);
        return method.invoke(null,args);
    }
    private static boolean consent(String input) throws Exception {
        return (Boolean)invoke("explicitLearning",new Class<?>[]{String.class},input);
    }
    private static boolean dimensions(int w,int h) throws Exception {
        return (Boolean)invoke("dimensions",new Class<?>[]{int.class,int.class},w,h);
    }
    private static SketchScene preview(List<float[]> lines,List<SketchLibrary.Part> parts) throws Exception {
        return (SketchScene)invoke("preview",new Class<?>[]{String.class,List.class,float.class,String.class,List.class},
                "objeto",lines,1f,"photo",parts);
    }
    @Test public void plainDrawIsNotConsent() throws Exception {
        assertFalse(consent("Dibuja esta foto"));assertFalse(consent("Esto es un gato"));
        assertTrue(consent("Aprende a dibujar un gato"));
        assertFalse(consent("No guardes la foto"));assertFalse(consent("Aprende un gato sin guardar la foto"));
    }
    @Test public void imageBoundRejectsOversizeAndInvalidDimensions() throws Exception {
        assertFalse(dimensions(100000,100000));assertFalse(dimensions(0,320));
        assertFalse(dimensions(4096,4096));assertTrue(dimensions(640,640));
    }
    @Test public void transientGeometryAndPartsStayInMemory() throws Exception {
        List<float[]> lines=Arrays.asList(new float[]{0,0,100,100},new float[]{100,100,200,200});
        List<SketchLibrary.Part> parts=List.of(new SketchLibrary.Part("puerta","",0,1));
        SketchScene scene=preview(lines,parts);
        assertNotNull(scene);
        assertTrue((Boolean)invoke("temporary",new Class<?>[]{SketchScene.class},scene));
        assertEquals(2,scene.strokes.size());assertEquals("puerta",scene.parts.get(0).name);
        assertNotEquals(scene.key,preview(lines,parts).key);
    }
    @Test public void invalidCoordinatesAndOverbudgetRejected() throws Exception {
        assertNull(preview(List.of(new float[]{0,0,Float.NaN,100}),null));
        assertNull(preview(Collections.nCopies(401,new float[]{0,0,100,100}),null));
    }
}
