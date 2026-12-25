package salve.core.evaluation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic local receipts and metric inputs; no model, memory, or external tools. */
public class EvaluationIntegrityTest {
    private static String caseJson(String id, String rules) {
        return "{\"id\":\"" + id + "\",\"tema\":\"prueba\",\"pregunta\":\"¿Hola?\",\"reglas\":" + rules + "}";
    }

    @Test public void zeroRulesCannotCreatePerfectMark() {
        assertThrows(IllegalArgumentException.class, () ->
                ConversationExam.parse("{\"casos\":[" + caseJson("a", "[]") + "]}"));
    }
    @Test public void duplicateCaseCannotCountTwice() {
        String c = caseJson("a", "[\"sin_tecnico\"]");
        assertThrows(IllegalArgumentException.class, () ->
                ConversationExam.parse("{\"casos\":[" + c + "," + c + "]}"));
    }
    @Test public void duplicateRuleCannotWeightOneMetricTwice() {
        assertThrows(IllegalArgumentException.class, () ->
                ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"sin_tecnico\",\"sin_tecnico\"]") + "]}"));
    }
    @Test public void invalidMinimumCannotBeAValidRule() {
        for (String invalid : Arrays.asList("minimo:0","minimo:-1","minimo:xyz","minimo:+1","minimo:01","minimo:999999999999")) {
            assertThrows(IllegalArgumentException.class, () ->
                    ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"" + invalid + "\"]") + "]}"));
        }
    }
    @Test public void emptyExamIsNotValid() {
        assertThrows(IllegalArgumentException.class, () -> ConversationExam.parse("{\"casos\":[]}"));
    }
    @Test public void emptyReportDoesNotClaimSuccess() {
        String report = ConversationExam.report(Collections.emptyList(), 10.0, 0);
        assertFalse(report.contains("Sin fallos"));
        assertTrue(report.contains("Sin casos evaluados"));
    }
    @Test public void idCannotBeBlank() {
        assertThrows(IllegalArgumentException.class, () ->
                ConversationExam.parse("{\"casos\":[" + caseJson(" ", "[\"sin_tecnico\"]") + "]}"));
    }
    @Test public void emptyReplyCannotPassMinimalFormattingRule() {
        ConversationExam.Case c = ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"sin_tecnico\"]") + "]}").get(0);
        assertFalse(ConversationExam.grade(c,new ConversationExam.Attempt("\u00a0\u200b\u0001",null,null)).ok());
    }
    @Test public void oldGradeWithInconsistentPreviousNoteCannotBeCompared() {
        ConversationExam.Case c = ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"sin_tecnico\"]") + "]}").get(0);
        ConversationExam.Grade g=ConversationExam.grade(c,new ConversationExam.Attempt("Hola",null,null));
        String report=ConversationExam.report(Collections.singletonList(g),Double.NaN,10);
        assertFalse(report.contains("igual que el anterior"));
    }
    @Test public void negativeDurationNotReportedAsMeasuredTime() {
        ConversationExam.Case c = ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"sin_tecnico\"]") + "]}").get(0);
        ConversationExam.Grade g=ConversationExam.grade(c,new ConversationExam.Attempt("Hola",null,null));
        String report=ConversationExam.report(Collections.singletonList(g),null,-1);
        assertTrue(report.contains("duración no verificada"));
    }
    @Test public void invisibleResponseIsNotQualitySuccess() {
        TurnQualityAssessment invisible=ConversationQualityEvaluator.evaluate("\u00a0\u200b\u0001",false,false,false,false,1);
        assertFalse(invisible.passed());
        assertTrue(invisible.getIssues().contains("empty"));
    }
    @Test public void negativeLatencyIsNotQualitySuccess() {
        TurnQualityAssessment negative=ConversationQualityEvaluator.evaluate("Texto válido",false,false,false,false,-1);
        assertFalse(negative.passed());
        assertTrue(negative.getIssues().contains("invalid_latency"));
    }
    @Test public void visibleSpanishAndEmojiRemainMetricInputs() {
        assertTrue(ConversationQualityEvaluator.evaluate("¡Hola! 😊",false,false,false,false,10).passed());
        assertTrue(ConversationQualityEvaluator.evaluate("á",false,false,false,false,10).passed());
    }
    @Test public void missingCasesCannotClaimAllPassed() {
        JsonObject detail=JsonParser.parseString("{\"mark\":10,\"cases\":[]}").getAsJsonObject();
        assertFalse(ConversationExam.answers(detail).contains("no fallé ningún caso"));
    }
    @Test public void missingFailureEvidenceCannotClaimAllPassed() {
        JsonObject detail=JsonParser.parseString("{\"mark\":10,\"cases\":[{\"question\":\"prueba\"}]}").getAsJsonObject();
        assertFalse(ConversationExam.answers(detail).contains("no fallé ningún caso"));
    }
    @Test public void malformedFailureIsNotPresentedAsEvidence() {
        JsonObject detail=JsonParser.parseString("{\"mark\":10,\"cases\":[{\"question\":\"prueba\",\"failed\":[{}]}]}").getAsJsonObject();
        assertTrue(ConversationExam.answers(detail).contains("No puedo verificar"));
    }
    @Test public void blankQueryIsNotEvidenceOfSearch() {
        ConversationExam.Case c = ConversationExam.parse("{\"casos\":[" + caseJson("a", "[\"consulta_limpia\"]") + "]}").get(0);
        assertFalse(ConversationExam.grade(c,new ConversationExam.Attempt("Hola",null,Collections.singletonList("\u00a0\u200b"))).ok());
    }
}
