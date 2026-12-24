package salve.core.schema;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import salve.core.mind.SelfModelJournal;
public class ScopedAbstractionTest {
 static final String VALID="{\"esquemas\":[{\"esquema\":\"soporte\",\"sostenido\":\"mesa\",\"soporte\":\"suelo\"}]}";
 static final class Store implements SelfModelJournal.Store {
  String contents; boolean fail;
  public String read(){return contents;}
  public void write(String data) throws Exception {if(fail)throw new java.io.IOException("synthetic");contents=data;}
 }
 @Test public void revokedDuringGenerationNeverPersistsOrReturnsCandidate() {
  Store local=new Store(); ConceptStore store=new ConceptStore(local,()->1);
  AtomicBoolean valid=new AtomicBoolean(true);
  assertNull(ScopedAbstraction.run(store,"mesa","",true,p->{valid.set(false); return VALID;},
    valid::get,mutation->valid.get() && mutation.getAsBoolean()));
  assertNull(local.contents);assertTrue(store.all().isEmpty());assertTrue(store.pending(5).isEmpty());
 }
 @Test public void commitGateRechecksAfterGeneration() {
  Store local=new Store();ConceptStore store=new ConceptStore(local,()->1);
  assertNull(ScopedAbstraction.run(store,"mesa","",true,p->VALID,()->true,mutation->false));
  assertNull(local.contents);assertTrue(store.all().isEmpty());
 }
 @Test public void failedStoreDoesNotPublishOrPretendAnAnchor() {
  Store local=new Store();local.fail=true;ConceptStore store=new ConceptStore(local,()->1);
  assertNull(ScopedAbstraction.run(store,"mesa","",true,p->VALID,()->true,mutation->mutation.getAsBoolean()));
  assertNull(store.find("mesa")); assertNull(local.contents);
 }
 @Test public void successPersistsOnlyAnExplicitHypothesisAndSurvivesRestart() {
  Store local=new Store();ConceptStore store=new ConceptStore(local,()->1);
  ConceptStore.Concept result=ScopedAbstraction.run(store,"mesa","",true,p->VALID,()->true,mutation->mutation.getAsBoolean());
  assertNotNull(result);assertTrue(result.source.contains("hipótesis"));
  assertNotNull(new ConceptStore(local,()->2).find("mesa"));
 }
 @Test public void cancelledMissingConceptCannotQueueDreamWork() {
  Store local=new Store();ConceptStore store=new ConceptStore(local,()->1);
  AtomicBoolean valid=new AtomicBoolean(true);
  assertNull(ScopedAbstraction.run(store,"mesa","",true,p->{valid.set(false);throw new java.io.IOException();},
    valid::get,m->valid.get() && m.getAsBoolean()));
  assertTrue(store.pending(5).isEmpty());assertNull(local.contents);
 }
}
