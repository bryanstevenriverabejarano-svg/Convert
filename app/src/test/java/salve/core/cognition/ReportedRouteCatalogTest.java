package salve.core.cognition;
import org.junit.Test;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** Full Android JVM catalog/expectation contract, with an inert executor. */
public class ReportedRouteCatalogTest {
 @Test public void actualComparisonDoesNotExposeNavigationButActualRouteDoes(){
   String q="La ruta A tardo 4,5 min y la ruta B tardo 6 min. No medimos el trafico. Que conclusion es segura?";
   AtomicInteger calls=new AtomicInteger();
   CognitiveToolCatalog.Dispatch inert=(tool,args)->{calls.incrementAndGet();return CognitiveTurn.Receipt.handoff();};
   Map<String,CognitiveTurn.Tool> offered=CognitiveToolCatalog.build(q,false,true,false,inert,false);
   assertFalse(offered.containsKey("device.navigate"));
   assertNull(ActionToolExpectation.requiredTool(q,offered));
   Map<String,CognitiveTurn.Tool> nav=CognitiveToolCatalog.build("Llevame a Bilbao",false,true,false,inert,false);
   assertTrue(nav.containsKey("device.navigate"));
   assertEquals("device.navigate",ActionToolExpectation.requiredTool("Llevame a Bilbao",nav));
   assertEquals(0,calls.get());
 }
}
