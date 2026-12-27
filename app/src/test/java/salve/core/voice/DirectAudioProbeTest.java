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
    @Test(expected=IllegalArgumentException.class) public void rejectsWrongRate() {byte[] w=wav(16000,(short)1);w[24]=0;DirectAudioProbe.inspect(w);}
    @Test(expected=IllegalArgumentException.class) public void rejectsTruncated() {DirectAudioProbe.inspect(new byte[44]);}
    @Test(expected=IllegalArgumentException.class) public void rejectsTooLong() {DirectAudioProbe.inspect(wav(16000*18,(short)1));}
}
