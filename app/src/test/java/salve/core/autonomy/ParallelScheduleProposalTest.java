package salve.core.autonomy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelScheduleProposalTest {
    private static final String REQUEST="2 trabajadores. A dura 3 minutos, B dura 5, C dura 4 despues de A, D dura 2 despues de A, E dura 6 despues de B y C, F dura 3 despues de D. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";
    private static ParallelScheduleGrounding.Interpretation frame(){
        ParallelScheduleGrounding.Interpretation f=ParallelScheduleGrounding.interpret(REQUEST);assertNotNull(f);return f;
    }
    private static JsonObject challenge(JsonObject data){return ParallelScheduleGrounding.challenge(data).getAsJsonObject("challenge");}
    @Test public void validProposalRemainsVerifiedAgainstUserData(){
        var frame=frame();var result=ParallelScheduleGrounding.checkProposal(frame,challenge(frame.data()));
        assertFalse(result.corrected);assertEquals("",result.explanation);assertTrue(result.audit.contains("COINCIDE"));
        assertEquals(frame.data(),result.arguments().getAsJsonObject("challenge").getAsJsonObject("input"));
    }
    @Test public void wrongNumbersAreExposedButNeverExecuted(){
        var frame=frame();JsonObject wrong=frame.data();wrong.addProperty("workers",3);wrong.getAsJsonArray("durations").set(2,new com.google.gson.JsonPrimitive(8));
        var result=ParallelScheduleGrounding.checkProposal(frame,challenge(wrong));
        assertTrue(result.corrected);assertTrue(result.explanation.contains("trabajadores 3"));
        assertTrue(result.explanation.contains("duraciones [3, 5, 8, 2, 6, 3]"));
        assertTrue(result.explanation.contains("trabajadores 2"));
        assertTrue(result.audit.contains("\"durations\":[3,5,8,2,6,3]"));
        assertTrue(result.audit.contains("CORREGIDA ANTES DE EJECUTAR"));
        assertEquals(frame.data(),result.arguments().getAsJsonObject("challenge").getAsJsonObject("input"));
    }
    @Test public void alternativeAlgorithmOrUntrustedTextIsNotPassedThrough(){
        var frame=frame();JsonObject proposal=challenge(frame.data());proposal.addProperty("family","schedule");
        var result=ParallelScheduleGrounding.checkProposal(frame,proposal);
        assertTrue(result.corrected);assertTrue(result.explanation.contains("familia schedule"));
        assertEquals("parallel_schedule",result.arguments().getAsJsonObject("challenge").get("family").getAsString());
        proposal.addProperty("family","<text untrusted>");
        assertFalse(ParallelScheduleGrounding.checkProposal(frame,proposal).explanation.contains("<text untrusted>"));
        proposal=challenge(frame.data());proposal.getAsJsonObject("input").add("durations",JsonParser.parseString("[\"<raw untrusted>\"]"));
        assertFalse(ParallelScheduleGrounding.checkProposal(frame,proposal).explanation.contains("<raw untrusted>"));
        assertFalse(ParallelScheduleGrounding.checkProposal(frame,proposal).audit.contains("<raw untrusted>"));
    }
    @Test public void actualModelAttemptIsSeparateFromAControllerRecovery(){
        var frame=frame();
        String raw="{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"SOLVE_CHALLENGE\",\"arguments\":"+
                ParallelScheduleGrounding.challenge(frame.data())+"}}";
        String audit=salve.core.cognition.MathProposalAudit.auditModelAttempt(frame,raw);
        assertTrue(audit.contains("Familia propuesta: parallel_schedule"));
        assertTrue(audit.contains("COINCIDE"));
        assertFalse(salve.core.cognition.MathProposalAudit.auditModelAttempt(frame,"propuesta inválida <privado>").contains("<privado>"));
        assertTrue(salve.core.cognition.MathProposalAudit.auditModelAttempt(frame,"{\"mode\":\"respond\",\"message\":\"hola\",\"action\":null}").contains("no propuso"));
        JsonObject bad=frame.data();bad.addProperty("workers",3);
        String recovery=ParallelScheduleGrounding.auditRecovery(frame,bad);
        assertTrue(recovery.contains("\"workers\":3"));
        assertTrue(recovery.contains("respaldo del controlador"));
        assertTrue(ParallelScheduleGrounding.auditRecovery(frame,frame.data()).contains("extracción focalizada del modelo, contrastada"));
        assertTrue(ParallelScheduleGrounding.auditRecovery(frame,null).contains("respaldo del controlador"));
    }
    @Test(expected=IllegalArgumentException.class) public void ambiguousWithoutGroundedFrameIsNotAutoCorrected(){
        ParallelScheduleGrounding.checkProposal(null,new JsonObject());
    }
}
