package salve.core.reports;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ResearchReportSnapshotTest {
 static final String REQUEST="Crea un informe en PDF sobre tu investigacion de por que los pulpos cambian de color. Incluye la fotografia real que encontraste, su procedencia y las fuentes consultadas. Muestra el archivo terminado.";
 static final String QUESTION="por que los pulpos cambian de color",ANSWER="El recibo dice que los cromatoforos cambian de tamaño. No se verificaron otras causas.";
 static final String PAGE="https://example.org/pulpo",IMAGE="https://example.org/pulpo.webp";
 @Test public void actualReportRequestAndTopic(){assertTrue(ResearchReportSnapshot.requested(REQUEST));assertTrue(ResearchReportSnapshot.wantsImage(REQUEST));assertTrue(ResearchReportSnapshot.sameTopic(REQUEST,QUESTION));assertTrue(ResearchReportSnapshot.sameTopic("Genera un informe PDF de texto sobre tu investigacion anterior del pulpo. Incluye los resultados y las fuentes consultadas. No busques informacion nueva.",QUESTION));}
 @Test public void exactReceiptSourceAndImage(){String b=ResearchReportSnapshot.body(REQUEST,QUESTION,"PARTIAL",ANSWER,List.of(PAGE),PAGE,IMAGE);assertTrue(b.contains(ANSWER));assertTrue(b.contains("investigación parcial"));assertTrue(b.contains(PAGE));assertTrue(b.contains(IMAGE));assertTrue(b.contains("no una nueva búsqueda"));}
 @Test public void rejectsWrongTopicOrPhoto(){for(String[] p:new String[][]{{"investigacion de volcanes",PAGE,IMAGE},{QUESTION,"https://other.example/other",IMAGE},{QUESTION,PAGE,"file:///private.jpg"}}){try{ResearchReportSnapshot.body(REQUEST,p[0],"ANSWERED",ANSWER,List.of(PAGE),p[1],p[2]);fail("unexpected accepted");}catch(IllegalArgumentException expected){}}}
 @Test public void reportWithoutImageKeepsExactSources(){String req="Genera un informe PDF de tu investigacion anterior del pulpo sin fotos.";String b=ResearchReportSnapshot.body(req,QUESTION,"ANSWERED",ANSWER,List.of(PAGE),null,null);assertTrue(b.contains(ANSWER));assertFalse(b.contains("FOTOGRAFÍA RECUPERADA"));}
 @Test public void normalPdfOrNegationDoesNotRoute(){assertFalse(ResearchReportSnapshot.requested("Crea un informe PDF de gatos"));assertFalse(ResearchReportSnapshot.requested("No crees un informe de tu investigacion anterior"));assertFalse(ResearchReportSnapshot.requested("Que pensaste de tu investigacion anterior?"));}
 @Test public void emptySourcesAndCancelledRefused(){for(String status:new String[]{"PARTIAL","CANCELLED"}){try{ResearchReportSnapshot.body("Crea un informe PDF de tu investigacion anterior",QUESTION,status,ANSWER,List.of(),null,null);fail("invalid receipt");}catch(IllegalArgumentException expected){}}}
}
