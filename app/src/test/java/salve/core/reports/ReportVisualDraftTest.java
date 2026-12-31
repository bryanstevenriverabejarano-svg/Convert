package salve.core.reports;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;

public class ReportVisualDraftTest {
    private static byte[] fixture() throws Exception {
        BufferedImage image=new BufferedImage(4,3,BufferedImage.TYPE_INT_RGB);
        image.setRGB(1,1,0x33aadd);
        ByteArrayOutputStream out=new ByteArrayOutputStream(); assertTrue(ImageIO.write(image,"PNG",out));return out.toByteArray();
    }
    private static ReportVisualDraft.Visual selected(byte[] png) {
        return ReportVisualDraft.selectedLocalPng(ReportVisualDraft.Kind.DRAWING,png,4,3,"Figura original sintética","Archivo local seleccionado","Prueba","Propio");
    }
    @Test public void exactImmutablePngAndProvenance() throws Exception {
        byte[] png=fixture(), original=png.clone();
        ReportVisualDraft.Visual visual=selected(png);
        png[0]=0;visual.copyPng()[0]=0;
        ReportVisualDraft draft=ReportVisualDraft.prepare(Collections.singletonList(visual));
        assertArrayEquals(original,draft.preview().get(0).copyPng());
        assertEquals(64,visual.sha256.length());
        assertEquals("Propio",visual.license);
        assertEquals(4,visual.width);assertEquals(3,visual.height);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectWrongDimensions() throws Exception {
        ReportVisualDraft.selectedLocalPng(ReportVisualDraft.Kind.PHOTO,fixture(),3,4,"a","b","c","d");
    }
    @Test(expected=IllegalArgumentException.class) public void rejectMissingProvenance() throws Exception {
        ReportVisualDraft.selectedLocalPng(ReportVisualDraft.Kind.CHART,fixture(),4,3,"a","b","c","");
    }
    @Test(expected=IllegalArgumentException.class) public void rejectOversizedCount() throws Exception {
        ReportVisualDraft.prepare(Collections.nCopies(7,selected(fixture())));
    }
}
