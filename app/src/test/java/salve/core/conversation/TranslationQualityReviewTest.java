package salve.core.conversation;
import org.junit.Test;
import static org.junit.Assert.*;
public class TranslationQualityReviewTest {
 private static final String ARABIC="Traduce al arabe: El lunes compraremos cuatro manzanas verdes y dos peras.";
 private static final String MIXED="\u0633\u0646\u0634\u062a\u0631\u064a \u064a\u0648\u0645 \u0627\u0644\u0627\u062b\u0646\u064a\u0646 \u0623\u0631\u0628\u0639 \u062a\u0641\u0627\u062d\u0627\u062a \u062e\u0636\u0631\u0627\u0621 \u0648 \u0926\u094b \u0643\u0645\u062b\u0631\u0649\u0964";
 private static final String NATIVE="\u0633\u0646\u0634\u062a\u0631\u064a \u064a\u0648\u0645 \u0627\u0644\u0627\u062b\u0646\u064a\u0646 \u0623\u0631\u0628\u0639 \u062a\u0641\u0627\u062d\u0627\u062a \u062e\u0636\u0631\u0627\u0621 \u0648\u062d\u0628\u062a\u064a \u0643\u0645\u062b\u0631\u0649.";
 @Test public void actualMixedScriptOneReviewRequiresExpectedScript(){
  TranslationRequest p=TranslationRequest.parse(ARABIC);
  assertEquals(TranslationQualityReview.Reason.SCRIPT_MIX,TranslationQualityReview.reason(p,MIXED));
  assertTrue(TranslationQualityReview.resolves(p,MIXED,NATIVE,TranslationQualityReview.Reason.SCRIPT_MIX));
  assertFalse(TranslationQualityReview.resolves(p,MIXED,MIXED,TranslationQualityReview.Reason.SCRIPT_MIX));
  assertFalse(TranslationQualityReview.resolves(p,MIXED,"different Latin sentence",TranslationQualityReview.Reason.SCRIPT_MIX));
 }
 @Test public void noExtraReviewOrSemanticCertification(){
  String src="Hoy llevo una mochila verde y tres libros azules.";
  TranslationRequest p=TranslationRequest.parse("Traduce al frances: "+src);
  assertEquals(TranslationQualityReview.Reason.SOURCE_ECHO,TranslationQualityReview.reason(p,src));
  assertEquals(TranslationQualityReview.Reason.NONE,TranslationQualityReview.reason(p,"Bonjour."));
  assertTrue(TranslationQualityReview.resolves(p,src,"Bonjour.",TranslationQualityReview.Reason.SOURCE_ECHO));
  assertFalse(TranslationQualityReview.resolves(p,src,"Bonjour.",TranslationQualityReview.Reason.NONE));
 }
 @Test public void scriptRetryUsesSameLiteralSourceAndEmptyContext(){
  String built=salve.core.cognition.CognitivePrompt.build("",ARABIC,new com.google.gson.JsonObject(),"identity","memory",
    TranslationQualityReview.SCRIPT_RETRY_CONTEXT+"\nold context",java.util.Collections.emptyList(),java.util.Collections.emptyMap(),
    new com.google.gson.JsonArray(),false,2,3200);
  com.google.gson.JsonObject data=salve.core.autonomy.AutonomousToolCommand.parseObject(built.substring(built.lastIndexOf('\n')+1));
  com.google.gson.JsonObject task=data.getAsJsonObject("TASK_STATE");
  assertTrue(task.get("translation_recheck").getAsString().contains("escritura"));
  assertEquals(TranslationRequest.parse(ARABIC).source,task.getAsJsonObject("translation").get("source").getAsString());
  assertFalse(built.contains("old context"));assertFalse(built.contains("memory"));assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
 }
}
