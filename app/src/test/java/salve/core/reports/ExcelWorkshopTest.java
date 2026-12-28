package salve.core.reports;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilderFactory;

public class ExcelWorkshopTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void actualChatRouteOnlyExplicitVerifiedWrittenRequests(){
        String q="Salve, crea una hoja de cálculo Excel: inventario de libros";
        assertEquals("inventario de libros",ExcelWorkshop.brief(q));
        assertEquals(WordWorkshop.Route.DRAFT,ExcelWorkshop.route(q,false,true,false));
        assertEquals(WordWorkshop.Route.DENIED,ExcelWorkshop.route(q,false,false,false));
        assertEquals(WordWorkshop.Route.DENIED,ExcelWorkshop.route(q,true,true,false));
        assertEquals(WordWorkshop.Route.VOICE,ExcelWorkshop.route(q,false,true,true));
        assertEquals(WordWorkshop.Route.LIST,ExcelWorkshop.route("Muéstrame mis archivos Excel",false,true,false));
        assertEquals(WordWorkshop.Route.NONE,ExcelWorkshop.route("Qué es Excel?",false,true,false));
        assertEquals(WordWorkshop.Route.NONE,ExcelWorkshop.route("Crea un informe Word: inventario",false,true,false));
        assertEquals(WordWorkshop.Route.NONE,WordWorkshop.route(q,false,true,false));
    }
    @Test public void exactCsvSupportsQuotedSemicolonsQuotesEmptyAndNewlines(){
        String literal="Item;Cantidad;Nota\r\n\"A; B\";3;\"Dijo \"\"sí\"\"\"\r\nC;;\"Línea uno\nLínea dos\"";
        ExcelWorkshop.Draft d=ExcelWorkshop.exact(ExcelWorkshop.literal("con esta tabla: "+literal));
        assertEquals(Arrays.asList("A; B","3","Dijo \"sí\""),d.rows.get(1));
        assertEquals(Arrays.asList("C","","Línea uno\nLínea dos"),d.rows.get(2));
        assertTrue(d.preview.contains("B3: [vacía]"));
        assertTrue(d.preview.contains("Línea uno\\nLínea dos"));
        assertEquals(0,temp.getRoot().list().length);
    }
    @Test public void realWorkbookHasSixTextCellsAndNoActiveFormula()throws Exception{
        ExcelWorkshop.Draft d=ExcelWorkshop.exact("Nombre;Cantidad\nLibros;3\n\"=HYPERLINK(\"\"http://example.invalid\"\",\"\"x\"\")\";1");
        ExcelWorkshop.Receipt r=ExcelWorkshop.write(temp.getRoot(),d,()->true);
        assertEquals(d.rows,ExcelWorkshop.read(temp.getRoot(),r));
        try(ZipFile zip=new ZipFile(ExcelWorkshop.verifiedFile(temp.getRoot(),r))){
            assertEquals(5,zip.size());
            DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
            org.w3c.dom.Document document=factory.newDocumentBuilder().parse(zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")));
            String ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
            assertEquals(6,document.getElementsByTagNameNS(ns,"c").getLength());
            assertEquals(0,document.getElementsByTagNameNS(ns,"f").getLength());
            for(int i=0;i<6;i++)assertEquals("inlineStr",document.getElementsByTagNameNS(ns,"c").item(i).getAttributes().getNamedItem("t").getNodeValue());
            assertEquals("=HYPERLINK(\"http://example.invalid\",\"x\")",document.getElementsByTagNameNS(ns,"t").item(4).getTextContent());
        }
        assertEquals(r.sha256,ExcelWorkshop.list(temp.getRoot()).get(0).sha256);
    }
    @Test public void modelDraftIsLabelledAndDoesNotInventValuesByTemplate(){
        ExcelWorkshop.Draft d=ExcelWorkshop.model("TABLA:\nMaterial;Cantidad;Color\nLibros;3;Desconocido");
        assertTrue(d.preview.contains("no verificado externamente"));
        assertEquals("Desconocido",d.rows.get(1).get(2));
        assertEquals(0,temp.getRoot().list().length);
        try{ExcelWorkshop.model("Esto es un informe");fail();}catch(IllegalArgumentException expected){}
        try{ExcelWorkshop.model("TABLA:\nA;B\nC");fail();}catch(IllegalArgumentException expected){}
    }
    @Test public void malformedCsvRejected(){
        for(String invalid:Arrays.asList("A;B\nC","A;\"B","A;B\"x\"","A;\"B\"x",";;", "A;\u0001")){
            try{ExcelWorkshop.exact(invalid);fail(invalid);}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void authorizationDeniedAndRevokedExportsNeverRemain()throws Exception{
        ExcelWorkshop.Draft d=ExcelWorkshop.exact("Item;Cantidad\nLibros;3");
        try{ExcelWorkshop.write(temp.getRoot(),d,()->false);fail();}catch(IOException expected){}
        assertEquals(0,temp.getRoot().list().length);
        AtomicInteger n=new AtomicInteger();
        try{ExcelWorkshop.write(temp.getRoot(),d,()->n.incrementAndGet()<3);fail();}catch(IOException expected){}
        File directory=new File(temp.getRoot(),"excel-workshop");
        assertTrue(directory.isDirectory());
        assertEquals(0,directory.list().length);
        assertTrue(ExcelWorkshop.list(temp.getRoot()).isEmpty());
    }
    @Test public void sameDraftCannotOverwriteAndTamperNotPublished()throws Exception{
        ExcelWorkshop.Draft d=ExcelWorkshop.exact("Item;Cantidad\nLibros;3");
        ExcelWorkshop.Receipt r=ExcelWorkshop.write(temp.getRoot(),d,()->true);
        try{ExcelWorkshop.write(temp.getRoot(),d,()->true);fail();}catch(IOException expected){}
        assertEquals(d.rows,ExcelWorkshop.read(temp.getRoot(),r));
        Path file=ExcelWorkshop.verifiedFile(temp.getRoot(),r).toPath();
        byte[] bytes=Files.readAllBytes(file);bytes[bytes.length/2]^=1;Files.write(file,bytes);
        try{ExcelWorkshop.read(temp.getRoot(),r);fail();}catch(IOException expected){}
        assertTrue(ExcelWorkshop.list(temp.getRoot()).isEmpty());
    }
    @Test public void wordAndExcelReceiptsStayDistinct()throws Exception{
        WordWorkshop.Receipt w=WordWorkshop.write(temp.getRoot(),WordWorkshop.exact("Word"),()->true);
        ExcelWorkshop.Receipt x=ExcelWorkshop.write(temp.getRoot(),ExcelWorkshop.exact("Item;Cantidad\nLibros;3"),()->true);
        assertEquals(1,WordWorkshop.list(temp.getRoot()).size());
        assertEquals(1,ExcelWorkshop.list(temp.getRoot()).size());
        try{ExcelWorkshop.restore(temp.getRoot(),w.filename,w.sha256,w.bytes);fail();}catch(IOException expected){}
        try{WordWorkshop.restore(temp.getRoot(),x.filename,x.sha256,x.bytes);fail();}catch(IOException expected){}
        try{ExcelWorkshop.restore(temp.getRoot(),"../x.xlsx",x.sha256,x.bytes);fail();}catch(IOException expected){}
    }
}
