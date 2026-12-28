package salve.core.reports;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

public class IsolatedReportReceiptTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static File file(File dir){return new File(dir,"informe-1000-12345678-1234-1234-1234-123456789abc.pdf");}
    @Test public void shaAndSizeDetectTamperingAndForeignDirectory()throws Exception {
        File dir=temp.newFolder(),outside=temp.newFolder();
        File pdf=file(dir);
        // Synthetic byte fixture only: Android's real PdfRenderer check occurs before this receipt.
        Files.write(pdf.toPath(),"%PDF-1.4\nfixture".getBytes(StandardCharsets.UTF_8));
        IsolatedReportReceipt receipt=IsolatedReportReceipt.fromRendered(dir,pdf);
        assertEquals(64,receipt.sha256.length());assertEquals(pdf.length(),receipt.bytes);
        assertTrue(receipt.matches(dir));assertFalse(receipt.matches(outside));
        Files.write(pdf.toPath(),"%PDF-1.4\nchanged".getBytes(StandardCharsets.UTF_8));
        assertEquals(receipt.bytes,pdf.length());assertFalse(receipt.matches(dir));
    }
    @Test public void invalidMagicAndUnknownNameAreNotReceipts()throws Exception {
        File dir=temp.newFolder(),pdf=file(dir);
        Files.write(pdf.toPath(),"not a PDF".getBytes(StandardCharsets.UTF_8));
        try{IsolatedReportReceipt.fromRendered(dir,pdf);fail();}catch(java.io.IOException expected){}
        File unknown=new File(dir,"other.pdf");
        Files.write(unknown.toPath(),"%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        try{IsolatedReportReceipt.fromRendered(dir,unknown);fail();}catch(java.io.IOException expected){}
    }

    @Test public void isolatedAttachmentRequiresOwnerAndPersistedMatchingReceipt()throws Exception {
        File files=temp.newFolder(),dir=new File(files,IsolatedReportReceipt.DIRECTORY);
        assertTrue(dir.mkdir());File pdf=file(dir);
        Files.write(pdf.toPath(),"%PDF-1.4\nfixture".getBytes(StandardCharsets.UTF_8));
        assertNull(ReportAttachmentPolicy.resolve(files,pdf.getAbsolutePath(),true));
        IsolatedReportReceipt receipt=IsolatedReportReceipt.fromRendered(dir,pdf);
        receipt.persist();
        assertNull(ReportAttachmentPolicy.resolve(files,pdf.getAbsolutePath(),false));
        assertNull(ReportAttachmentPolicy.resolve(files,pdf.getAbsolutePath()));
        assertNull(ReportAttachmentPolicy.resolve(files,pdf.getAbsolutePath(),true));
        assertEquals(pdf.getCanonicalFile(),ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),()->42L));
        assertEquals(receipt.sha256,IsolatedReportReceipt.restore(dir,pdf).sha256);
        assertEquals(1,IsolatedReportReceipt.list(dir,()->true).size());
        assertTrue(IsolatedReportReceipt.list(dir,()->false).isEmpty());
        Files.write(pdf.toPath(),"%PDF-1.4\nchanged".getBytes(StandardCharsets.UTF_8));
        assertNull(ReportAttachmentPolicy.resolve(files,pdf.getAbsolutePath(),true));
        assertNull(ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),()->42L));
        assertTrue(IsolatedReportReceipt.list(dir,()->true).isEmpty());
    }
    @Test public void proofMustRemainTheSameAcrossReceiptHash()throws Exception {
        File files=temp.newFolder(),dir=new File(files,IsolatedReportReceipt.DIRECTORY);
        assertTrue(dir.mkdir());File pdf=file(dir);
        Files.write(pdf.toPath(),"%PDF-1.4\nfixture".getBytes(StandardCharsets.UTF_8));
        IsolatedReportReceipt.fromRendered(dir,pdf).persist();
        assertNull(ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),()->0L));
        assertNull(ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),null));
        java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
        assertNull(ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),
                ()->checks.incrementAndGet()<3?42L:0L));
        assertEquals(3,checks.get());
        checks.set(0);
        assertNull(ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),
                ()->checks.incrementAndGet()<3?42L:43L));
        assertEquals(3,checks.get());
        checks.set(0);
        assertEquals(pdf.getCanonicalFile(),ReportAttachmentPolicy.resolveIsolated(files,pdf.getAbsolutePath(),
                ()->{checks.incrementAndGet();return 42L;}));
        assertEquals(3,checks.get());
    }
}
