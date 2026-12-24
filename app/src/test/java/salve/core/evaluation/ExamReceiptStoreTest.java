package salve.core.evaluation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ExamReceiptStoreTest {
    private static JsonObject receipt(String model, String fixture, double mark) {
        JsonObject r=new JsonObject();r.addProperty("exam_version",ExamReceiptStore.VERSION);
        r.addProperty("complete",true);r.addProperty("simulated_tools",true);r.addProperty("run_id","synthetic");
        r.addProperty("report","Synthetic test");r.addProperty("duration_ms",1);r.addProperty("mark",mark);
        r.addProperty("fixture_sha256",fixture);r.addProperty("model_sha256",model);
        r.addProperty("runtime_signature","runtime");r.addProperty("case_count",1);
        JsonArray cases=new JsonArray();JsonObject item=new JsonObject();item.addProperty("id","a");
        item.add("failed",new JsonArray());cases.add(item);r.add("cases",cases);return r;
    }
    @Test public void receiptPublishedTogetherAndComparabilityRequiresFingerprints() throws Exception {
        File dir=Files.createTempDirectory("exam-synthetic").toFile();
        String model=ExamReceiptStore.sha256(new byte[]{1}), fixture=ExamReceiptStore.sha256(new byte[]{2});
        assertTrue(ExamReceiptStore.publish(dir,receipt(model,fixture,8),()->false));
        JsonObject read=ExamReceiptStore.read(dir);
        assertEquals("Synthetic test",read.get("report").getAsString());
        assertEquals(8.0,ExamReceiptStore.comparableMark(read,fixture,model,"runtime"),0.0);
        assertNull(ExamReceiptStore.comparableMark(read,fixture,"","runtime"));
        assertNull(ExamReceiptStore.comparableMark(read,model,model,"runtime"));
        assertNull(ExamReceiptStore.comparableMark(read,fixture,model,"other"));
    }
    @Test public void cancellationAndMalformedReceiptPreservePrevious() throws Exception {
        File dir=Files.createTempDirectory("exam-synthetic").toFile();
        String model=ExamReceiptStore.sha256(new byte[]{1}), fixture=ExamReceiptStore.sha256(new byte[]{2});
        assertTrue(ExamReceiptStore.publish(dir,receipt(model,fixture,4),()->false));
        AtomicInteger checks=new AtomicInteger();
        assertFalse(ExamReceiptStore.publish(dir,receipt(model,fixture,8),()->checks.incrementAndGet()>=2));
        JsonObject bad=receipt(model,fixture,9);bad.addProperty("case_count",2);
        assertFalse(ExamReceiptStore.publish(dir,bad,()->false));
        assertEquals(4.0,ExamReceiptStore.read(dir).get("mark").getAsDouble(),0.0);
    }
    @Test public void legacyPartialReceiptNotUsedAsEvidence() throws Exception {
        File dir=Files.createTempDirectory("exam-synthetic").toFile();
        File exam=new File(dir,"exam");assertTrue(exam.mkdirs());
        Files.write(new File(exam,"ultimo.json").toPath(), "{\"exam_version\":2,\"mark\":10}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNull(ExamReceiptStore.read(dir));
    }
    @Test public void actualModelBytesHashedAndCancellable() throws Exception {
        File f=File.createTempFile("exam-synthetic",".bin");
        Files.write(f.toPath(),new byte[]{1,2,3});
        assertEquals(ExamReceiptStore.sha256(new byte[]{1,2,3}),ExamReceiptStore.modelHash(f,()->false));
        try { ExamReceiptStore.modelHash(f,()->true); fail(); } catch(java.io.IOException expected) {}
    }
}
