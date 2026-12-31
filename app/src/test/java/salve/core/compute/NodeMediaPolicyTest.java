package salve.core.compute;
import com.google.gson.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class NodeMediaPolicyTest {
 @Test public void onlyLocalPrivateLiteralIp(){
  assertTrue(NodeMediaPolicy.localEndpoint("https://10.0.2.2:18443"));
  assertTrue(NodeMediaPolicy.localEndpoint("https://192.168.1.2"));
  assertTrue(NodeMediaPolicy.localEndpoint("https://172.31.0.3"));
  assertFalse(NodeMediaPolicy.localEndpoint("https://172.32.0.3"));
  assertFalse(NodeMediaPolicy.localEndpoint("https://example.com"));
  assertFalse(NodeMediaPolicy.localEndpoint("https://127.0.0.1"));
  assertFalse(NodeMediaPolicy.localEndpoint("https://10.0.2.2@evil.com"));
 }
 @Test public void requireBoundedMedia(){
  assertTrue(NodeMediaPolicy.valid("que ves","image/png",new byte[1]));
  assertFalse(NodeMediaPolicy.valid("que ves","image/png",new byte[196001]));
  assertFalse(NodeMediaPolicy.valid("que ves","text/html",new byte[1]));
  assertFalse(NodeMediaPolicy.valid(" ","audio/wav",new byte[1]));
 }
 @Test public void oldNodeNeverReceivesMedia(){
  assertFalse(NodeMediaPolicy.admits(JsonParser.parseString("{\"protocol\":1,\"ready\":true,\"free_slots\":1}").getAsJsonObject(),"image/png",10));
 }
 @Test public void healthMustMatchModalityAndBounds(){
  JsonObject h=JsonParser.parseString("{\"protocol\":1,\"ready\":true,\"free_slots\":1,\"max_media_bytes\":196000,\"media_mimes\":[\"image/png\"]}").getAsJsonObject();
  assertTrue(NodeMediaPolicy.admits(h,"image/png",42));
  assertFalse(NodeMediaPolicy.admits(h,"audio/wav",42));
  assertFalse(NodeMediaPolicy.admits(h,"image/png",196001));
  h.addProperty("free_slots",0);assertFalse(NodeMediaPolicy.admits(h,"image/png",42));
 }
 @Test public void payloadOnlyHasExplicitContent(){
  JsonObject p=NodeMediaPolicy.payload("b7c86fd0-854d-4c44-9777-01983aafb3c5","Test","image/png",new byte[]{97,98,99});
  assertEquals("Test",p.get("prompt").getAsString());assertEquals(6,p.size());
  JsonObject m=p.getAsJsonObject("media");
  assertEquals("YWJj",m.get("data").getAsString());
  assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",m.get("sha256").getAsString());
 }
 @Test public void originUsesVerifiedNodeAndReceiptNotModelText() throws Exception {
  ComputeNode node=new ComputeNode("lab","Salve LAB","https://10.0.2.2:18444","abcdefghijklmnopqrstuvwxyz123456");
  JsonObject r=new JsonObject();r.addProperty("protocol",1);r.addProperty("id","expected");r.addProperty("status","SUCCESS");
  r.addProperty("text","Soy otro nodo");r.addProperty("model","Untrusted label");
  salve.core.ModelResult result=NodeMediaPolicy.confirmedResult(node,"expected",r,42);
  assertEquals("Nodo Salve LAB / multimedia",result.responseOrigin());
  assertEquals("Soy otro nodo",result.getText()); assertEquals(42,result.getLatencyMillis());
  try{NodeMediaPolicy.confirmedResult(node,"other",r,1);fail("mismatched receipt");}catch(java.io.IOException expected){}
  r.addProperty("status","ERROR");
  try{NodeMediaPolicy.confirmedResult(node,"expected",r,1);fail("error receipt");}catch(java.io.IOException expected){}
 }
}
