package salve.core.reports;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
public class ExcelReportDraftTest {
    @Test public void actualPackageNoFormulasAndFrozenPreview() throws Exception {
        List<String> row=new ArrayList<>(Arrays.asList("=HYPERLINK(\"https://example.invalid\",\"click\")","+1","-1","@SUM(A1)","<tag>& ñ 🌙"));
        ExcelReportDraft draft=ExcelReportDraft.draft(Collections.singletonList(row));
        row.set(0,"CHANGED");
        Map<String,Document> files=parse(draft.renderConfirmed(true));
        assertEquals(new HashSet<>(Arrays.asList("[Content_Types].xml","_rels/.rels","xl/workbook.xml","xl/_rels/workbook.xml.rels","xl/worksheets/sheet1.xml")),files.keySet());
        Document d=files.get("xl/worksheets/sheet1.xml");
        assertEquals(0,d.getElementsByTagNameNS("*","f").getLength());
        assertEquals(5,d.getElementsByTagNameNS("*","c").getLength());
        for(int i=0;i<5;i++) assertEquals("inlineStr",d.getElementsByTagNameNS("*","c").item(i).getAttributes().getNamedItem("t").getNodeValue());
        assertEquals(draft.preview().get(0).get(0),d.getElementsByTagNameNS("*","t").item(0).getTextContent());
        assertEquals("<tag>& ñ 🌙",d.getElementsByTagNameNS("*","t").item(4).getTextContent());
    }
    @Test(expected=IllegalStateException.class) public void denyUnconfirmed() throws Exception { ExcelReportDraft.draft(Collections.singletonList(Collections.singletonList("a"))).renderConfirmed(false); }
    @Test(expected=IllegalArgumentException.class) public void rejectControl() { ExcelReportDraft.draft(Collections.singletonList(Collections.singletonList("bad\u0001"))); }
    @Test(expected=IllegalArgumentException.class) public void rejectOversized() { ExcelReportDraft.draft(Collections.singletonList(Collections.nCopies(27,"a"))); }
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
