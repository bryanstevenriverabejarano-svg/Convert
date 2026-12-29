package salve.core.evaluation;

import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.memory.LocalMemoryInspection;
import static org.junit.Assert.*;

public class AudioArchiveRecallTest {
    private static AudioArchiveRecall.Entry entry(int i,long row,long shift,String type,String modality,String value,String episode){
        long at=AudioArchiveRecall.dispatched(i)+shift;
        JsonObject obj=new JsonObject();obj.addProperty("type",type);obj.addProperty("origin_modality",modality);
        obj.addProperty("episode_id",episode);obj.addProperty("time_ms",at);obj.addProperty("content",value);
        return new AudioArchiveRecall.Entry(row,at,-1,obj.toString());
    }
    private static AudioArchiveRecall.Entry valid(int i,long id){return entry(i,id,0,"user_message","written",AudioArchiveRecall.expected(i),UUID.randomUUID().toString());}
    private static String[] actual(){String[] a=new String[6];for(int i=0;i<6;i++)a[i]=AudioArchiveRecall.expected(i);return a;}
    private static float[] v(int i){float[] v=new float[768];v[i]=1;return v;}
    @Test public void commandUsesProtectedLocalRoute(){String cmd="Busca en mis recuerdos de audio: prueba del archivo local";assertTrue(AudioArchiveRecall.isCommand(cmd));assertTrue(LocalMemoryInspection.handles(cmd));assertFalse(AudioArchiveRecall.isCommand(cmd+" otro"));}
    @Test public void sourceRouteKeepsOriginalVerifiedGate()throws Exception{
        java.nio.file.Path p=java.nio.file.Paths.get("src/main/java/salve/core/MotorConversacional.java");
        if(!java.nio.file.Files.exists(p))p=java.nio.file.Paths.get("app/src/main/java/salve/core/MotorConversacional.java");
        String s=new String(java.nio.file.Files.readAllBytes(p), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(s.contains("audioArchiveRequested = !literalMemoryEnvelope"));
        assertTrue(s.indexOf("AudioArchiveRecall.isCommand(entrada)")<s.indexOf("IsolatedReportDraft.handles"));
        assertTrue(s.contains("(visualRequested || audioArchiveRequested) && (topic == null || entradaPorVoz)"));
        assertTrue(s.contains("ownerGate.getAsBoolean() ? AudioArchiveDesk.retrieve(this,stamp,ownerGate)"));
        assertTrue(s.contains("if(!ownerGate.getAsBoolean())result=\"Prueba de audio de archivo detenida"));
        assertTrue(s.indexOf("isPrivateBudgetInput(topic)")<s.indexOf("AudioArchiveDesk.retrieve("));
        assertTrue(s.indexOf("vida.handles(topic)")<s.indexOf("AudioArchiveDesk.retrieve("));
    }
    @Test public void selectsOnlyExactActualWrittenEpisode(){AudioArchiveRecall.Source s=AudioArchiveRecall.select(0,Collections.singletonList(valid(0,8)));assertNotNull(s);assertEquals(8,s.row);assertEquals(AudioArchiveRecall.expected(0),s.text);assertTrue(s.synced);}
    @Test public void failsMissingAmbiguousWrongContentVoiceOrTime(){
        assertNull(AudioArchiveRecall.select(0,Collections.emptyList()));assertNull(AudioArchiveRecall.select(0,Arrays.asList(valid(0,1),valid(0,2))));
        String uuid=UUID.randomUUID().toString();
        assertNull(AudioArchiveRecall.select(0,Collections.singletonList(entry(0,1,16000,"user_message","written",AudioArchiveRecall.expected(0),uuid))));
        assertNull(AudioArchiveRecall.select(0,Collections.singletonList(entry(0,1,0,"voice_message","voice_transcript",AudioArchiveRecall.expected(0),uuid))));
        assertNull(AudioArchiveRecall.select(0,Collections.singletonList(entry(0,1,0,"user_message","written",AudioArchiveRecall.expected(0)+" extra",uuid))));
    }
    @Test public void requiresSixDistinctActualEpisodes(){AudioArchiveRecall.Source[] sources=new AudioArchiveRecall.Source[6];for(int i=0;i<6;i++)sources[i]=AudioArchiveRecall.select(i,Collections.singletonList(valid(i,i+1)));assertTrue(AudioArchiveRecall.complete(sources));sources[5]=null;assertFalse(AudioArchiveRecall.complete(sources));}
    @Test public void ranksAllSixActualDocumentsAgainstSixAudioCues()throws Exception{
        AtomicInteger n=new AtomicInteger();AudioArchiveRecall.Result m=AudioArchiveRecall.compare(actual(),new AudioArchiveRecall.Encoder(){public float[] text(String s){int i=n.getAndIncrement();assertEquals("title: none | text: "+AudioArchiveRecall.expected(i),s);return v(i);}public float[] audio(int i){return v(i);}},()->false);assertEquals(6,n.get());assertEquals(6,m.top1);assertEquals(1,m.minMargin,1e-6);}
    @Test public void tieIsNotSuccess()throws Exception{AudioArchiveRecall.Result m=AudioArchiveRecall.compare(actual(),new AudioArchiveRecall.Encoder(){public float[] text(String s){return v(0);}public float[] audio(int i){return v(0);}},()->false);assertEquals(0,m.top1);assertEquals(0,m.minMargin,1e-6);}
    @Test(expected=IllegalArgumentException.class) public void sourceAbsentDoesNotFallBack()throws Exception{String[] a=actual();a[0]=null;AudioArchiveRecall.compare(a,new AudioArchiveRecall.Encoder(){public float[] text(String s){throw new AssertionError();}public float[] audio(int i){throw new AssertionError();}},()->false);}
    @Test(expected=InterruptedException.class) public void cancellationBeforeReading()throws Exception{AudioArchiveRecall.compare(actual(),new AudioArchiveRecall.Encoder(){public float[] text(String s){throw new AssertionError();}public float[] audio(int i){throw new AssertionError();}},()->true);}
}
