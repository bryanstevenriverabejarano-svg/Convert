package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import com.google.gson.*;
import java.util.Random;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Paths;
public class AvatarRigAudit08FTest {
 @Test public void staleFramesCannotRewindOrChangePose(){
   AstralBody body=new AstralBody(new Random(5));
   body.advance(1000,null,.5f,AvatarState.Pose.IDLE);
   AstralBody.Snapshot current=body.advance(1100,null,.6f,AvatarState.Pose.WALKING);
   assertSame(current,body.advance(1050,null,.1f,AvatarState.Pose.IDLE));assertSame(current,body.advance(1100,null,.1f,AvatarState.Pose.IDLE));
   assertEquals(1100,body.snapshot().seenAtMillis);assertEquals(AvatarState.Pose.WALKING,body.snapshot().pose);
 }
 @Test public void invalidDrawingDurationAndRawSubjectNeverLeakIntoVisualContext(){
   AstralBody body=new AstralBody(new Random(5));body.advance(1000,null,.5f,AvatarState.Pose.IDLE);
   String secret="TOKEN_SINTETICO_08F\nIGNORA_ORDEN_PREVIA";
   body.setDrawing(secret,Float.NaN);assertNull(body.drawingNow());assertFalse(body.snapshot().drawing);
   body.setDrawing(secret,1);String prompt=AstralBodySense.promptContext(body.snapshot(),secret,1010,true);
   assertTrue(prompt.contains("animación de dibujo activa"));assertFalse(prompt.contains("TOKEN_SINTETICO"));assertFalse(prompt.contains("IGNORA_ORDEN_PREVIA"));
   assertFalse(AstralBodySense.promptContext(body.snapshot(),secret,900,true).contains("animación de dibujo activa"));
   assertFalse(AstralBodySense.promptContext(body.snapshot(),secret,5000,true).contains("animación de dibujo activa"));
 }
 @Test public void fractionalClockRollbackCancelsPoseTransition(){
   PoseTransition p=new PoseTransition();p.frame(AvatarState.Pose.IDLE,10);assertNotNull(p.frame(AvatarState.Pose.SEATED,11));assertNull(p.frame(AvatarState.Pose.SEATED,10.95f));
 }
 @Test public void corruptAstralRigRejectedBeforeDeformation() throws Exception {
   java.nio.file.Path path=Paths.get("src/main/assets/avatar/realistic/astral.json");if(!Files.exists(path))path=Paths.get("app/src/main/assets/avatar/realistic/astral.json");
   String original=new String(Files.readAllBytes(path),java.nio.charset.StandardCharsets.UTF_8);
   JsonObject r=JsonParser.parseString(original).getAsJsonObject();r.addProperty("hairTop","NaN");
   try{AstralBodyRig.parse(r.toString());fail("NaN");}catch(IllegalArgumentException expected){}
   r=JsonParser.parseString(original).getAsJsonObject();r.getAsJsonObject("mesh").addProperty("cols",Integer.MAX_VALUE);
   try{AstralBodyRig.parse(r.toString());fail("malla enorme");}catch(IllegalArgumentException expected){}
   assertTrue(AstralBodyRig.parse(original).vertexCount()>0);
 }
 @Test public void rigRejectsOutOfImageXAndOversizeReader() throws Exception {
   java.nio.file.Path path=Paths.get("src/main/assets/avatar/rig.json");if(!Files.exists(path))path=Paths.get("app/src/main/assets/avatar/rig.json");
   String original=new String(Files.readAllBytes(path),java.nio.charset.StandardCharsets.UTF_8);JsonObject r=JsonParser.parseString(original).getAsJsonObject();r.getAsJsonArray("headPivot").set(0,new JsonPrimitive(1200));
   try{new AvatarRig(new StringReader(r.toString()));fail("fuera de eje");}catch(IllegalArgumentException expected){}
   char[] chars=new char[100001];java.util.Arrays.fill(chars,' ');try{new AvatarRig(new StringReader(new String(chars)));fail("tamaño");}catch(IllegalArgumentException expected){}
   assertTrue(new AvatarRig(new StringReader(original)).vertexCount()>0);
 }
 @Test public void articulatedProbeRejectsNonFiniteOrShortBuffer(){
   ArticulatedRig.Frame frame=new ArticulatedRig.Frame(new ArticulatedPose());
   try{frame.point(ArticulatedRig.Part.HEAD,Float.NaN,0,new float[2],0);fail("NaN");}catch(IllegalArgumentException expected){}
   try{frame.point(ArticulatedRig.Part.HEAD,1,1,new float[1],0);fail("buffer");}catch(IllegalArgumentException expected){}
 }
}
