package salve.work;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.work.BackgroundGrantGate.Task.*;
public class BackgroundGrantGateTest {
 @Test public void guestCannotIssueOrRunGrant(){
     BackgroundGrantGate g=new BackgroundGrantGate();
     assertNull(g.issue(PLAY,false,1,100));
     String t=g.issue(PLAY,true,1,100);
     assertFalse(g.current(PLAY,t,false,1,101,false));
     assertFalse(g.current(PLAY,t,true,1,102,false));
 }
 @Test public void tokenCannotCrossOwnerOrTask(){
     BackgroundGrantGate g=new BackgroundGrantGate();
     String t=g.issue(DREAM,true,4,50);
     assertFalse(g.current(PLAY,t,true,4,51,false));
     assertFalse(g.current(DREAM,t,true,5,51,false));
     assertFalse(g.current(DREAM,t,true,4,52,false));
 }
 @Test public void noGrantSurvivesProcessRestartOrPauseResume(){
     BackgroundGrantGate g=new BackgroundGrantGate();String t=g.issue(FOCUSED_SLEEP,true,3,200);
     assertFalse(new BackgroundGrantGate().current(FOCUSED_SLEEP,t,true,3,201,false));
     assertFalse(g.current(FOCUSED_SLEEP,t,true,3,201,true));
     assertFalse(g.current(FOCUSED_SLEEP,t,true,3,202,false));
 }
 @Test public void claimOnceAndReplaceDoesNotRetireNewGrant(){
     BackgroundGrantGate g=new BackgroundGrantGate();String old=g.issue(PLAY,true,2,100);
     assertTrue(g.claim(PLAY,old,true,2,101,false));
     assertFalse(g.claim(PLAY,old,true,2,102,false));
     String next=g.issue(PLAY,true,2,103);
     g.finish(PLAY,old);assertTrue(g.claim(PLAY,next,true,2,104,false));
     g.revokeAll();assertFalse(g.current(PLAY,next,true,2,105,false));
 }
 @Test public void expiryAndTimeRollbackInvalidate(){
     BackgroundGrantGate g=new BackgroundGrantGate();String t=g.issue(DREAM,true,1,20);
     assertFalse(g.current(DREAM,t,true,1,20+BackgroundGrantGate.MAX_AGE_MS+1,false));
     String fresh=g.issue(PLAY,true,1,50);
     assertFalse(g.current(PLAY,fresh,true,1,49,false));
 }
}
