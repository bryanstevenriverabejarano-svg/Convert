package salve.core.research;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;
public class RecentPublicVisualReferenceTest {
    private PublicWebImage.Raster raster(byte marker) {
        byte[] jpeg = new byte[12]; jpeg[0]=(byte)255; jpeg[1]=(byte)216; jpeg[2]=(byte)255; jpeg[11]=marker;
        return new PublicWebImage.Raster("https://example.org/article", "https://example.org/image.jpg", "image/jpeg", jpeg);
    }
    @Test public void copyAndExpireWithoutRetainingEarlierImage() {
        AtomicLong time = new AtomicLong(100);
        RecentPublicVisualReference slot = new RecentPublicVisualReference(time::get);
        PublicWebImage.Raster original = raster((byte)8);
        slot.remember(original,"original");
        original.bytes[11]=42;
        byte[] read=slot.latest().pixelsEncoded(); assertEquals(8,read[11]); read[11]=5;
        assertEquals(8,slot.latest().pixelsEncoded()[11]);
        slot.remember(raster((byte)9),"replacement");
        assertEquals(9,slot.latest().pixelsEncoded()[11]);
        time.addAndGet(RecentPublicVisualReference.TTL_MS+1);
        assertNull(slot.latest());
    }
    @Test public void clearAndClockRollbackFailClosed() {
        AtomicLong time = new AtomicLong(100);
        RecentPublicVisualReference slot = new RecentPublicVisualReference(time::get);
        slot.remember(raster((byte)3),"source"); slot.clear(); assertNull(slot.latest());
        slot.remember(raster((byte)4),"source"); time.set(99); assertNull(slot.latest());
    }

    @Test public void delayedExpiryCannotClearAReplacement() {
        AtomicLong time = new AtomicLong(100);
        RecentPublicVisualReference slot = new RecentPublicVisualReference(time::get);
        long old = slot.remember(raster((byte)2),"first");
        long next = slot.remember(raster((byte)3),"second");
        slot.expire(old); assertEquals(3,slot.latest().pixelsEncoded()[11]);
        slot.expire(next); assertNull(slot.latest());
    }
}
