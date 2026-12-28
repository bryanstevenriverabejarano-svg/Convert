package salve.core.reports;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
public class WordReportDraftTest {
    @Test public void actualPackageLiteralTextAndHeading() throws Exception {
        String source="# Informe\nEjemplo <script> & ñ 🌙\nSegundo párrafo\tDato";
        WordReportDraft draft=WordReportDraft.draft(source);
        assertEquals(source,draft.preview());
        Map<String,Document> files=parse(draft.renderConfirmed(true));
        assertEquals(new HashSet<>(Arrays.asList("[Content_Types].xml","_rels/.rels","word/document.xml")),files.keySet());
        Document d=files.get("word/document.xml");
        assertEquals("document",d.getDocumentElement().getLocalName());
        assertTrue(d.getDocumentElement().getTextContent().contains("Ejemplo <script> & ñ 🌙"));
        assertEquals(1,d.getElementsByTagNameNS("*","b").getLength());
        assertEquals(0,d.getElementsByTagNameNS("*","instrText").getLength());
        assertEquals("word/document.xml",files.get("_rels/.rels").getElementsByTagNameNS("*","Relationship").item(0).getAttributes().getNamedItem("Target").getNodeValue());
    }
    @Test(expected=IllegalStateException.class) public void denyUnconfirmed() throws Exception { WordReportDraft.draft("hola").renderConfirmed(false); }
    @Test(expected=IllegalArgumentException.class) public void rejectXmlControl() { WordReportDraft.draft("bad\u0001"); }
    @Test(expected=IllegalArgumentException.class) public void rejectOversized() { char[] s=new char[24001];Arrays.fill(s,'a');WordReportDraft.draft(new String(s)); }
    private static Map<String,Document> parse(byte[] zip) throws Exception {
        Map<String,Document> docs=new HashMap<>();
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance(); f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip))) {
            for(ZipEntry e;(e=in.getNextEntry())!=null;) {
                ByteArrayOutputStream part=new ByteArrayOutputStream(); byte[] b=new byte[512];
                for(int n;(n=in.read(b))!=-1;) part.write(b,0,n);
                assertNull(docs.put(e.getName(),f.newDocumentBuilder().parse(new ByteArrayInputStream(part.toByteArray()))));
            }
        }
        return docs;
    }
}
