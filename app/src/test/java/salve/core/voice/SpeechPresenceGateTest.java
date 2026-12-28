package salve.core.voice;
import org.junit.Test;
import salve.devices.AudioClipRecorder;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class SpeechPresenceGateTest {
    private static byte[] signal(int samples,int amplitude){short[] pcm=new short[samples];Arrays.fill(pcm,(short)amplitude);return AudioClipRecorder.wav(pcm,samples,16000);}
    private static SpeechPresenceGate.Factory probabilities(float... values){return ()->new SpeechPresenceGate.Scorer(){
        int index;public float score(float[] f){assertEquals(512,f.length);return values[Math.min(index++,values.length-1)];}public void close(){}
    };}
    @Test public void exactSilenceNeverLoadsDetectorAndNoSignalDoesNotMeanVoice(){
        byte[] silence=SpeechPresenceFixtures.nonSpeech(0);
        SpeechPresenceGate.Result result=SpeechPresenceGate.evaluate(silence,()->{throw new AssertionError("must not load");},()->false);
        assertEquals(SpeechPresenceGate.Verdict.NO_SPEECH,result.verdict);assertEquals(0,result.frames);assertFalse(result.allowsSpeech());
        assertTrue(EarMode.hasAcousticSignal(SpeechPresenceFixtures.nonSpeech(1)));
    }
    @Test public void sustainedAcousticEvidenceAdmitsBriefRepliesButIsolatedPeakDoesNot(){
        byte[] wave=signal(2048,500);
        SpeechPresenceGate.Result accepted=SpeechPresenceGate.evaluate(wave,probabilities(.31f,.52f,.34f,.02f),()->false);
        assertTrue(accepted.allowsSpeech());assertEquals(96,accepted.longestRunMs);assertEquals(4,accepted.frames);
        assertFalse(SpeechPresenceGate.evaluate(wave,probabilities(.99f,.02f,.35f,.35f),()->false).allowsSpeech());
        assertEquals(SpeechPresenceGate.Verdict.UNCERTAIN,SpeechPresenceGate.evaluate(wave,probabilities(.31f,.52f,.02f,.31f),()->false).verdict);
        assertEquals(SpeechPresenceGate.Verdict.NO_SPEECH,SpeechPresenceGate.evaluate(wave,probabilities(.087f),()->false).verdict);
    }
    @Test public void neverCountsPaddingAsRealDurationAndPeakMustBelongToSameRun(){
        byte[] wave=signal(1600,20); // exactly 100 ms; final frame only 64 samples
        assertFalse(SpeechPresenceGate.evaluate(wave,probabilities(.01f,.55f,.55f,.55f),()->false).allowsSpeech());
        assertFalse(SpeechPresenceGate.evaluate(signal(3072,20),probabilities(.8f,.01f,.31f,.31f,.31f,.01f),()->false).allowsSpeech());
    }
    @Test public void gainIsBoundedForVadOnlyAndWavBytesNeverChange(){
        byte[] wav=signal(2048,10),copy=wav.clone();AtomicBoolean closed=new AtomicBoolean();
        SpeechPresenceGate.Result result=SpeechPresenceGate.evaluate(wav,()->new SpeechPresenceGate.Scorer(){
            public float score(float[] f){assertEquals(10*16f/32768f,f[0],.000001);return .8f;}
            public void close(){closed.set(true);}
        },()->false);
        assertEquals(16,result.gain,0);assertTrue(result.allowsSpeech());assertTrue(closed.get());assertArrayEquals(copy,wav);
        SpeechPresenceGate.Result clipped=SpeechPresenceGate.evaluate(signal(2048,32767),probabilities(.6f),()->false);
        assertEquals(1,clipped.gain,0);
    }
    @Test public void unavailableCorruptOrInvalidProbabilityNeverAdmits(){
        byte[] wav=signal(2048,500);
        assertEquals(SpeechPresenceGate.Verdict.UNAVAILABLE,SpeechPresenceGate.evaluate(wav,()->{throw new UnsatisfiedLinkError("native");},()->false).verdict);
        assertEquals(SpeechPresenceGate.Verdict.UNAVAILABLE,SpeechPresenceGate.evaluate(wav,probabilities(Float.NaN),()->false).verdict);
        assertEquals(SpeechPresenceGate.Verdict.UNAVAILABLE,SpeechPresenceGate.evaluate(new byte[12],probabilities(.9f),()->false).verdict);
        assertThrows(IllegalArgumentException.class,()->SileroOnnxVad.open(new byte[SileroOnnxVad.MODEL_BYTES])); // no native load before digest
    }
    @Test public void cancelledTurnReleasesDetectorAndCannotAdmitEvenWithHighScores(){
        byte[] wav=signal(4096,500);AtomicBoolean cancelled=new AtomicBoolean(),closed=new AtomicBoolean();
        SpeechPresenceGate.Result result=SpeechPresenceGate.evaluate(wav,()->new SpeechPresenceGate.Scorer(){
            public float score(float[] f){cancelled.set(true);return .95f;}public void close(){closed.set(true);}
        },cancelled::get);
        assertEquals(SpeechPresenceGate.Verdict.CANCELLED,result.verdict);assertFalse(result.allowsSpeech());assertTrue(closed.get());
        assertEquals(SpeechPresenceGate.Verdict.CANCELLED,SpeechPresenceGate.evaluate(wav,()->{throw new AssertionError();},()->true).verdict);
    }
    @Test public void modelSpeechEvidenceIsAdditionalNotAWordBlacklistOrProofOfTranscription(){
        byte[] wav=signal(2048,500);
        SpeechPresenceGate.Result noVoice=SpeechPresenceGate.evaluate(wav,probabilities(.08f),()->false),voice=SpeechPresenceGate.evaluate(wav,probabilities(.8f),()->false);
        assertFalse(EarMode.parseHeard("TEXTO: Hola, ¿cómo estás?").withSpeechPresence(noVoice).dispatchable());
        assertTrue(EarMode.parseHeard("TEXTO: Hola, ¿cómo estás?").withSpeechPresence(voice).dispatchable());
        assertFalse(EarMode.parseHeard("TEXTO: [inaudible]").withSpeechPresence(voice).dispatchable());
        assertSame(voice,EarMode.parseHeard("TEXTO: Sí").withSpeechPresence(voice).withReceipt("BF16").speechPresence);
    }
    @Test public void allFixtureVariantsAreDeterministicBoundedAndOriginalUnchanged(){
        byte[] wav=signal(3200,2500),copy=wav.clone();
        assertEquals(9,SpeechPresenceFixtures.nonSpeechCases().length);assertEquals(7,SpeechPresenceFixtures.variants().length);
        for(int i=0;i<9;i++)assertArrayEquals(SpeechPresenceFixtures.nonSpeech(i),SpeechPresenceFixtures.nonSpeech(i));
        for(int i=0;i<7;i++){
            byte[] v=SpeechPresenceFixtures.speechVariant(wav,3,i);assertEquals(wav.length,v.length);assertArrayEquals(v,SpeechPresenceFixtures.speechVariant(wav,3,i));
        }
        assertArrayEquals(copy,wav);
    }
    @Test public void bundledAssetHasExactDigestAndLicense()throws Exception{
        java.nio.file.Path base=java.nio.file.Paths.get("src/main/assets/speech-presence");
        if(!java.nio.file.Files.isDirectory(base))base=java.nio.file.Paths.get("app/src/main/assets/speech-presence");
        byte[] model=java.nio.file.Files.readAllBytes(base.resolve("silero_vad_v6_2_3.onnx"));
        assertEquals(SileroOnnxVad.MODEL_BYTES,model.length);
        byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(model);
        StringBuilder hex=new StringBuilder();
        for(byte b:digest){hex.append(Character.forDigit((b>>>4)&15,16));hex.append(Character.forDigit(b&15,16));}
        assertEquals(SileroOnnxVad.MODEL_SHA,hex.toString());
        assertTrue(new String(java.nio.file.Files.readAllBytes(base.resolve("LICENSE.txt")),java.nio.charset.StandardCharsets.UTF_8).contains("MIT License"));
    }
}