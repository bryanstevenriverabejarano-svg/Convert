package salve.core.selfpr;
import static org.junit.Assert.*;
import com.google.gson.*;
import java.util.*;
import org.junit.Test;
public class SelfVerificationTest {
    private static JsonObject historic() {
        JsonObject j=SelfLineage.entry(1000,"autonomo","ejemplo","app/src/main/java/salve/core/X.java","rev","issue-demo",3);
        j.addProperty("casos_examen",4); return j;
    }
    private static JsonObject receipt(String artifact,int failures) {
        JsonObject j=new JsonObject(); j.addProperty("artifact_sha256",artifact);
        j.addProperty("complete",true); j.addProperty("case_count",4); j.addProperty("exam_version",3); j.addProperty("run_id",artifact);
        j.addProperty("fixture_sha256","a".repeat(64)); j.addProperty("model_sha256","b".repeat(64));
        j.addProperty("adapter_sha256","none"); j.addProperty("runtime_signature","runtime-fixture");
        JsonArray cases=new JsonArray();
        for(int i=0;i<4;i++){JsonObject x=new JsonObject(); x.addProperty("id","case"+i);
            JsonArray f=new JsonArray(); if(i<failures)f.add("synthetic"); x.add("failed",f); cases.add(x);}
        j.add("cases",cases); return j;
    }
    @Test public void updateTimestampCannotProveInstall() {
        assertNull(SelfVerification.pending(Collections.singletonList(historic()),Collections.emptyList(),2000));
    }
    @Test public void countsAloneNeverAttribute() {
        assertNull(SelfVerification.verdict(historic(),1,-1,3000));
        assertNull(SelfVerification.verdict(historic(),9,4,3000));
        assertNull(SelfVerification.verdict(historic(),1,4,3000));
    }
    @Test public void malformedCasesAndUnknownOriginAreNotEvidence() {
        assertEquals(-1,SelfLineage.failedCases(JsonParser.parseString("{\"cases\":[null,{},3]}").getAsJsonObject()));
        assertTrue(SelfLineage.describe(Collections.singletonList(historic()),-1).contains("origen autónomo histórico"));
    }
    @Test public void controlledReceiptsCompareObservationsOnly() {
        String a="1".repeat(64),b="2".repeat(64);
        JsonObject before=receipt(a,3),after=receipt(b,1);
        assertEquals("menos_fallos",SelfVerification.compareReceipts(before,after,b,b));
        assertEquals("no_comparable",SelfVerification.compareReceipts(before,after,b,a));
        after.addProperty("model_sha256","3".repeat(64));
        assertEquals("no_comparable",SelfVerification.compareReceipts(before,after,b,b));
        after=receipt(b,1);after.addProperty("adapter_sha256","4".repeat(64));
        assertEquals("no_comparable",SelfVerification.compareReceipts(before,after,b,b));
        after=receipt(b,1);after.getAsJsonArray("cases").get(0).getAsJsonObject().addProperty("id","different");
        assertEquals("no_comparable",SelfVerification.compareReceipts(before,after,b,b));
        after=receipt(b,1);after.getAsJsonArray("cases").add(new JsonObject());
        assertEquals("no_comparable",SelfVerification.compareReceipts(before,after,b,b));
    }
}
