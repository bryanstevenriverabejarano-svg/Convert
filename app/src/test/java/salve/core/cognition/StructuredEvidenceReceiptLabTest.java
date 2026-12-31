package salve.core.cognition;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static salve.core.cognition.StructuredEvidenceReceiptLab.*;
public class StructuredEvidenceReceiptLabTest {
 static Snapshot s(String id,long rev,Origin o,Kind k,boolean verified,boolean complete,Field... fields){return new Snapshot(id,rev,100,10,o,k,verified,complete,List.of(fields));}
 static Proposal p(Snapshot s,String e,String k,String v){return new Proposal(s.source,s.revision,s.digest(),e,k,v);}
 static Field f(String e,String k,String v){return new Field(e,k,v);}
 @Test public void actualStructuredFieldsCanRepresentNewDomains(){
  Snapshot s=s("tool",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("shape","color","RED"),f("shape","rotation","45"),f("report","page_count","3"));
  assertEquals("RED",validate(List.of(s),p(s,"shape","color","RED"),()->100).orElseThrow().value);
  assertEquals("3",validate(List.of(s),p(s,"report","page_count","3"),()->100).orElseThrow().value);
 }
 @Test public void wrongValueOrFieldCannotBeAnchored(){
  Snapshot s=s("tool",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("shape","color","RED"));
  assertTrue(validate(List.of(s),p(s,"shape","color","BLUE"),()->100).isEmpty());
  assertTrue(validate(List.of(s),p(s,"other","color","RED"),()->100).isEmpty());
 }
 @Test public void planAndObservationRetainKinds(){
  Snapshot a=s("a",1,Origin.DOCUMENT_FIELD,Kind.PLAN,true,true,f("test","code","ONE"));
  Snapshot b=s("b",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("test","code","TWO"));
  var x=validate(List.of(a,b),p(a,"test","code","ONE"),()->100).orElseThrow();assertEquals(Kind.PLAN,x.kind);assertFalse(x.objectiveFactVerified);
  assertEquals(Kind.OBSERVATION,validate(List.of(a,b),p(b,"test","code","TWO"),()->100).orElseThrow().kind);
 }
 @Test public void oldRevisionCannotBeReused(){
  Snapshot a=s("source",1,Origin.DOCUMENT_FIELD,Kind.OBSERVATION,true,true,f("x","y","old"));
  Snapshot b=s("source",2,Origin.DOCUMENT_FIELD,Kind.OBSERVATION,true,true,f("x","y","new"));
  assertTrue(validate(List.of(b),p(a,"x","y","old"),()->100).isEmpty());
 }
 @Test public void noFakeControllerReceipt(){
  Snapshot a=s("source",1,Origin.ASSISTANT_TEXT,Kind.OBSERVATION,true,true,f("x","y","old"));
  Snapshot b=s("new",1,Origin.DOCUMENT_FIELD,Kind.OBSERVATION,false,true,f("x","y","old"));
  Snapshot c=s("partial",1,Origin.DOCUMENT_FIELD,Kind.OBSERVATION,true,false,f("x","y","old"));
  for(Snapshot q:List.of(a,b,c))assertTrue(validate(List.of(q),p(q,"x","y","old"),()->100).isEmpty());
 }
 @Test public void duplicateFieldAndSnapshotRejected(){
  assertThrows(IllegalArgumentException.class,()->s("source",1,Origin.DOCUMENT_FIELD,Kind.OBSERVATION,true,true,f("x","y","old"),f("x","y","new")));
  Snapshot a=s("a",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("x","y","v"));
  assertTrue(validate(List.of(a,a),p(a,"x","y","v"),()->100).isEmpty());
 }
 @Test public void digestCoversAllMetadata(){
  Snapshot a=s("a",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("x","y","v"));
  Snapshot b=s("a",1,Origin.OBSERVED_TOOL,Kind.PLAN,true,true,f("x","y","v"));
  assertFalse(Arrays.equals(a.digest(),b.digest()));assertTrue(validate(List.of(b),p(a,"x","y","v"),()->100).isEmpty());
 }
 @Test public void revokedSessionReturnsNothing(){
  Snapshot a=s("a",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("x","y","v"));
  AtomicInteger n=new AtomicInteger();assertTrue(validate(List.of(a),p(a,"x","y","v"),()->n.incrementAndGet()<2?100:0).isEmpty());
 }
 @Test public void defensiveDigestAndFieldOrder(){
  Snapshot a=s("a",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("x","z","v"),f("x","a","v"));
  Snapshot b=s("a",1,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f("x","a","v"),f("x","z","v"));
  assertArrayEquals(a.digest(),b.digest());byte[] d=a.digest();d[0]^=1;assertArrayEquals(a.digest(),b.digest());
 }
 @Test public void randomizedExactAndTampered500(){
  Random r=new Random(3918);for(int i=0;i<500;i++){
   String entity="e"+r.nextInt(100000),key="p"+r.nextInt(100000),value="v"+r.nextInt(100000);
   Snapshot a=s("s"+i,i,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,f(entity,key,value));
   assertTrue(validate(List.of(a),p(a,entity,key,value),()->100).isPresent());
   assertTrue(validate(List.of(a),p(a,entity,key,value+"x"),()->100).isEmpty());
  }
 }
}
