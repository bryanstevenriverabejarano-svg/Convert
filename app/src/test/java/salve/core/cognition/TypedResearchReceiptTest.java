package salve.core.cognition;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;
public class TypedResearchReceiptTest {
 static ModelResult call(){return ModelResult.success("{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"web.search\",\"arguments\":{\"query\":\"synthetic\"}}}",0);}
 static ModelResult reply(String text){return ModelResult.success("{\"mode\":\"respond\",\"message\":\""+text+"\",\"action\":null}",0);}
 static Map<String,CognitiveTurn.Tool> map(CognitiveTurn.Receipt receipt){Map<String,CognitiveTurn.Tool> m=new LinkedHashMap<>();m.put("web.search",new CognitiveTurn.Tool("synthetic research",args->receipt));return m;}
 @Test public void blockedRequiredSearchIsNotCompleted(){
  AtomicInteger calls=new AtomicInteger();
  CognitiveTurn.Outcome out=CognitiveTurn.run((r,repair,left)->{calls.incrementAndGet();return call();},map(CognitiveTurn.Receipt.notExecuted("blocked synthetic private query","No he enviado esa consulta")),()->false,"web.search");
  assertFalse(out.result.isSuccess());assertEquals(1,calls.get());
  assertEquals("failed",out.receipts().get(0).getAsJsonObject().get("status").getAsString());
  assertEquals("NOT_EXECUTED",out.receipts().get(0).getAsJsonObject().get("evidence_status").getAsString());
  assertEquals(1,CognitiveToolAudit.from(out).toJson().get("research_receipts_not_executed").getAsInt());
 }
 @Test public void attemptedButNoSourceAllowsHonestNaturalAnswer(){
  CognitiveTurn.Outcome out=CognitiveTurn.run((r,repair,left)->r.size()==0?call():reply("No encontre fuentes utiles"),map(CognitiveTurn.Receipt.noSource("empty result")),()->false,"web.search");
  assertTrue(out.result.isSuccess());assertEquals("NO_SOURCE",out.receipts().get(0).getAsJsonObject().get("evidence_status").getAsString());
  assertEquals(1,CognitiveToolAudit.from(out).toJson().get("research_receipts_no_source").getAsInt());
  assertFalse(CognitiveToolAudit.from(out).toJson().get("goal_verified").getAsBoolean());
 }
 @Test public void sourceAvailabilityDoesNotBecomeGoalProof(){
  CognitiveTurn.Outcome out=CognitiveTurn.run((r,repair,left)->r.size()==0?call():reply("Encontre una fuente"),map(CognitiveTurn.Receipt.sourcesReturned("synthetic source")),()->false,"web.search");
  assertTrue(out.result.isSuccess());assertEquals(1,CognitiveToolAudit.from(out).toJson().get("research_receipts_sources_not_fact_proof").getAsInt());
  assertFalse(CognitiveToolAudit.from(out).toJson().get("goal_verified").getAsBoolean());
 }
 @Test public void legacyReceiptsKeepExistingShape(){
  CognitiveTurn.Outcome out=CognitiveTurn.run((r,repair,left)->r.size()==0?call():reply("Hola"),map(new CognitiveTurn.Receipt("legacy")),()->false,"web.search");
  assertTrue(out.result.isSuccess());assertFalse(out.receipts().get(0).getAsJsonObject().has("evidence_status"));
 }
}
