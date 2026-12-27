package salve.core.reports;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class ReportAttachmentPolicyTest {
    @Test public void acceptsExistingGeneratedPdfInAllowedPrivateDirectoryOnly() throws Exception {
        File root=Files.createTempDirectory("report-card-test").toFile();
        File reports=new File(root,"salve-improvement-reports"); assertTrue(reports.mkdirs());
        File valid=new File(reports,"informe-1234567890123-12345678-1234-1234-1234-123456789012.pdf");
        Files.write(valid.toPath(),"%PDF-1.4 fixture".getBytes(StandardCharsets.US_ASCII));
        assertEquals(valid.getCanonicalFile(),ReportAttachmentPolicy.resolve(root,valid.getAbsolutePath()));
        assertFalse(ReportAttachmentPolicy.voiceLab(valid));
        File fake=new File(reports,"informe-9.pdf");Files.write(fake.toPath(),"not pdf".getBytes(StandardCharsets.US_ASCII));
        assertNull(ReportAttachmentPolicy.resolve(root,fake.getAbsolutePath()));
        File elsewhere=new File(root,"informe-9.pdf");Files.write(elsewhere.toPath(),"%PDF-".getBytes(StandardCharsets.US_ASCII));
        assertNull(ReportAttachmentPolicy.resolve(root,elsewhere.getAbsolutePath()));
        assertNull(ReportAttachmentPolicy.resolve(root,new File(reports,"informe-10.pdf").getAbsolutePath()));
    }
}
