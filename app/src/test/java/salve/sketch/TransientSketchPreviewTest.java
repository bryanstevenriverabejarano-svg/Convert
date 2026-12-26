package salve.sketch;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;
public class TransientSketchPreviewTest {
    private SketchScene example() {
        return SketchScene.observedPreview(ShapeProgram.parse("circle 50 50 30\nellipse 40 30 4 3\nline 40 40 45 45"));
    }
    @Test public void visibleChatTagNeverEntersVoiceOrMemoryNote() {
        try {
            SketchScene scene = example();
            String tag = SketchProtocol.tag(scene);
            SketchProtocol.Extraction e = SketchProtocol.extract(tag + "\nBoceto temporal.", null);
            assertEquals("Boceto temporal.", e.clean);
            assertTrue(e.display.contains(tag)); assertEquals(1,e.scenes.size()); assertEquals("",e.historyNote());
            assertEquals("sketch",SketchProtocol.segments(e.display).get(0)[0]);
            TransientSketchPreview.expire(scene.key);
            assertNull(SketchScene.fromKey(null,scene.key));
            assertFalse(SketchProtocol.extract(tag,null).hasSketches());
        } finally { TransientSketchPreview.clearAll(); }
    }
    @Test public void capacityAndExpiryNeverReusePreviewIdentity() {
        AtomicLong time = new AtomicLong(100);
        TransientSketchPreview cache = new TransientSketchPreview(time::get);
        try {
            SketchScene a=example(), b=example(), c=example(), d=example();
            assertNotEquals(a.key,b.key); assertTrue(TransientSketchPreview.isKey(a.key));
            cache.put(a);cache.put(b);cache.put(c);cache.put(d);
            assertNull(cache.get(a.key));assertSame(d,cache.get(d.key));
            time.addAndGet(TransientSketchPreview.TTL_MS);
            assertNull(cache.get(d.key));
            cache.put(a);cache.clear();assertNull(cache.get(a.key));
        } finally { TransientSketchPreview.clearAll(); }
    }
    @Test public void previewFormatConstrainedAndStrictReviewParser() {
        String grammar=ObservedSketchReview.gbnf();
        assertTrue(grammar.startsWith("root ::="));assertTrue(grammar.contains("PARTIAL"));
        assertNotNull(ObservedSketchReview.parse("VEREDICTO: NO\nDIFERENCIA: Faltan detalles en el centro."));
        assertNull(ObservedSketchReview.parse("VEREDICTO: PERFECTO\nDIFERENCIA: ninguna"));
    }
}
