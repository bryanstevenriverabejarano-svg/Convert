package salve.core.autonomy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;

public class ToolConversationPresentationTest {
    private static JsonObject solve(String challenge) {
        return new AutonomousToolLab().solve(JsonParser.parseString(challenge).getAsJsonObject(),()->false);
    }
    private static final String REQUEST="2 trabajadores. A dura 3 minutos, B dura 5, C dura 4 despues de A, D dura 2 despues de A, E dura 6 despues de B y C, F dura 3 despues de D. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";

    @Test public void actualVerifiedScheduleIsHumanFirstAndTechnicalSecond() {
        ParallelScheduleGrounding.Interpretation frame=ParallelScheduleGrounding.interpret(REQUEST);
        assertNotNull(frame);
        JsonObject challenge=ParallelScheduleGrounding.challenge(frame.data()).getAsJsonObject("challenge");
        JsonObject report=new AutonomousToolLab().solve(challenge,()->false);
        assertTrue(report.get("verified").getAsBoolean());
        String output=ToolConversationPresentation.compose(report,frame,challenge.toString());
        assertTrue(output.startsWith("El tiempo mínimo es de 13 minutos."));
        assertTrue(output.contains("Trabajador 1:"));
        assertTrue(output.contains("Trabajador 2:"));
        assertTrue(output.contains("A de 0 a 3"));
        assertTrue(output.contains("también en minutos"));
        assertTrue(output.indexOf("Datos técnicos de verificación:") > output.indexOf("no se puede terminar antes"));
        assertTrue(output.contains("\"makespan\":13"));
        assertTrue(output.contains(challenge.toString()));
    }

    @Test public void novelScheduleUsesActualVerifiedDataAndHours() {
        String question="2 trabajadores. X dura 2 horas, Y dura 3, Z dura 4 despues de X, W dura 1 despues de Y y Z. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";
        ParallelScheduleGrounding.Interpretation frame=ParallelScheduleGrounding.interpret(question);
        assertNotNull(frame);
        JsonObject challenge=ParallelScheduleGrounding.challenge(frame.data()).getAsJsonObject("challenge");
        JsonObject report=new AutonomousToolLab().solve(challenge,()->false);
        String result=ToolConversationPresentation.explain(report,frame);
        assertTrue(result.startsWith("El tiempo mínimo es de 7 horas."));
        assertTrue(result.contains("X de 0 a 2"));
        assertTrue(result.contains("Z de 2 a 6"));
        assertTrue(result.contains("también en horas"));
        assertEquals("",ToolConversationPresentation.explain(report,ParallelScheduleGrounding.interpret(REQUEST)));
    }

    @Test public void noCandidatePromotedAsVerifiedProse() {
        JsonObject report=new JsonObject();report.addProperty("status","unverified");report.addProperty("verified",false);
        assertEquals("",ToolConversationPresentation.explain(report,null));
        assertTrue(ToolConversationPresentation.compose(report,null,"{}").startsWith("No encontré una solución verificada"));
    }

    @Test public void otherFamiliesExplainWithoutInventingUnitsAndKeepData() {
        JsonObject route=solve("{\"schema\":1,\"id\":\"route\",\"family\":\"route\",\"input\":{\"nodes\":3,\"edges\":[[0,1,2],[1,2,3]],\"source\":0,\"target\":2}}");
        assertTrue(ToolConversationPresentation.explain(route,null).contains("El coste mínimo es 5"));
        assertTrue(ToolConversationPresentation.explain(route,null).contains("0 → 1 → 2"));
        JsonObject knapsack=solve("{\"schema\":1,\"id\":\"pack\",\"family\":\"knapsack\",\"input\":{\"capacity\":4,\"items\":[{\"weight\":2,\"value\":3},{\"weight\":3,\"value\":7}]}}");
        assertTrue(ToolConversationPresentation.explain(knapsack,null).contains("valor total de 7"));
        JsonObject ranges=solve("{\"schema\":1,\"id\":\"ranges\",\"family\":\"schedule\",\"input\":{\"jobs\":[{\"start\":0,\"end\":2,\"value\":3},{\"start\":2,\"end\":4,\"value\":5}]}}");
        assertTrue(ToolConversationPresentation.explain(ranges,null).contains("mayor valor suma 8"));
        JsonObject deps=solve("{\"schema\":1,\"id\":\"deps\",\"family\":\"dependencies\",\"input\":{\"nodes\":3,\"edges\":[[0,1],[1,2]]}}");
        assertTrue(ToolConversationPresentation.explain(deps,null).contains("0 → 1 → 2"));
    }
}
