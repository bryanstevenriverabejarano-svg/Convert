package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
public class AvatarAudit08ETest {
 private AvatarMotionProtocol.Result walk(){return AvatarMotionProtocol.parse("Bien [[salve_motion:NONE:NEUTRAL:WALK]]");}
 @Test public void duplicateReplyCannotRepeatExplicitBodyCue(){
   AvatarMotion m=new AvatarMotion();m.activate(1);m.beginTurn(1,2,"camina");
   m.response(1,2,walk());long serial=m.snapshot().bodyCueSerial;assertEquals(AvatarBodyCue.WALK,m.snapshot().bodyCue);
   m.response(1,2,walk());assertEquals(serial,m.snapshot().bodyCueSerial);
 }
 @Test public void failedTurnCannotRevivePoseOrSpeech(){
   AvatarMotion m=new AvatarMotion();m.activate(1);m.beginTurn(1,2,"camina");long before=m.snapshot().bodyCueSerial;
   m.error(1,2);m.response(1,2,walk());m.speechPending(1,2,"late");m.speechStart(1,"late");
   assertEquals(before,m.snapshot().bodyCueSerial);assertFalse(m.snapshot().speaking);assertEquals(AvatarMotion.Expression.CONCERNED,m.snapshot().expression);
 }
 @Test public void modelSuffixAloneCannotPersistPose(){
   AvatarMotion m=new AvatarMotion();m.activate(1);m.beginTurn(1,2,"explica caminar");m.response(1,2,walk());
   assertEquals(AvatarBodyCue.KEEP,m.snapshot().bodyCue);assertEquals(0,m.snapshot().bodyCueSerial);
   assertNull(AvatarMotionProtocol.parseCommand("tienes sueño"));assertNull(AvatarMotionProtocol.parseCommand("qué sueño"));
 }
 @Test public void geometryRejectsNonFiniteInputs(){
   AvatarStageLayout a=AvatarStageLayout.fit(500,900,Float.NaN);assertTrue(Float.isFinite(a.centerX));assertEquals(250,a.centerX,.001);
   AvatarStageLayout b=AvatarStageLayout.fit(Float.POSITIVE_INFINITY,Float.NaN,.5f);assertEquals(0,b.height,0);assertTrue(Float.isFinite(b.floor));
 }
 @Test public void rolloverDoesNotRestartOldTurn(){
   AvatarTurn t=new AvatarTurn();t.view(false,false,true,-1,59.7f);assertTrue(t.view(true,true,false,-1,59.9f)>=0);
   assertEquals(-1,t.view(true,true,false,-1,.1f));
   t.grab(Float.MAX_VALUE);assertTrue(t.view(true,false,true,-1,.2f)>=0);
 }
}
