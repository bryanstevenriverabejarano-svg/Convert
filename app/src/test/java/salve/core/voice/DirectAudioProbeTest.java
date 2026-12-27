package salve.core.voice;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;
import static org.junit.Assert.*;
public class DirectAudioProbeTest {
    private static byte[] wav(int n, short sample) {
        ByteBuffer b=ByteBuffer.allocate(44+2*n).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(36+2*n).put(new byte[]{'W','A','V','E','f','m','t',' '});
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(16000).putInt(32000).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(2*n);for(int i=0;i<n;i++) b.putShort(sample);return b.array();
    }
    @Test public void metadataOnlyReportsDurationAndSignal() {
        DirectAudioProbe.Signal s=DirectAudioProbe.inspect(wav(16000,(short)-1000));
        assertEquals(1000,s.durationMs);assertEquals(1000,s.peak);assertEquals(1000,s.rms,.001);
    }
    @Test public void zeroIsNotEvidenceOfSpeech() {
        DirectAudioProbe.Signal s=DirectAudioProbe.inspect(wav(3200,(short)0));assertEquals(0,s.peak);assertEquals(0,s.rms,0);
    }
    private static void sample(byte[] w, int i, int v) {w[44+2*i]=(byte)v;w[45+2*i]=(byte)(v>>>8);}
    private static int sampleAt(byte[] w,int i){return (short)((w[44+2*i]&255)|((w[45+2*i]&255)<<8));}
    @Test public void trimsOnlyQuietEdgesAndRetainsInternalPause() {
        byte[] input = wav(16000*8,(short)0);
        for(int i=16000*2;i<16000*3;i++) sample(input,i,300);
        for(int i=16000*5;i<16000*6;i++) sample(input,i,-300);
        byte[] before=input.clone();
        DirectAudioProbe.Prepared p=DirectAudioProbe.prepare(input);
        assertArrayEquals(before,input);
        assertEquals(8000,p.raw.durationMs); assertEquals(5000,p.processed.durationMs);
        assertEquals(4.0,p.gain,0.001); assertEquals(1200,p.processed.peak);
        assertEquals(0,sampleAt(p.wav,16000*2)); // internal pause remains
        assertEquals(1200,sampleAt(p.wav,8000)); assertEquals(-1200,sampleAt(p.wav,56000));
    }
    @Test public void silenceIsNotFabricatedAndLoudClipDoesNotClip() {
        DirectAudioProbe.Prepared quiet=DirectAudioProbe.prepare(wav(16000,(short)0));
        assertEquals(0,quiet.processed.peak); assertEquals(1.0,quiet.gain,0);
        DirectAudioProbe.Prepared loud=DirectAudioProbe.prepare(wav(16000,(short)30000));
        assertEquals(30000,loud.processed.peak); assertEquals(1.0,loud.gain,0);
        assertEquals(1000,loud.processed.durationMs);
    }
    @Test public void weakClipBoostIsBoundedWithoutClipping() {
        byte[] input=wav(16000,(short)700);
        sample(input,5000,16000);
        DirectAudioProbe.Prepared p=DirectAudioProbe.prepare(input);
        assertTrue(p.gain>=1.0 && p.gain<=1.5);
        assertTrue(p.processed.peak<=24000);
        assertEquals(1000,p.processed.durationMs);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsWrongRate() {byte[] w=wav(16000,(short)1);w[24]=0;DirectAudioProbe.inspect(w);}
    @Test(expected=IllegalArgumentException.class) public void rejectsTruncated() {DirectAudioProbe.inspect(new byte[44]);}
    @Test(expected=IllegalArgumentException.class) public void rejectsTooLong() {DirectAudioProbe.inspect(wav(16000*18,(short)1));}
}
