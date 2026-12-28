package salve.core.voice;
import org.junit.Test;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import salve.devices.AudioClipRecorder;
import static org.junit.Assert.*;
public class StationaryTonePilotTest{
    static byte[] buzz(int samples){
        short[] pcm=new short[samples];for(int i=0;i<samples;i++){
            double t=i/16000.0;pcm[i]=(short)Math.round(3000*(Math.sin(2*Math.PI*375*t)+Math.sin(2*Math.PI*781.25*t)+Math.sin(2*Math.PI*1265.625*t))*(.2+.8*Math.abs(Math.sin(2*Math.PI*3*t))));
        }
        return AudioClipRecorder.wav(pcm,samples,16000);
    }
    static SpeechPresenceGate.Factory scores(float... sequence){AtomicInteger i=new AtomicInteger();return ()->{float p=sequence[Math.min(i.getAndIncrement(),sequence.length-1)];return new SpeechPresenceGate.Scorer(){public float score(float[] f){return p;}public void close(){}};};}
    @Test public void fftInverseReturnsOriginal(){double[] re=new double[1024],im=new double[1024];for(int i=0;i<re.length;i++)re[i]=Math.sin(i*.17)+.3*Math.cos(i*.47);
        double[] original=re.clone();StationaryTonePilot.fft(re,im,false);StationaryTonePilot.fft(re,im,true);assertArrayEquals(original,re,1e-10);
        for(double q:im)assertEquals(0,q,1e-10);
    }
    @Test public void rawNeverChangesAndFilteredIsFullClipAndWiped(){byte[] x=buzz(48000),before=x.clone();byte[] temporary;
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(x,()->false)){assertEquals(StationaryTonePilot.State.FILTERED,f.state);assertTrue(f.tones>=2);temporary=f.diagnosticWav();assertEquals(x.length,temporary.length);assertFalse(Arrays.equals(x,temporary));assertArrayEquals(before,x);assertTrue(DirectAudioProbe.inspect(temporary).rms<DirectAudioProbe.inspect(x).rms*.4);}
        for(byte b:temporary)assertEquals(0,b);assertArrayEquals(before,x);
    }
    @Test public void shortSilenceAndWhiteNoiseAreNotRewritten(){
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(buzz(8000),()->false)){assertEquals(StationaryTonePilot.State.NOT_APPLICABLE,f.state);}
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(SpeechPresenceFixtures.nonSpeech(0),()->false)){assertEquals(StationaryTonePilot.State.NOT_APPLICABLE,f.state);}
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(SpeechPresenceFixtures.nonSpeech(2),()->false)){assertEquals(StationaryTonePilot.State.NOT_APPLICABLE,f.state);}
    }
    @Test public void conjunctionNeverPromotesFilteredFalseSpeech(){StationaryTonePilot.Comparison c=StationaryTonePilot.compareSynthetic(buzz(48000),scores(.05f,.95f),()->false);
        assertTrue(c.evaluated);assertFalse(c.baseline.allowsSpeech());assertTrue(c.filtered.allowsSpeech());assertFalse(c.candidate);
    }
    @Test public void conjunctionCanVetoButDoesNotRewriteBaseline(){StationaryTonePilot.Comparison c=StationaryTonePilot.compareSynthetic(buzz(48000),scores(.95f,.05f),()->false);
        assertTrue(c.evaluated);assertTrue(c.baseline.allowsSpeech());assertFalse(c.filtered.allowsSpeech());assertFalse(c.candidate);
    }
    @Test public void passWhenBothAgreeAndShortBypasses(){StationaryTonePilot.Comparison c=StationaryTonePilot.compareSynthetic(buzz(48000),scores(.95f,.95f),()->false);assertTrue(c.evaluated&&c.candidate);
        StationaryTonePilot.Comparison small=StationaryTonePilot.compareSynthetic(buzz(8000),scores(.95f),()->false);assertTrue(small.evaluated&&small.candidate);assertNull(small.filtered);
    }
    @Test public void cancellationAndMalformedWavDoNotReturnCandidate(){
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(buzz(48000),()->true)){assertEquals(StationaryTonePilot.State.CANCELLED,f.state);}
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(new byte[5],()->false)){assertEquals(StationaryTonePilot.State.UNAVAILABLE,f.state);}
    }
    @Test public void upperBoundClipPreservedAndDoesNotExceedDeadline(){
        byte[] source=buzz(17*16000),copy=source.clone();
        try(StationaryTonePilot.Filter f=StationaryTonePilot.suppress(source,()->false)){assertTrue(f.state==StationaryTonePilot.State.FILTERED||f.state==StationaryTonePilot.State.CANCELLED);assertTrue(f.ms<=5000);if(f.state==StationaryTonePilot.State.FILTERED)assertEquals(source.length,f.diagnosticWav().length);}
        assertArrayEquals(copy,source);
    }
}