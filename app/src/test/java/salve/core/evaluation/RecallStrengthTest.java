package salve.core.evaluation;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import static salve.core.evaluation.RecallStrength.*;
public class RecallStrengthTest {
 @Test public void actualVerifiedSpacedReceiptAndDiverseContext(){
  RecallStrength s=new RecallStrength(7),a=s.receive(1,7,DAY,1,true,true,true);
  assertEquals(1,a.spaced);RecallStrength b=a.receive(2,7,DAY+HOUR,1,true,true,true);assertEquals(1,b.spaced);assertEquals(2,b.lastSeq);
  assertSame(b,b.receive(1,7,2*DAY,2,true,true,true));assertSame(b,b.receive(3,7,2*DAY,2,false,true,true));assertSame(b,b.receive(3,6,2*DAY,2,true,true,true));assertSame(b,b.receive(3,7,2*DAY,2,true,false,true));
  RecallStrength c=b.receive(3,7,2*DAY,2,true,true,true);assertEquals(2,c.spaced);assertEquals(2,Integer.bitCount(c.contexts));assertTrue(c.bonus(2*DAY,2)>b.bonus(2*DAY,2));
  RecallStrength failure=c.receive(4,7,3*DAY,2,true,true,false);assertEquals(c.spaced,failure.spaced);assertTrue(failure.bonus(3*DAY,2)<c.bonus(3*DAY,2));
  assertTrue(c.bonus(1000*DAY,2)>0);assertEquals(0,new RecallStrength(8).bonus(1000*DAY,2),0);
 }
 @Test public void countersSaturateAndDoNotStoreEveryUse(){
  RecallStrength s=new RecallStrength(9);for(int i=1;i<=1000;i++)s=s.receive(i,9,i*DAY,i%32,true,true,true);
  assertEquals(255,s.spaced);assertEquals(1000,s.lastSeq);assertEquals(32,Integer.bitCount(s.contexts));assertTrue(s.bonus(1000*DAY,0)<=MAX_BONUS);assertTrue(s.bonus(10000*DAY,0)>0);
  RecallStrength restored=new RecallStrength(s.revision,s.lastSeq,s.lastVerified,s.spaced,s.contexts,s.failures);assertEquals(s.bonus(1000*DAY,0),restored.bonus(1000*DAY,0),0);assertSame(restored,restored.receive(1000,9,1001*DAY,2,true,true,true));
 }
 @Test public void reinforcedAssociationsCannotHideOriginalRareOrCorrectedSources(){
  RecallStrength p=new RecallStrength(4);for(int i=1;i<=20;i++)p=p.receive(i,4,i*DAY,i%4,true,true,true);
  List<Candidate> base=List.of(new Candidate(17,1,.95,null),new Candidate(11,2,.93,null),new Candidate(3,3,.91,null),new Candidate(50,1,.9,null));
  List<Candidate> near=List.of(new Candidate(25,4,.86,p),new Candidate(29,4,.84,p),new Candidate(30,4,.83,p),new Candidate(26,5,.88,p),new Candidate(99,4,.4,p),new Candidate(17,1,.95,null));
  List<Long> out=protectedUnion(base,near,21*DAY,1,2);assertEquals(List.of(17L,11L,3L,50L,25L,29L),out);
  assertEquals(List.of(17L,11L,3L,50L),protectedUnion(base,near,21*DAY,1,0));assertTrue(protectedUnion(List.of(),near,21*DAY,1,2).isEmpty());
 }
 @Test public void malformedStateAndBudgetFailClosed(){
  try{new RecallStrength(1,5,0,2,0,0);fail();}catch(IllegalArgumentException expected){}
  try{protectedUnion(List.of(new Candidate(1,1,.9,null)),List.of(),DAY,1,3);fail();}catch(IllegalArgumentException expected){}
  try{new Candidate(1,1,Double.NaN,null);fail();}catch(IllegalArgumentException expected){}
 }
}
