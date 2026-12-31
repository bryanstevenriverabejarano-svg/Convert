package salve.core.cognition;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.cognition.ClaimSpanAnchor.*;
import salve.core.cognition.ClaimSpanAnchor.Record;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public class ClaimSpanAnchorTest {
 static final String TEXT="Neral: color azul. Corrijo: rojo. Emoji \ud83d\ude00.";
 static Record record(long id,Origin origin){return new Record(id,42,2,100,origin,TEXT);}
 static Span span(String v){int a=TEXT.indexOf(v);return new Span(a,a+v.length(),v);}
 static Proposal claim(long id,long rev,Span value){return new Proposal(id,rev,span("Neral"),span("color"),value,null);}
 @Test public void exactAnchorIsNotSemanticProof(){
  Anchored a=anchor(Collections.singletonList(record(7,Origin.OWNER_DECLARED)),claim(7,2,span("azul")),()->100).get();
  assertEquals(7,a.recordId);assertEquals(Origin.OWNER_DECLARED,a.origin);assertFalse(a.semanticVerified);
 }
 @Test public void correctionSpanStillDoesNotProveSupersession(){
  Proposal p=new Proposal(7,2,span("Neral"),span("color"),span("rojo"),span("Corrijo"));
  Anchored a=anchor(Collections.singletonList(record(7,Origin.OWNER_DECLARED)),p,()->100).get();assertFalse(a.semanticVerified);
 }
 @Test public void sourceIdentityRevisionAndScopeMustMatch(){
  List<Record> records=Collections.singletonList(record(7,Origin.OWNER_DECLARED));
  assertFalse(anchor(records,claim(8,2,span("azul")),()->100).isPresent());
  assertFalse(anchor(records,claim(7,3,span("azul")),()->100).isPresent());
  assertFalse(anchor(records,claim(7,2,span("azul")),()->99).isPresent());
  assertFalse(anchor(records,claim(7,2,span("azul")),()->0).isPresent());
 }
 @Test public void wrongTextOrCrossSpanRejected(){
  List<Record> records=Collections.singletonList(record(7,Origin.DOCUMENT));
  assertFalse(anchor(records,claim(7,2,new Span(13,17,"rojo")),()->100).isPresent());
  assertFalse(anchor(records,claim(7,2,new Span(0,5,"Neral")),()->100).isPresent());
  assertFalse(anchor(records,claim(7,2,new Span(999,1003,"azul")),()->100).isPresent());
 }
 @Test public void splitSurrogateRejected(){
  int a=TEXT.indexOf("\ud83d\ude00");
  assertFalse(anchor(Collections.singletonList(record(7,Origin.DOCUMENT)),claim(7,2,new Span(a,a+1,TEXT.substring(a,a+1))),()->100).isPresent());
 }
 @Test public void duplicateOfferedIdsRejectedEvenIfOneMatches(){
  assertFalse(anchor(Arrays.asList(record(7,Origin.OWNER_DECLARED),record(7,Origin.FICTION)),claim(7,2,span("azul")),()->100).isPresent());
 }
 @Test public void noAuthorityFromModelOrFiction(){
  Anchored a=anchor(Collections.singletonList(record(7,Origin.FICTION)),claim(7,2,span("azul")),()->100).get();assertFalse(a.semanticVerified);assertEquals(Origin.FICTION,a.origin);
 }
 @Test public void revocationMidCallRejectsAnchor(){
  AtomicInteger n=new AtomicInteger();assertFalse(anchor(Collections.singletonList(record(7,Origin.OWNER_DECLARED)),claim(7,2,span("azul")),()->n.getAndIncrement()==0?100:0).isPresent());
 }
 @Test public void randomWrongLiteralRangesAreRejected(){
  Random r=new Random(8739);List<Record> records=Collections.singletonList(record(7,Origin.DOCUMENT));
  for(int i=0;i<200;i++){int start=r.nextInt(TEXT.length()-4);Span fake=new Span(start,start+4,"zzzz");assertFalse(anchor(records,claim(7,2,fake),()->100).isPresent());}
 }
}
