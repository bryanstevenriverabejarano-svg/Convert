package salve.core.conversation;
import org.junit.Test;
import static org.junit.Assert.*;
public class LiteralTranslationNaturalTest{
 private static final String SOURCE="Hoy llevo una mochila verde y tres libros azules.";
 private static final String S344="Traduce al frances exactamente esta frase: "+SOURCE+" No anadas explicaciones.";
 @Test public void actualNaturalPrefixDelimitsSourceAndInstruction(){
  TranslationRequest p=TranslationRequest.parse(S344);
  assertNotNull(p);assertEquals("frances",p.target);assertEquals(SOURCE,p.source);assertTrue(p.onlyTranslation);
  TranslationRequest s345=TranslationRequest.parse("Traduce al frances: "+SOURCE);
  assertNotNull(s345);assertEquals(SOURCE,s345.source);
 }
 @Test public void quotedSourceNeverLosesItsOwnSentence(){
  TranslationRequest p=TranslationRequest.parse("Traduce al frances exactamente esta frase: \"Hoy llevo una mochila verde. No anadas explicaciones.\"");
  assertNotNull(p);assertEquals("Hoy llevo una mochila verde. No anadas explicaciones.",p.source);assertFalse(p.onlyTranslation);
  p=TranslationRequest.parse("Traduce al frances exactamente esta frase: \""+SOURCE+"\" No anadas explicaciones.");
  assertNotNull(p);assertEquals(SOURCE,p.source);assertTrue(p.onlyTranslation);
  assertNull(TranslationRequest.parse("Traduce al frances exactamente esta frase: \""+SOURCE+" No anadas explicaciones."));
 }
 @Test public void exactLongSourceEchoIsOnlyARecheckSignal(){
  TranslationRequest p=TranslationRequest.parse(S344);
  assertTrue(LiteralTranslationEchoGuard.likelySourceEcho(p,SOURCE));
  assertTrue(LiteralTranslationEchoGuard.likelySourceEcho(p,"  "+SOURCE+"  "));
  assertFalse(LiteralTranslationEchoGuard.likelySourceEcho(p,"Aujourd'hui, je porte un sac a dos vert et trois livres bleus."));
  assertFalse(LiteralTranslationEchoGuard.likelySourceEcho(TranslationRequest.parse("Traduce al frances: Madrid Bilbao Barcelona Sevilla Valencia."),"Madrid Bilbao Barcelona Sevilla Valencia."));
  assertFalse(LiteralTranslationEchoGuard.likelySourceEcho(TranslationRequest.parse("Traduce al frances: hotel."),"hotel."));
  assertFalse(LiteralTranslationEchoGuard.likelySourceEcho(TranslationRequest.parse("Traduce al espanol: "+SOURCE),SOURCE));
  assertFalse(LiteralTranslationEchoGuard.likelySourceEcho(TranslationRequest.parse("Traduce al gallego: "+SOURCE),SOURCE));
  assertTrue(LiteralTranslationEchoGuard.likelySourceEcho(TranslationRequest.parse("Traduce al aleman: Ayer compramos unas entradas para el cine."),"Ayer compramos unas entradas para el cine."));
 }
 @Test public void controllerRetryKeepsIdenticalLiteralSourceAndNoPriorContext(){
  String marker=LiteralTranslationEchoGuard.RETRY_CONTEXT;
  for(boolean again:new boolean[]{false,true}){
   String context=again?marker+"\nold context": "old context";
   String built=salve.core.cognition.CognitivePrompt.build("",S344,new com.google.gson.JsonObject(),"personal identity","old memory",context,
     java.util.Collections.emptyList(),java.util.Collections.emptyMap(),new com.google.gson.JsonArray(),false,2,3200);
   com.google.gson.JsonObject data=salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
   com.google.gson.JsonObject task=data.getAsJsonObject("TASK_STATE");
   assertEquals(again,task.has("translation_recheck"));
   assertEquals(SOURCE,task.getAsJsonObject("translation").get("source").getAsString());
   assertEquals("frances",task.getAsJsonObject("translation").get("target").getAsString());
   assertEquals("",data.get("MEMORY_CONTEXT").getAsString());assertEquals("",data.get("CONTEXT").getAsString());
   assertFalse(built.contains("personal identity"));assertFalse(built.contains("old context"));
   assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
  }
 }
 @Test public void actualMotorBoundedRetryChecksNoToolsAndDeliversOnlyOnce() throws Exception{
  java.nio.file.Path source=java.nio.file.Paths.get("src/main/java/salve/core/MotorConversacional.java");
  if(!java.nio.file.Files.exists(source))source=java.nio.file.Paths.get("app/src/main/java/salve/core/MotorConversacional.java");
  String motor=new String(java.nio.file.Files.readAllBytes(source),java.nio.charset.StandardCharsets.UTF_8);
  int start=motor.indexOf("if (literalTranslation != null)");
  int end=motor.indexOf("// A Word command",start);
  assertTrue(start>=0&&end>start);
  String branch=motor.substring(start,end);
  assertEquals(2,branch.split("runCognitiveTurn\\(", -1).length-1);
  assertEquals(2,branch.split("ignored -> java.util.Collections.emptyMap\\(\\)", -1).length-1);
  assertEquals(1,branch.split("TranslationQualityReview.reason\\(", -1).length-1);
  assertEquals(1,branch.split("TranslationQualityReview.resolves\\(", -1).length-1);
  assertEquals(1,branch.split("deliverResponse\\(", -1).length-1);
  assertTrue(branch.contains("if (closed || !isVoiceContextCurrent()) return;"));
 }
}