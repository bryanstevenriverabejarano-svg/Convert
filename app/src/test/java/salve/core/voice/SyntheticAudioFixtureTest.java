package salve.core.voice;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import salve.core.ModelResult;
import salve.core.trace.ExecutionJournal;
import java.util.Arrays;
import static org.junit.Assert.*;

public class SyntheticAudioFixtureTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    @Test public void fixtureChoicesAreFreshAndNotInGemmaPrompt() {
        String[] fixtures=SyntheticAudioFixture.phrases();
        assertEquals(5,fixtures.length);
        for(String fixture: fixtures) {
            assertFalse(DirectAudioProbe.PROMPT.contains(fixture));
            assertFalse(DirectAudioProbe.SYSTEM.contains(fixture));
            assertFalse(EarMode.PROMPT.contains(fixture));
            assertFalse(EarMode.SYSTEM.contains(fixture));
        }
        fixtures[0]="changed";
        assertNotEquals("changed",SyntheticAudioFixture.phrases()[0]);
    }
    @Test public void resamples22050To16kWithoutLosingDurationOrChangingSource() {
        float[] src=new float[22050];
        for(int i=0;i<src.length;i++) src[i]=(float)(0.2*Math.sin(i*2*Math.PI*300/22050));
        float[] copy=src.clone();
        byte[] wav=SyntheticAudioFixture.wav(src,22050);
        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(wav);
        assertEquals(1000,signal.durationMs);
        assertEquals(44+32000,wav.length);
        assertTrue(signal.rms > 4500 && signal.rms < 4800);
        assertArrayEquals(copy,src,0);
    }
    @Test public void preserves16kEdgesAndQuietInternalPause() {
        float[] src=new float[16000];
        src[0]=0.1f; src[15999]=-0.1f;
        byte[] wav=SyntheticAudioFixture.wav(src,16000);
        assertEquals(3277,(short)((wav[44]&255)|((wav[45]&255)<<8)));
        assertEquals(-3277,(short)((wav[wav.length-2]&255)|((wav[wav.length-1]&255)<<8)));
        assertEquals(0,wav[100]);
    }
    @Test public void resamplerAttenuatesAboveNyquist() {
        float[] src=new float[48000];
        for(int i=0;i<src.length;i++)src[i]=(float)(0.4*Math.sin(i*2*Math.PI*12000/48000));
        assertTrue(DirectAudioProbe.inspect(SyntheticAudioFixture.wav(src,48000)).rms<300);
    }
    @Test public void boundedDurationAndSignalValidation() {
        assertEquals(17000,DirectAudioProbe.inspect(SyntheticAudioFixture.wav(new float[16000*17],16000)).durationMs);
        assertThrows(IllegalArgumentException.class,()->SyntheticAudioFixture.wav(new float[16000*17+1],16000));
        assertThrows(IllegalArgumentException.class,()->SyntheticAudioFixture.wav(new float[1599],16000));
        assertThrows(IllegalArgumentException.class,()->SyntheticAudioFixture.wav(new float[2000],0));
        float[] invalid=new float[1600]; invalid[22]=Float.NaN;
        assertThrows(IllegalArgumentException.class,()->SyntheticAudioFixture.wav(invalid,16000));
    }
    @Test public void wordErrorsAssessmentPreservesAccentsAndInaudibleAsError() {
        assertTrue(SyntheticAudioFixture.score("Mañana tres libros.","MAÑANA tres libros!").startsWith("0 errores / 3"));
        assertTrue(SyntheticAudioFixture.score("Mañana tres libros.","manana tres libros").startsWith("1 errores / 3"));
        assertTrue(SyntheticAudioFixture.score("uno dos tres","uno [inaudible]").startsWith("2 errores / 3"));
        assertTrue(SyntheticAudioFixture.score("uno","uno dos tres").startsWith("2 errores / 1"));
    }
    @Test public void syntheticJournalOnlyStoresReferenceAndLiteralResultsNoRawAudio() throws Exception {
        ExecutionJournal journal=new ExecutionJournal(folder.newFolder());
        DirectAudioProbeJournal probe=new DirectAudioProbeJournal(journal,"SYNTHETIC_TTS");
        String expected=SyntheticAudioFixture.phrases()[0], heard="Hay cinco platos.";
        probe.syntheticReference(expected);
        float[] pcm=new float[1600]; Arrays.fill(pcm,0.01f);
        DirectAudioProbe.Signal signal=DirectAudioProbe.inspect(SyntheticAudioFixture.wav(pcm,16000));
        probe.syntheticTrial("Original",signal,1.0,ModelResult.success(heard,100).withProvider("NPU Hexagon"),expected,"tokens AUDIO 3/3");
        probe.finishSynthetic(true);
        String report=ExecutionJournal.transcript(journal.recent().get(0));
        assertTrue(report.contains(expected));
        assertTrue(report.contains(heard));
        assertTrue(report.contains("tokens AUDIO 3/3"));
        assertTrue(report.contains("no guarda audio"));
        assertFalse(report.contains("MICRÓFONO LISTO"));
        assertEquals("PRUEBA_TERMINADA",journal.recent().get(0).status);
        probe.syntheticTrial("Tarde",signal,1,ModelResult.success("ignore me",5),expected,"");
        assertFalse(ExecutionJournal.transcript(journal.recent().get(0)).contains("ignore me"));
    }
    @Test public void silenceAndNoiseFixturesAreDeterministicAndNotClaimedAsSpeech(){
        byte[] silence=SyntheticAudioFixture.noSpeechWav(false), noise=SyntheticAudioFixture.noSpeechWav(true);
        assertEquals(3000,DirectAudioProbe.inspect(silence).durationMs);
        assertEquals(0,DirectAudioProbe.inspect(silence).peak);
        assertFalse(EarMode.hasAcousticSignal(silence));
        assertTrue(EarMode.hasAcousticSignal(noise)); // energy alone does not establish speech
        assertArrayEquals(noise,SyntheticAudioFixture.noSpeechWav(true));
        assertEquals(3000,DirectAudioProbe.inspect(noise).durationMs);
        assertTrue(SyntheticAudioFixture.score("","[inaudible]").contains("Sin palabras inventadas"));
        assertTrue(SyntheticAudioFixture.score("","Hola, ¿cómo estás?").startsWith("3 palabras"));
        assertTrue(SyntheticAudioFixture.score("","Hola [inaudible]").startsWith("1 palabras"));
        assertFalse(SyntheticAudioFixture.score("","Hola").contains("WER"));
    }
}
