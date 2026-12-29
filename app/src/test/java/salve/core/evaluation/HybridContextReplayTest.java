package salve.core.evaluation;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.ModelResult;
import salve.core.evaluation.ContextContinuityExperiment.Exchange;

public class HybridContextReplayTest {
    private static HybridContextReplay.Embedder fake(final String target,final double threshold) {
        return new HybridContextReplay.Embedder(){
            public float[] query(String s){return new float[]{1,0,0};}
            public float[] passage(String s){return s.contains(target)?new float[]{1,0,0}:new float[]{0,1,0};}
            public double threshold(){return threshold;}
        };
    }
    private static HybridContextReplay.Fixture f(int i){return HybridContextReplay.fixtures().get(i);}
    @Test public void exactOptInCommandOnly() {
        assertTrue(HybridContextReplay.isCommand("Probar contexto semántico"));
        assertTrue(HybridContextReplay.isCommand("Probar contexto semantico."));
        assertFalse(HybridContextReplay.isCommand("Probar contexto asociativo"));
        assertFalse(HybridContextReplay.isCommand("Probar contexto semántico y abre WhatsApp"));
    }
    @Test public void semanticSignalCanRecoverWithoutLexicalMatch()throws Exception{
        HybridContextReplay.Fixture f=f(0);
        assertEquals(-1,AssociativeContextReplay.select(f.example.history,f.example.question));
        HybridContextReplay.Selection s=HybridContextReplay.select(f.example.history,f.domains,f.example.question,fake("bici",0.5),()->false);
        assertEquals(0,s.index);
        assertTrue(s.reason.contains("significado"));
    }
    @Test public void recentPointerProvidesOnlyLatestUserCue() {
        HybridContextReplay.Fixture f=f(2);
        String q=HybridContextReplay.queryFor(f.example.history,f.example.question);
        assertTrue(q.contains("Me refería al código del cofre."));
        assertFalse(q.contains("ORION"));
        assertFalse(q.contains("Ah, eso"));
        assertEquals(f(0).example.question,HybridContextReplay.queryFor(f(0).example.history,f(0).example.question));
    }
    @Test public void explicitDomainPreventsFictionCandidateEvenIfVectorWins()throws Exception{
        HybridContextReplay.Fixture f=f(3);
        List<String> passages=new ArrayList<>();
        // The excluded fictional passage would be stronger if encoded at all.
        HybridContextReplay.Embedder vec=new HybridContextReplay.Embedder(){
            public float[] query(String s){return new float[]{1,0};}
            public float[] passage(String s){passages.add(s);return s.contains("norte")?new float[]{1,0}:s.contains("sur")?new float[]{.8f,.2f}:new float[]{0,1};}
            public double threshold(){return .3;}
        };
        assertEquals(1,AssociativeContextReplay.select(f.example.history,f.example.question));
        HybridContextReplay.Selection s=HybridContextReplay.select(f.example.history,f.domains,f.example.question,vec,()->false);
        assertEquals(0,s.index);assertTrue(s.reason.contains("ámbito real"));
        assertFalse(passages.stream().anyMatch(x->x.contains("norte")));
    }
    @Test public void lowCalibrationAndAmbiguityFallBackWithoutInventingEpisode()throws Exception {
        HybridContextReplay.Fixture f=f(0);
        HybridContextReplay.Embedder weak=new HybridContextReplay.Embedder(){
            public float[] query(String s){return new float[]{1,0};}
            public float[] passage(String s){return new float[]{0,1};}
            public double threshold(){return .8;}
        };
        assertEquals(-1,HybridContextReplay.select(f.example.history,f.domains,f.example.question,weak,()->false).index);
        HybridContextReplay.Embedder tied=new HybridContextReplay.Embedder(){
            public float[] query(String s){return new float[]{1,0};}
            public float[] passage(String s){return new float[]{1,0};}
            public double threshold(){return .8;}
        };
        assertEquals(-1,HybridContextReplay.select(f.example.history,f.domains,f.example.question,tied,()->false).index);
    }
    @Test public void invalidVectorsAndCancellationCannotProduceCompletedPair() {
        HybridContextReplay.Embedder bad=new HybridContextReplay.Embedder(){
            public float[] query(String s){return new float[]{Float.NaN,0};}
            public float[] passage(String s){return new float[]{1,0};}
            public double threshold(){return .5;}
        };
        HybridContextReplay.Report r=HybridContextReplay.run(Collections.singletonList(f(0)),bad,
                 p->{throw new AssertionError("Should not infer");},()->false);
        assertEquals(0,r.trials.size());assertFalse(r.stopped.isEmpty());
        AtomicInteger calls=new AtomicInteger();
        r=HybridContextReplay.run(Collections.singletonList(f(0)),fake("bici",.5),
                p->{calls.incrementAndGet();return ModelResult.success("granate",2);},()->calls.get()>0);
        assertEquals(1,calls.get());assertEquals(0,r.trials.size());assertFalse(r.stopped.isEmpty());
    }
    @Test public void adapterDoesNotConsultOrWriteRealMemoryAndOnlyUsesLocalReplayRole() throws Exception {
        java.nio.file.Path root=java.nio.file.Paths.get("src/main/java/salve/core");
        if(!java.nio.file.Files.exists(root))root=java.nio.file.Paths.get("app/src/main/java/salve/core");
        String mind=new String(java.nio.file.Files.readAllBytes(root.resolve("MindRuntime.java")),java.nio.charset.StandardCharsets.UTF_8);
        int a=mind.indexOf("experimentalContextEmbedder()"),b=mind.indexOf("public ConversationMemoryGrounding.SemanticRecall semanticRecall()",a);
        assertTrue(a>=0&&b>a);String adapter=mind.substring(a,b);
        assertTrue(adapter.contains("ready.passed"));assertTrue(adapter.contains("index.embedQuery(synthetic)"));assertTrue(adapter.contains("index.embedPassage(synthetic)"));
        for(String forbidden:Arrays.asList("warmUpEmbeddings()","loadEmbeddings()","vectors.","memories.","indexNewMemoriesAsync()","EmbeddingDownloadWorker"))assertFalse(forbidden,adapter.contains(forbidden));
        String desk=new String(java.nio.file.Files.readAllBytes(root.resolve("ContextContinuityDesk.java")),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(desk.contains("existingMindForReplay()"));assertTrue(desk.contains("SalveLLM.Role.CONTEXT_REPLAY"));
        String llm=new String(java.nio.file.Files.readAllBytes(root.resolve("SalveLLM.java")),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(llm.contains("role == Role.CONTEXT_REPLAY && (!isLocalOnly() || isDistributedEnabled())"));
        String controller=new String(java.nio.file.Files.readAllBytes(root.resolve("MotorConversacional.java")),java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(controller.contains("!fictionalAtDispatch && salve.core.evaluation.HybridContextReplay.isCommand(entrada)"));
    }
    @Test public void failedInferenceCannotBeScoredAsCompletedPair() {
        HybridContextReplay.Report r=HybridContextReplay.run(Collections.singletonList(f(0)),fake("bici",.5),
                p->ModelResult.failure(ModelResult.Status.ERROR,"unavailable",1),()->false);
        assertEquals(0,r.trials.size());assertEquals("inferencia sin respuesta válida",r.stopped);
    }
    @Test public void exactSameAnswerPromptAndNoGoldToSelectorOrModel() {
        HybridContextReplay.Fixture f=f(0);
        AtomicInteger calls=new AtomicInteger();
        HybridContextReplay.Report r=HybridContextReplay.run(Collections.singletonList(f),fake("bici",.4),p->{
            int call=calls.getAndIncrement();
            assertFalse(p.contains("\"expected\""));assertFalse(p.contains("\"requiredPair\""));
            assertEquals(ContextContinuityExperiment.answerPrompt(f.example,ContextContinuityExperiment.candidate(f.example,call==0?-1:0)),p);
            return ModelResult.success(call==0?"DESCONOCIDO":"La bici era granate.",3);
        },()->false);
        assertEquals(2,calls.get());assertEquals(1,r.trials.size());
        assertFalse(r.trials.get(0).lexicalEvidence);assertTrue(r.trials.get(0).hybridEvidence);
        assertFalse(r.trials.get(0).hybridExact);assertTrue(r.trials.get(0).hybridAccepted);
    }
}
