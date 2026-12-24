package salve.sketch;
import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;
public class SketchPartsAudit08HTest {
  private static List<float[]> line() { return Collections.singletonList(new float[]{0,0,100,100}); }
  @Test public void metadataInvalidCannotDesynchronizeParts() {
    assertNull(PartsProgram.parse("{\"parts\":[{\"points\":[[0,0],[1,1]],\"isOpenPath\":[]}]}"));
    ShapeProgram.Result result=PartsProgram.parse("{\"parts\":[{\"points\":[[0,0],[1,1]],\"maxHarmonics\":[]},{\"name\":\"uno\",\"isOpenPath\":true,\"points\":[[0,0],[1,1]]},{\"name\":\"dos\",\"isOpenPath\":true,\"points\":[[0,1],[1,0]]},{\"name\":\"tres\",\"isOpenPath\":true,\"points\":[[0,0],[1,0]]}]}");
    assertNotNull(result); assertEquals(3,result.shapes);assertEquals(1,result.rejected);
    assertEquals("uno",result.parts.get(0).name);assertEquals("tres",result.parts.get(2).name);
  }
  @Test public void malformedPartsAndDepthCannotBecomeDrawing() {
    assertNull(PartsProgram.parse("{\"parts\":[{\"points\":[[0,0],[0,0],[0,0]]}]}"));
    assertNull(PartsProgram.parse("{\"parts\":[{\"points\":[[0,-1],[0,0],[1,1]]}]}"));
    StringBuilder deep=new StringBuilder("{\"parts\":");for(int i=0;i<30;i++)deep.append("[");for(int i=0;i<30;i++)deep.append("]");deep.append("}");
    assertNull(PartsProgram.parse(deep.toString()));
  }
  @Test public void malformedGeometryNotAttachedOrReported() {
    assertTrue(PartPlan.attach(line(),line(),new float[]{0,1}).isEmpty());
    assertTrue(PartPlan.fitInto(line(),new float[]{1,1,0,0},false).isEmpty());
    assertNull(PartPlan.bounds(Collections.singletonList(new float[]{0,0,Float.NaN,100})));
    assertNull(PartPlan.bounds(Collections.singletonList(new float[]{0,0,1})));
    assertNull(PartPlan.mirrored(null));
    assertNull(PartPlan.parseBox("CAJA: 10 20 30 1000"));
  }
  @Test public void replacePreservesUnlabelledAndShiftsOnlyLaterParts() {
    List<float[]> three=Arrays.asList(new float[]{0,0,100,100},new float[]{10,20,20,30},new float[]{100,0,50,100});
    List<SketchLibrary.Part> gapped=Arrays.asList(new SketchLibrary.Part("medio","",1,2),new SketchLibrary.Part("fin","",2,3));
    PartPlan.Combined combined=PartPlan.replacePart(three,gapped,0,Arrays.asList(new float[]{0,0,50,50},new float[]{50,50,100,100}));
    assertEquals(4,combined.strokes.size());assertEquals(1,combined.parts.get(0).from);assertEquals(3,combined.parts.get(0).to);assertEquals(3,combined.parts.get(1).from);
    assertTrue(PartPlan.replacePart(three,gapped,0,Collections.emptyList()).strokes.isEmpty());
    assertTrue(PartPlan.replacePart(three,gapped,9,line()).strokes.isEmpty());
    assertArrayEquals(new float[]{0,0,100,100},three.get(0),0f);
  }
  @Test public void noFalsePositiveMissingOrNegatedPart() {
    assertTrue(PartPlan.missing("FALTA: rojo",Collections.singletonList("ojo")).isEmpty());
    assertTrue(PartPlan.missing("FALTA: puerta",Collections.singletonList("")).isEmpty());
    assertNull(PartPlan.add("no ponle una puerta al dibujo"));
    assertNull(PartPlan.add("no quiero que agregue una puerta"));
    assertTrue(PartPlan.paired("dos ventanas"));
    assertNotNull(PartPlan.add("ponle una puerta al dibujo"));
  }
  @Test public void finalPublicationChecksRevocationUnderIdentityLock() throws Exception {
    java.io.File dir=java.nio.file.Files.createTempDirectory("drawing-lock-test").toFile();
    LearnedSketches store=new LearnedSketches(dir); store.learn("original",line(),1,"hand");
    java.io.File file=new java.io.File(dir,"learned.json");byte[] before=java.nio.file.Files.readAllBytes(file.toPath());
    Object lock=new Object();java.util.concurrent.atomic.AtomicBoolean observed=new java.util.concurrent.atomic.AtomicBoolean();
    try { store.learn("otro",line(),1,"hand",null,()->{
        if(Thread.holdsLock(lock)) { observed.set(true); return false; }
        return true;
    },lock);fail(); } catch(java.io.IOException expected) { }
    assertTrue(observed.get());assertArrayEquals(before,java.nio.file.Files.readAllBytes(file.toPath()));
    assertEquals("original",new LearnedSketches(dir).all().get(0).name);
  }
  @Test public void sharedLearningClassifierDoesNotIgnorePronounNegation() {
    assertTrue(PhotoSketchRequest.explicitLearningRequested("aprende a dibujar un gato"));
    assertFalse(PhotoSketchRequest.explicitLearningRequested("aprende a dibujar un gato pero no lo guardes"));
    assertFalse(PhotoSketchRequest.explicitLearningRequested("esto es un gato, dibújalo"));
  }
  @Test public void oversizedStoryIsNotRewritten() throws Exception {
    StringBuilder b=new StringBuilder();for(int i=0;i<5000;i++)b.append("Castillo. ");
    String text=b.toString(); assertEquals(text,StoryIllustrator.annotate(text,SketchTestAssets.library(),false));
  }
}
