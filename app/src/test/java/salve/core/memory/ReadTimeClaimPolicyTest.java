package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.memory.ReadTimeClaimPolicy.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public class ReadTimeClaimPolicyTest {
 static Claim c(String id,String entity,String value,String source,long at,Origin origin,String old,boolean verified){return new Claim(id,entity,"alias","attribute",value,source,at,origin,old,100,verified);}
 static Ask current(){return new Ask("a","alias","attribute",-1);}
 static Claim first(){return c("old","a","blue","owner-1",10,Origin.OWNER_STATEMENT,null,true);}
 @Test public void explicitSameSourceCorrectionOnlyAffectsCurrentAnswer(){
  List<Claim> records=Arrays.asList(first(),c("new","a","red","owner-1",20,Origin.OWNER_STATEMENT,"old",true));
  Decision d=decide(records,current(),()->100);assertEquals(Kind.ANSWER_WITH_SOURCE,d.kind);assertEquals(Collections.singletonList("new"),d.evidenceIds);assertFalse(d.objectiveFactVerified);
  d=decide(records,new Ask("a","alias","attribute",15),()->100);assertEquals(Collections.singletonList("old"),d.evidenceIds);assertEquals(2,records.size());
 }
 @Test public void conflictingOtherSourceCannotEraseEarlierClaim(){
  Decision d=decide(Arrays.asList(first(),c("new","a","red","owner-2",20,Origin.OWNER_STATEMENT,"old",true)),current(),()->100);
  assertEquals(Kind.QUALIFY_CONFLICT,d.kind);assertEquals(Arrays.asList("new","old"),d.evidenceIds);
 }
 @Test public void noCorrectionEvenSameOwnerMeansQualifiedConflict(){
  assertEquals(Kind.QUALIFY_CONFLICT,decide(Arrays.asList(first(),c("new","a","red","owner-1",20,Origin.OWNER_STATEMENT,null,true)),current(),()->100).kind);
 }
 @Test public void ambiguityAndExplicitPerson(){
  List<Claim> records=Arrays.asList(first(),c("other","b","red","owner-1",20,Origin.OWNER_STATEMENT,null,true));
  assertEquals(Kind.CLARIFY_ALIAS,decide(records,new Ask(null,"alias","attribute",-1),()->100).kind);
  assertEquals(Collections.singletonList("old"),decide(records,current(),()->100).evidenceIds);
 }
 @Test public void anchoredSubstringDoesNotBecomeSemanticProof(){
  List<Claim> records=Arrays.asList(c("x","a","red","source",12,Origin.DOCUMENT,null,false),c("y","a","red","model",20,Origin.ASSISTANT_TEXT,null,true));
  assertEquals(Kind.INSUFFICIENT_EVIDENCE,decide(records,current(),()->100).kind);
 }
 @Test public void fictionIsNotFactualEvidenceButRecordIsKept(){
  List<Claim> records=Arrays.asList(first(),c("fiction","a","red","book",40,Origin.FICTION,null,true));
  assertEquals(Collections.singletonList("old"),decide(records,current(),()->100).evidenceIds);assertEquals(2,records.size());
 }
 @Test public void wrongDateAndUnknownDateDoNotAssertHistoricalEvidence(){
  assertEquals(Kind.INSUFFICIENT_EVIDENCE,decide(Arrays.asList(first(),c("unknown","a","blue","owner-1",0,Origin.OWNER_STATEMENT,null,true)),new Ask("a","alias","attribute",5),()->100).kind);
 }
 @Test public void scopeRevocationOrDuplicateIdsFailClosed(){
  AtomicInteger n=new AtomicInteger();assertEquals(Kind.INSUFFICIENT_EVIDENCE,decide(Collections.singletonList(first()),current(),()->n.getAndIncrement()==0?100:0).kind);
  assertEquals(Kind.INSUFFICIENT_EVIDENCE,decide(Arrays.asList(first(),first()),current(),()->100).kind);
 }
 @Test public void manyRandomizedContradictionsNeverChooseLatestSilently(){
  Random random=new Random(7319);
  for(int i=0;i<200;i++){
   List<Claim> records=new ArrayList<>(Arrays.asList(first(),c("new","a","color-"+i,"source-"+random.nextInt(999),20+random.nextInt(100),Origin.DOCUMENT,"old",true)));
   Collections.shuffle(records,random);
   assertEquals(Kind.QUALIFY_CONFLICT,decide(records,current(),()->100).kind);
  }
 }
}
