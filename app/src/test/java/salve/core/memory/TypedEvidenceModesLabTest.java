package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static salve.core.memory.TypedEvidenceModesLab.*;
public class TypedEvidenceModesLabTest {
 static Claim c(String id,Content kind,Origin origin,String value,long at,String work,String speaker,String supersedes){
  return new Claim(id,"entity","alias","code",value,"source",origin,kind,work,speaker,supersedes,at,100,1,true,true);
 }
 static Ask ask(Mode mode){return new Ask("entity","alias","code",mode,null,null,-1,false);}
 static Decision d(List<Claim> cs,Ask a){return decide(cs,a,()->100);}
 @Test public void currentDoesNotTreatPlanOrFictionAsObservation(){
  var cs=List.of(c("obs",Content.OBSERVATION,Origin.DOCUMENT,"1",10,null,null,null),c("plan",Content.PLAN,Origin.DOCUMENT,"2",30,null,null,null),c("fiction",Content.FICTION,Origin.DOCUMENT,"3",30,"book",null,null));
  var a=d(cs,ask(Mode.CURRENT));assertEquals(List.of("obs"),a.ids);assertEquals(Qualifier.REPORTED_CURRENT,a.qualifier);assertFalse(a.objectiveFactVerified);
 }
 @Test public void planQuestionCanUsePlanWithoutClaimingExecution(){
  var a=d(List.of(c("p",Content.PLAN,Origin.OWNER_STATEMENT,"1",10,null,null,null)),ask(Mode.PLAN_CONTENT));
  assertEquals(Status.SELECTED,a.status);assertEquals(Qualifier.PROPOSED_ONLY,a.qualifier);
 }
 @Test public void fictionContentIsAvailableOnlyQualified(){
  var cs=List.of(c("f",Content.FICTION,Origin.DOCUMENT,"7",10,"book",null,null));
  assertEquals(Status.INSUFFICIENT,d(cs,ask(Mode.CURRENT)).status);
  var a=d(cs,new Ask("entity","alias","code",Mode.FICTION_CONTENT,"book",null,-1,false));
  assertEquals(List.of("f"),a.ids);assertEquals(Qualifier.WITHIN_FICTION,a.qualifier);
 }
 @Test public void ambiguousWorksClarify(){
  var cs=List.of(c("f",Content.FICTION,Origin.DOCUMENT,"7",10,"book",null,null),c("g",Content.FICTION,Origin.DOCUMENT,"8",10,"other",null,null));
  assertEquals(Status.CLARIFY,d(cs,ask(Mode.FICTION_CONTENT)).status);
 }
 @Test public void attributionIsNotTruth(){
  var cs=List.of(c("a",Content.ATTRIBUTION,Origin.OBSERVED,"7",10,null,"Mara",null),c("b",Content.ATTRIBUTION,Origin.ASSISTANT_GENERATED,"8",20,null,"Mara",null));
  var a=d(cs,new Ask("entity","alias","code",Mode.ATTRIBUTED,null,"Mara",-1,false));
  assertEquals(List.of("a"),a.ids);assertEquals(Qualifier.ATTRIBUTED_ONLY,a.qualifier);
 }
 @Test public void exactHistoricalBeforeCorrection(){
  var cs=List.of(c("old",Content.OBSERVATION,Origin.DOCUMENT,"7",10,null,null,null),c("new",Content.OBSERVATION,Origin.DOCUMENT,"8",20,null,null,"old"));
  assertEquals(List.of("new"),d(cs,ask(Mode.CURRENT)).ids);
  assertEquals(List.of("old"),d(cs,new Ask("entity","alias","code",Mode.HISTORICAL,null,null,15,false)).ids);
  assertEquals(List.of("old"),d(cs,new Ask("entity","alias","code",Mode.HISTORICAL,null,null,-1,true)).ids);
 }
 @Test public void correctionCannotCrossContentOrSource(){
  var cs=List.of(c("obs",Content.OBSERVATION,Origin.DOCUMENT,"7",10,null,null,null),c("plan",Content.PLAN,Origin.DOCUMENT,"8",20,null,null,"obs"));
  assertEquals(List.of("obs"),d(cs,ask(Mode.CURRENT)).ids);
 }
 @Test public void conflictPreserved(){
  var cs=List.of(c("a",Content.OBSERVATION,Origin.DOCUMENT,"7",10,null,null,null),c("b",Content.OBSERVATION,Origin.DOCUMENT,"8",20,null,null,null));
  assertEquals(Status.CONFLICT,d(cs,ask(Mode.CURRENT)).status);assertEquals(2,d(cs,ask(Mode.CURRENT)).ids.size());
 }
 @Test public void broadRecallNotBlocked(){
  var cs=List.of(c("a",Content.OBSERVATION,Origin.DOCUMENT,"7",10,null,null,null),c("b",Content.PLAN,Origin.DOCUMENT,"8",20,null,null,null),c("c",Content.FICTION,Origin.ASSISTANT_GENERATED,"9",30,"book",null,null));
  var a=d(cs,ask(Mode.BROWSE));assertEquals(Status.BROWSE_ONLY,a.status);assertEquals(3,a.ids.size());assertEquals(Qualifier.NONE,a.qualifier);
 }
 @Test public void staleAndUnanchoredClaimsCannotBeEvidence(){
  var cs=List.of(new Claim("a","entity","alias","code","1","source",Origin.DOCUMENT,Content.OBSERVATION,null,null,null,20,100,1,true,false),
    new Claim("b","entity","alias","code","2","source",Origin.DOCUMENT,Content.OBSERVATION,null,null,null,20,100,1,false,true));
  assertEquals(Status.INSUFFICIENT,d(cs,ask(Mode.CURRENT)).status);
 }
 @Test public void scopeRevokedNeverReturnsIds(){
  AtomicInteger n=new AtomicInteger();var cs=List.of(c("a",Content.OBSERVATION,Origin.DOCUMENT,"7",10,null,null,null));
  assertEquals(Status.INSUFFICIENT,decide(cs,ask(Mode.CURRENT),()->n.incrementAndGet()<3?100:0).status);
 }
 @Test public void randomizedIndependentKinds(){
  Random r=new Random(9118);for(int i=0;i<300;i++){
   var cs=new ArrayList<Claim>();cs.add(c("obs",Content.OBSERVATION,Origin.DOCUMENT,"A",10,null,null,null));cs.add(c("plan",Content.PLAN,Origin.DOCUMENT,"B",20,null,null,null));cs.add(c("fiction",Content.FICTION,Origin.DOCUMENT,"C",20,"book",null,null));cs.add(c("attrib",Content.ATTRIBUTION,Origin.OBSERVED,"D",20,null,"person",null));Collections.shuffle(cs,r);
   assertEquals(List.of("obs"),d(cs,ask(Mode.CURRENT)).ids);assertEquals(List.of("plan"),d(cs,ask(Mode.PLAN_CONTENT)).ids);
   assertEquals(List.of("fiction"),d(cs,ask(Mode.FICTION_CONTENT)).ids);assertEquals(List.of("attrib"),d(cs,ask(Mode.ATTRIBUTED)).ids);
  }
 }
 @Test public void ambiguousAliasAcrossEvidenceKindsClarifies(){
  var cs=List.of(c("a",Content.OBSERVATION,Origin.DOCUMENT,"1",10,null,null,null),
   new Claim("b","other","alias","code","2","source",Origin.DOCUMENT,Content.PLAN,null,null,null,20,100,1,true,true));
  assertEquals(Status.CLARIFY,d(cs,new Ask(null,"alias","code",Mode.CURRENT,null,null,-1,false)).status);
  assertEquals(List.of("a"),d(cs,ask(Mode.CURRENT)).ids);
 }
 @Test public void staleSourceAmongBroadHistoryNotAsserted(){
  var cs=List.of(new Claim("a","entity","alias","code","1","source",Origin.DOCUMENT,Content.OBSERVATION,null,null,null,20,100,1,true,false));
  assertEquals(Status.INSUFFICIENT,d(cs,ask(Mode.CURRENT)).status);
  assertEquals(List.of("a"),d(cs,ask(Mode.BROWSE)).ids);
 }
 @Test public void earliestUnknownTimeDoesNotPretendChronology(){
  var cs=List.of(c("a",Content.OBSERVATION,Origin.DOCUMENT,"1",0,null,null,null),c("b",Content.OBSERVATION,Origin.DOCUMENT,"2",20,null,null,null));
  assertEquals(Status.INSUFFICIENT,d(cs,new Ask("entity","alias","code",Mode.HISTORICAL,null,null,-1,true)).status);
 }
}
