package salve.core.reports;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;

public class WordWorkshopTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void actualChatRequestsAreDistinctFromEducation() {
        assertEquals("Datos: 5 libros",WordWorkshop.brief("Salve, crea un informe en Word: Datos: 5 libros"));
        assertEquals("conceptos",WordWorkshop.brief("hazme un documento docx conceptos"));
        assertTrue(WordWorkshop.brief("¿Cómo puedo escribir un informe Word?").isEmpty());
        assertTrue(WordWorkshop.brief("No crees un informe Word: datos").isEmpty());
        assertTrue(WordWorkshop.brief("crea un informe PDF: datos").isEmpty());
        assertTrue(WordWorkshop.brief("crea un informe Excel: datos").isEmpty());
        assertTrue(WordWorkshop.brief("crea un informe Word: no guardes un informe").isEmpty());
        assertTrue(WordWorkshop.listRequested("Muéstrame mis archivos Word"));
        assertFalse(WordWorkshop.listRequested("¿Cuáles son los archivos Word?"));
    }
    @Test public void routeRejectsVoiceGuestAndFictionBeforeDrafting() {
        String q="Crea un informe Word: Datos: 5 libros";
        assertEquals(WordWorkshop.Route.DRAFT,WordWorkshop.route(q,false,true,false));
        assertEquals(WordWorkshop.Route.DENIED,WordWorkshop.route(q,false,false,false));
        assertEquals(WordWorkshop.Route.DENIED,WordWorkshop.route(q,true,true,false));
        assertEquals(WordWorkshop.Route.VOICE,WordWorkshop.route(q,false,true,true));
        assertEquals(WordWorkshop.Route.LIST,WordWorkshop.route("mis archivos Word",false,true,false));
        assertEquals(WordWorkshop.Route.NONE,WordWorkshop.route("¿Qué es Word?",false,false,false));
    }
    @Test public void exactDraftDoesNotCreateFileAndContainsRealUserText() throws Exception {
        String source="Prueba de Salve\n# Resultados\nA & B < C > D\nCinco\t6\n";
        WordWorkshop.Draft d=WordWorkshop.exact(WordWorkshop.literal("Con este texto: "+source));
        assertEquals(source,d.preview);
        assertEquals(0,temp.getRoot().list().length);
        WordWorkshop.Receipt r=WordWorkshop.write(temp.getRoot(),d,()->true);
        assertEquals(source,WordWorkshop.read(temp.getRoot(),r));
        try(ZipFile zip=new ZipFile(WordWorkshop.verifiedFile(temp.getRoot(),r))) {
            assertEquals(3,zip.size());
            DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
            org.w3c.dom.Document document=factory.newDocumentBuilder().parse(zip.getInputStream(zip.getEntry("word/document.xml")));
            String w="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
            assertEquals("Prueba de Salve",document.getElementsByTagNameNS(w,"t").item(0).getTextContent());
            assertEquals("A & B < C > D",document.getElementsByTagNameNS(w,"t").item(2).getTextContent());
            assertEquals(1,document.getElementsByTagNameNS(w,"tab").getLength());
            org.w3c.dom.Document types=factory.newDocumentBuilder().parse(zip.getInputStream(zip.getEntry("[Content_Types].xml")));
            assertEquals(WordWorkshop.MIME+".main+xml",types.getElementsByTagNameNS("http://schemas.openxmlformats.org/package/2006/content-types","Override").item(0).getAttributes().getNamedItem("ContentType").getNodeValue());
        }
    }
    @Test public void modelDraftCarriesUnknownsAndNoClaimOfVerification() throws Exception {
        WordWorkshop.Draft d=WordWorkshop.model("TITULO: Figuras\nCONTENIDO:\nDos círculos. Material desconocido.\n## Observaciones\nSin medición.");
        assertTrue(d.preview.contains("No constituye verificación externa"));
        assertTrue(d.preview.contains("Material desconocido"));
        WordWorkshop.Receipt r=WordWorkshop.write(temp.getRoot(),d,()->true);
        assertTrue(WordWorkshop.read(temp.getRoot(),r).contains("# Observaciones"));
        assertEquals(r.sha256,WordWorkshop.list(temp.getRoot()).get(0).sha256);
        assertEquals(r.sha256,WordWorkshop.restore(temp.getRoot(),r.filename,r.sha256,r.bytes).sha256);
    }
    @Test public void authorizationDeniedLeavesNoFile() throws Exception {
        WordWorkshop.Draft d=WordWorkshop.exact("Literal");
        try {WordWorkshop.write(temp.getRoot(),d,()->false); fail();}catch(IOException expected){}
        assertEquals(0,temp.getRoot().list().length);
    }
    @Test public void revokedDuringWriteDeletesOnlyCreatedFile() throws Exception {
        WordWorkshop.Draft first=WordWorkshop.exact("Existing");
        WordWorkshop.Receipt r=WordWorkshop.write(temp.getRoot(),first,()->true);
        AtomicInteger n=new AtomicInteger();
        try {WordWorkshop.write(temp.getRoot(),WordWorkshop.exact("New"),()->n.incrementAndGet()<3);fail();}catch(IOException expected){}
        assertEquals(1,WordWorkshop.list(temp.getRoot()).size());
        assertEquals("Existing",WordWorkshop.read(temp.getRoot(),r));
    }
    @Test public void receiptRejectsTamperedFileAndTraversal() throws Exception {
        WordWorkshop.Receipt r=WordWorkshop.write(temp.getRoot(),WordWorkshop.exact("Existing"),()->true);
        Path path=WordWorkshop.verifiedFile(temp.getRoot(),r).toPath();
        byte[] bytes=Files.readAllBytes(path);bytes[bytes.length/2]^=1; Files.write(path,bytes);
        try {WordWorkshop.read(temp.getRoot(),r);fail();}catch(IOException expected){}
        assertTrue(WordWorkshop.list(temp.getRoot()).isEmpty());
        try {WordWorkshop.restore(temp.getRoot(),"../x.docx",r.sha256,r.bytes);fail();}catch(IOException expected){}
    }
    @Test public void rejectsDuplicateConfirmationWithoutOverwrite() throws Exception {
        WordWorkshop.Draft d=WordWorkshop.exact("Same file");
        WordWorkshop.Receipt r=WordWorkshop.write(temp.getRoot(),d,()->true);
        try {WordWorkshop.write(temp.getRoot(),d,()->true);fail();}catch(IOException expected){}
        assertEquals("Same file",WordWorkshop.read(temp.getRoot(),r));
    }
    @Test public void rejectsMalformedModelAndXmlControl() {
        try {WordWorkshop.model("Just a conversational answer");fail();}catch(IllegalArgumentException expected){}
        try {WordWorkshop.exact("test\u0001");fail();}catch(IllegalArgumentException expected){}
    }
}
