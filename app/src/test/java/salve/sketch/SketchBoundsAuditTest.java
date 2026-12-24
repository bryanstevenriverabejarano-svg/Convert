package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class SketchBoundsAuditTest {
 @Test public void tinyStepDoesNotOverflow(){float[] p=FourierStroke.uniform(new float[]{0,0,100,0},Float.MIN_NORMAL,220);assertEquals(440,p.length);assertEquals(100,p[p.length-2],.001f);}
 @Test public void shortChainBufferRejected(){try{new FourierStroke(new float[]{0,0,100,0}).chain(0,1,new float[2]);fail();}catch(IllegalArgumentException expected){}}
 @Test public void zeroBezierSamplingRejected(){BezierSketch b=BezierSketch.fit(Collections.singletonList(new float[]{0,0,10,10}),1);try{b.sample(0);fail();}catch(IllegalArgumentException expected){}}
 @Test public void oddHandInputRejected(){try{HandDrawing.normalize(Collections.singletonList(new float[]{0,0,1,1,3}));fail();}catch(IllegalArgumentException expected){}}
 @Test public void degenerateCurvesNotUsable(){assertFalse(ShapeProgram.parse("curve 1 1 1 1 1 1 1 1\ncurve 1 1 1 1 1 1 1 1\ncurve 1 1 1 1 1 1 1 1").isUsable());}
 @Test public void iconRequiresAllWords(){IconLibrary icons=IconLibrary.parse("{\"icons\":[{\"n\":\"cat\",\"t\":[\"cat\"],\"s\":[[0,0,10,10]]}]}");assertNotNull(icons.find("cat"));assertNull(icons.find("cat airplane"));}
 private SketchLibrary library(){return SketchLibrary.parse("{\"motifs\":[{\"id\":\"cat\",\"name\":\"Cat\",\"words\":[\"cat\"],\"strokes\":[[0,0,1000,1000]]}]}");}
 @Test public void emptyKeyRejectedAndLayoutRoundTrips(){SketchLibrary l=library();assertNull(SketchScene.fromKey(l,"++"));SketchScene edge=SketchScene.layout(Collections.singletonList(l.byId("cat")),Collections.singletonList(new int[]{99,99,99,99}),null);assertEquals(edge.key,SketchScene.fromKey(l,edge.key).key);assertNull(SketchScene.fromKey(l,"cat+unknown"));}
 @Test public void sceneFingerprintNotChangedByExternalArrayMutation(){SketchScene s=SketchScene.compose(Collections.singletonList(library().byId("cat")));float before=s.snapshotStrokes().get(0)[0];s.strokes.get(0)[0]=999;assertEquals(before,s.snapshotStrokes().get(0)[0],0f);assertTrue(s.cacheKey.matches(".*#[a-f0-9]{64}"));}
 @Test public void invalidLayoutFailsClosedWithoutPartialScene(){assertNull(SketchScene.compose(Arrays.asList((SketchLibrary.Motif)null)));assertNull(SketchScene.layout(Collections.singletonList(library().byId("cat")),Collections.singletonList(new int[]{1,2}),null));}
 @Test public void overShapeQuotaReportedIncomplete(){StringBuilder b=new StringBuilder();for(int i=0;i<41;i++)b.append("line 0 0 10 10\n");assertFalse(ShapeProgram.parse(b.toString()).isUsable());}
}
