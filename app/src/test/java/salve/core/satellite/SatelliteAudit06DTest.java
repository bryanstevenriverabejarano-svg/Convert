package salve.core.satellite;
import com.google.gson.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class SatelliteAudit06DTest{
 static JsonObject json(String s){return JsonParser.parseString(s).getAsJsonObject();}
 @Test public void malformedRejectsWithoutException(){
  assertNull(SatelliteProtocol.parseAssignment(json("{\"task\":{\"id\":null,\"kind\":\"compute\"}}")));
  assertNull(SatelliteProtocol.parseAssignment(json("{\"task\":{\"id\":{},\"kind\":\"compute\"}}")));
  assertEquals("",SatelliteProtocol.computePrompt(json("{\"prompt\":{}}")));
 }
 @Test public void onlyReadyResults(){
  assertNull(SatelliteProtocol.resultText(json("{\"ready\":false,\"output\":{\"status\":\"ok\",\"text\":\"synthetic\"}}")));
  assertNull(SatelliteProtocol.resultText(json("{\"ready\":\"true\",\"output\":{\"status\":\"ok\",\"text\":\"synthetic\"}}")));
 }
 @Test public void malformedCapabilitiesFailClosed(){
  JsonArray a=new JsonArray();a.add("compute");a.add(JsonNull.INSTANCE);assertTrue(SatelliteCapabilities.fromJson(a).none());
 }
}
