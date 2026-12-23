package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import java.io.*;
import java.nio.file.*;
import salve.core.compute.*;

public class InferenceAuditRegressionTest {
    @Test public void cancellationAtEntryAndDuringWaitNeverStartsExtraWork() {
        AtomicInteger calls=new AtomicInteger();
        ModelResult r=ModelActivationRetry.run(()->{ calls.incrementAndGet();return ModelResult.success("ok",1); },2,1,()->true,m->{});
        assertEquals(ModelResult.Status.CANCELLED,r.getStatus()); assertEquals(0,calls.get());
        AtomicBoolean paused=new AtomicBoolean();
        r=ModelActivationRetry.run(()->{calls.incrementAndGet();return ModelResult.failure(ModelResult.Status.ERROR,"memoria",1);},2,1,paused::get,m->paused.set(true));
        assertEquals(ModelResult.Status.CANCELLED,r.getStatus()); assertEquals(1,calls.get());
    }
    @Test public void e4bFallbackIsE2bAndThereIsNoLoop() {
        assertEquals(LocalModelPolicy.UNCENSORED_E2B,LocalModelPolicy.next(LocalModelPolicy.UNCENSORED));
        assertEquals(LocalModelPolicy.UNCENSORED_E2B,LocalModelPolicy.downloadFallback(LocalModelPolicy.PRIMARY));
        assertNull(LocalModelPolicy.next(LocalModelPolicy.UNCENSORED_E2B));
        assertFalse(LocalModelPolicy.fallbackAllowed(LocalModelPolicy.UNCENSORED,LocalModelPolicy.UNCENSORED_E2B));
    }
    @Test public void lowMemoryCannotAdmitExtendedContext() {
        ModelMemoryPolicy.Snapshot pressure=new ModelMemoryPolicy.Snapshot(128*ModelMemoryPolicy.MIB,12L*1024*ModelMemoryPolicy.MIB,700*ModelMemoryPolicy.MIB,true);
        assertEquals(0,ModelMemoryPolicy.selectContext(LocalModelPolicy.UNCENSORED,pressure,false));
        assertEquals(0,ModelMemoryPolicy.admitLiteRt(LocalModelPolicy.FALLBACK,pressure,false,false));
        assertTrue(ModelMemoryPolicy.underPressure(pressure));
    }
    @Test public void emptyAndTruncatedResultsNeverPassActivationCheck() {
        assertFalse(ModelResult.success(null,0).isSuccess());
        assertFalse(ModelResult.success(" ",0).isSuccess());
        assertFalse(ModelResult.partial("SALVE_OK","tokens",10).isSuccess());
        assertFalse(ModelActivationCheck.textPass(ModelResult.partial("SALVE_OK","tokens",10)));
        assertTrue(ModelActivationCheck.textPass(ModelResult.success("SALVE_OK",1)));
        assertTrue(ModelActivationCheck.jsonPass(ModelResult.success("{\"resultado\":7}",1)));
        assertFalse(ModelActivationCheck.jsonPass(ModelResult.success("{\"resultado\":8}",1)));
        assertFalse(ModelActivationCheck.jsonPass(ModelResult.success("{\"resultado\":1,\"resultado\":7}",1)));
    }
    @Test public void noIncompleteThoughtMarkersSurviveFinalFilter() {
        assertEquals("",ThinkingFilter.strip("<thi"));
        assertEquals("Hola",ThinkingFilter.strip("Hola<think>sin cerrar"));
        assertEquals("Hola",ThinkingFilter.strip("ficticio<channel|>Hola"));
    }
    @Test public void fallbackReportsAllElapsedTimeAndOrigin() {
        AtomicLong clock=new AtomicLong(1000);
        List<ComputeNode> nodes=Arrays.asList(new ComputeNode("a","A","https://a.example","a".repeat(32)),new ComputeNode("b","B","https://b.example","b".repeat(32)));
        ComputeRouter router=new ComputeRouter(new ComputeRouter.Transport() {
            public ComputeRouter.Health health(ComputeNode node,BooleanSupplier stopped)throws IOException {clock.addAndGet(2000);throw new IOException();}
            public String generate(ComputeNode node,ComputeRouter.Health h,String id,String role,String prompt,BooleanSupplier stopped){throw new AssertionError();}
        },clock::get);
        ModelResult r=router.generate(nodes,true,"EVALUADOR","prueba",()->false,()->{clock.addAndGet(200);return ModelResult.success("respuesta",200).withProvider("Gemma");});
        assertEquals(4200,r.getLatencyMillis());assertEquals(200,r.getInferenceMillis());assertEquals(4000,r.getRoutingMillis());
        assertEquals("Móvil (nodo no disponible)",r.responseOrigin());
    }
    @Test public void incompleteOrAlteredZipCannotBePublished() throws Exception {
        Path tmp=Files.createTempDirectory("salve-zip-check");
        try {
            List<ZipPublicationPolicy.Entry> entries=Arrays.asList(new ZipPublicationPolicy.Entry("a",3,false,891568578L),new ZipPublicationPolicy.Entry("b",2,false));
            Files.write(tmp.resolve("a"),new byte[]{97,98,99});
            assertFalse(ZipPublicationPolicy.complete(tmp.toFile(),entries));
            Files.write(tmp.resolve("b"),new byte[]{1,2});
            assertTrue(ZipPublicationPolicy.complete(tmp.toFile(),entries));
            Files.write(tmp.resolve("a"),new byte[]{97,98,100});
            assertFalse(ZipPublicationPolicy.complete(tmp.toFile(),entries));
            assertThrows(IllegalArgumentException.class,()->ZipPublicationPolicy.validate(List.of(new ZipPublicationPolicy.Entry("../escaped",1,false))));
            assertThrows(IllegalArgumentException.class,()->ZipPublicationPolicy.validate(List.of(new ZipPublicationPolicy.Entry("x",Long.MAX_VALUE,false))));
        } finally { Files.deleteIfExists(tmp.resolve("a"));Files.deleteIfExists(tmp.resolve("b"));Files.deleteIfExists(tmp); }
    }
    @Test public void performanceSummaryDoesNotMixEngines() {
        GenerationSpeed.clear();
        try {
            GenerationSpeed.record(GenerationSpeed.measure(0,100,1000,"a b c","E4B/4k"));
            GenerationSpeed.record(GenerationSpeed.measure(0,2000,3000,"a b c","E2B/7k"));
            assertTrue(GenerationSpeed.summary(),GenerationSpeed.summary().contains("media de 1"));
            assertTrue(GenerationSpeed.summary(),GenerationSpeed.summary().contains("2,0 s"));
        } finally { GenerationSpeed.clear(); }
    }
    @Test public void auxiliariesHaveNoTextCapability() throws Exception {
        File optional=new File("src/main/assets/config/models_optional.json");
        if(!optional.exists())optional=new File("app/src/main/assets/config/models_optional.json");
        ModelCatalog catalog=ModelCatalog.read(new FileInputStream(optional));
        for(ModelCatalog.Entry e:catalog.getEntries()) if(e.artifactKind!=ModelCatalog.ArtifactKind.LANGUAGE_MODEL) {
            assertFalse(e.declaredCapabilities.contains(ModelCatalog.Capability.TEXT));
            assertNull(catalog.selectDownload(EnumSet.of(ModelCatalog.Capability.TEXT),e.id));
        }
    }
    @Test public void actualEvaluationCountsOnlyOracleMatchesAndHonorsCancellation() {
        AtomicInteger call=new AtomicInteger();
        String report=ModelActivationCheck.evaluate(prompt -> {
            String[] outputs={"SALVE_OK","{\"resultado\":7}","42","2, 5, 8"};
            return ModelResult.success(outputs[call.getAndIncrement()],100);
        },()->false,"synthetic");
        assertTrue(report,report.contains("Comprobadas: 3/4; ejecutadas: 4"));
        assertTrue(report,report.contains("p95 100 ms"));
        String stopped=ModelActivationCheck.evaluate(prompt->{throw new AssertionError();},()->true,"synthetic");
        assertTrue(stopped,stopped.contains("ejecutadas: 0"));
    }
}
