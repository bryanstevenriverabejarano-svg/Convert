package salve.core.cognition;
import org.junit.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.Assert.*;
public class ReportedRouteAssessmentTest {
 private static final String ACTUAL="La ruta A tardo 4,5 min y la ruta B tardo 6 min. No medimos el trafico. Que conclusion es segura?";
 @Test public void measurementsAreNotMapPermissionEvenIfCatalogOffersIt(){
  for(String q:new String[]{ACTUAL,"El trayecto A tardo 4,5 min y el B tardo 6 min. No medimos el trafico. Que conclusion es segura?","La ruta C duro 18 segundos y la ruta D duro 25 segundos. Que podemos concluir?"}){
   assertTrue(q,DeviceActionIntent.reportedRouteAssessment(q));
   assertFalse(DeviceActionIntent.offeredExact(DeviceActionIntent.Kind.NAVIGATE,q));
   assertFalse(DeviceActionIntent.offered(DeviceActionIntent.Kind.NAVIGATE,q));

   try{DeviceActionIntent.checkedTarget(DeviceActionIntent.Kind.NAVIGATE,q,"ruta A");fail("No navigation authorization");}catch(IllegalArgumentException expected){}
  }
 }
 @Test public void expectationUsesSameGuardEvenIfCatalogOffersIt(){
   Map<String,CognitiveTurn.Tool> offered=new LinkedHashMap<>();
   offered.put("device.navigate",new CognitiveTurn.Tool("synthetic adapter",args -> new CognitiveTurn.Receipt("not invoked")));
   assertNull(ActionToolExpectation.requiredTool(ACTUAL,offered));
   assertEquals("device.navigate",ActionToolExpectation.requiredTool("Llevame a Bilbao",offered));
 }
 @Test public void actualNavigationIntentStillOffersAndChecksLiteralDestinations(){
  for(String q:new String[]{"Llevame a Bilbao","Como llego a Bilbao?","Dame la ruta hasta Bilbao","Ruta a Bilbao","La ruta A tardo 4,5 min y la ruta B tardo 6 min. Que conclusion es segura? Llevame a Bilbao"}){
   assertFalse(DeviceActionIntent.reportedRouteAssessment(q));
   assertTrue(q,DeviceActionIntent.offered(DeviceActionIntent.Kind.NAVIGATE,q));
   assertEquals("Bilbao",DeviceActionIntent.checkedTarget(DeviceActionIntent.Kind.NAVIGATE,q,"Bilbao"));
  }
 }
 @Test public void actualEvidencePromptCanKeepBothMeasuredValuesWithoutRouteRequirement(){
   String built=CognitivePrompt.build("",ACTUAL,new com.google.gson.JsonObject(),"","", "",
     java.util.Collections.emptyList(),java.util.Collections.emptyMap(),new com.google.gson.JsonArray(),false,2,6000);
   com.google.gson.JsonObject data=salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
   com.google.gson.JsonObject task=data.getAsJsonObject("TASK_STATE");
   assertFalse(task.has("required_action"));
   com.google.gson.JsonObject evidence=task.getAsJsonObject("uncontrolled_evidence");
   assertNotNull(evidence);
   assertEquals("4,5",evidence.get("first_value").getAsString());
   assertEquals("6",evidence.get("second_value").getAsString());
   assertEquals("No medimos el trafico.",evidence.get("control_limit").getAsString());
   assertFalse(evidence.has("cause"));
   assertEquals(ACTUAL,data.get("USER_INPUT").getAsString());
   assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
 }
}