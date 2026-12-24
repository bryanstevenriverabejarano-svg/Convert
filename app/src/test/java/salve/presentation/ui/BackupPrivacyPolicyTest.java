package salve.presentation.ui;
import java.io.File;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.*;
import static org.junit.Assert.*;
public class BackupPrivacyPolicyTest {
    private static final String ANDROID="http://schemas.android.com/apk/res/android";
    private static final Set<String> DOMAINS=new HashSet<>(Arrays.asList("root","file","database","sharedpref","external",
            "device_root","device_file","device_database","device_sharedpref"));
    private static Document xml(String path)throws Exception{
        File f=new File("src/main",path);
        if(!f.isFile())f=new File("app/src/main",path);
        DocumentBuilderFactory b=DocumentBuilderFactory.newInstance();b.setNamespaceAware(true);
        b.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        return b.newDocumentBuilder().parse(f);
    }
    private static void noBackup(Element rule) {
        assertEquals(0,rule.getElementsByTagName("include").getLength());
        NodeList entries=rule.getElementsByTagName("exclude");
        Set<String> actual=new HashSet<>();
        for(int i=0;i<entries.getLength();i++){
            Element e=(Element)entries.item(i);assertEquals(".",e.getAttribute("path"));actual.add(e.getAttribute("domain"));
        }
        assertEquals(DOMAINS,actual);
    }
    @Test public void allPrivateDataExcludedFromLegacyCloudAndDeviceTransfer()throws Exception{
        Element app=(Element)xml("AndroidManifest.xml").getElementsByTagName("application").item(0);
        assertEquals("false",app.getAttributeNS(ANDROID,"allowBackup"));
        assertEquals("@xml/backup_rules",app.getAttributeNS(ANDROID,"fullBackupContent"));
        assertEquals("@xml/data_extraction_rules",app.getAttributeNS(ANDROID,"dataExtractionRules"));
        noBackup(xml("res/xml/backup_rules.xml").getDocumentElement());
        Document modern=xml("res/xml/data_extraction_rules.xml");
        noBackup((Element)modern.getElementsByTagName("cloud-backup").item(0));
        noBackup((Element)modern.getElementsByTagName("device-transfer").item(0));
    }
    @Test public void providerNotExportedAndOnlyStagedCacheRoots()throws Exception{
        NodeList providers=xml("AndroidManifest.xml").getElementsByTagName("provider");
        boolean found=false;
        for(int i=0;i<providers.getLength();i++){
            Element p=(Element)providers.item(i);
            if("androidx.core.content.FileProvider".equals(p.getAttributeNS(ANDROID,"name"))){
                found=true; assertEquals("false",p.getAttributeNS(ANDROID,"exported"));
                assertEquals("true",p.getAttributeNS(ANDROID,"grantUriPermissions"));
            }
        }
        assertTrue(found);
        NodeList paths=xml("res/xml/file_paths.xml").getDocumentElement().getChildNodes();
        Set<String> actual=new HashSet<>();
        for(int i=0;i<paths.getLength();i++)if(paths.item(i) instanceof Element){
            Element p=(Element)paths.item(i);assertEquals("cache-path",p.getTagName());actual.add(p.getAttribute("path"));
        }
        assertEquals(new HashSet<>(Arrays.asList("pdf-share/","nodo/")),actual);
    }
}
