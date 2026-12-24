package salve.presentation.ui;
import java.io.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
public class SelectedPdfFilePolicyTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private File pdf(File dir,String name,String value)throws Exception{
        File f=new File(dir,name); Files.write(f.toPath(),("%PDF-"+value).getBytes(StandardCharsets.UTF_8));return f;
    }
    @Test public void onlySelectedCopyNoSiblingOrOriginalDeletion()throws Exception{
        File docs=tmp.newFolder(),reports=tmp.newFolder(),cache=tmp.newFolder();
        File first=pdf(docs,"first.pdf","chosen"),sibling=pdf(docs,"sibling.pdf","private");
        File out=SelectedPdfFilePolicy.stage(first,docs,reports,cache,()->true);
        assertArrayEquals(Files.readAllBytes(first.toPath()),Files.readAllBytes(out.toPath()));
        assertEquals(1,out.getParentFile().list().length);
        assertTrue(first.exists());assertTrue(sibling.exists());
        assertNotEquals(first.getCanonicalPath(),out.getCanonicalPath());
    }
    @Test public void outOfScopeOrInvalidHeaderDenied()throws Exception{
        File docs=tmp.newFolder(),reports=tmp.newFolder(),cache=tmp.newFolder(),other=tmp.newFolder();
        File outside=pdf(other,"secret.pdf","private");
        try {SelectedPdfFilePolicy.stage(outside,docs,reports,cache,()->true);fail();}catch(IOException accepted){}
        File fake=new File(docs,"fake.pdf"); Files.write(fake.toPath(),"not a pdf".getBytes(StandardCharsets.UTF_8));
        try {SelectedPdfFilePolicy.stage(fake,docs,reports,cache,()->true);fail();}catch(IOException accepted){}
        assertEquals(0,new File(cache,"pdf-share").list().length);
    }
    @Test public void revocationDiscardsOnlyStagedCopy()throws Exception{
        File docs=tmp.newFolder(),reports=tmp.newFolder(),cache=tmp.newFolder();
        File f=pdf(reports,"report.pdf","synthetic");
        AtomicInteger checks=new AtomicInteger();
        try {SelectedPdfFilePolicy.stage(f,docs,reports,cache,()->checks.incrementAndGet()<2);fail();}catch(IOException accepted){}
        assertTrue(f.exists());
        assertEquals(0,new File(cache,"pdf-share").list().length);
    }
}
