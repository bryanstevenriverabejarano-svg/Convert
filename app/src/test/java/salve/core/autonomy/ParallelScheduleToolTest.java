package salve.core.autonomy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;
public class ParallelScheduleToolTest {
    private static JsonObject obj(String source){return JsonParser.parseString(source).getAsJsonObject();}
    @Test public void actualKernelAndIndependentOracleAgree() {
        JsonObject input=obj("{\"durations\":[4,3,5,2],\"edges\":[[0,1],[1,3],[2,3]],\"workers\":2}");
        JsonObject result=ToolKernels.execute("parallel_schedule","BOUNDED_BRANCH",input,new OperationBudget(500000));
        assertEquals(9,result.get("makespan").getAsInt());
        assertTrue(ToolVerifier.verify("parallel_schedule",input,result,new OperationBudget(500000)).passed);
        assertEquals(2,ToolRegistry.describe("parallel_schedule").getAsJsonArray("strategies").size());
    }
    @Test public void independentVerifierFindsBetterWitnessAndHandlesBoundGap() {
        JsonObject input=obj("{\"durations\":[2,2,2],\"edges\":[],\"workers\":2}");
        JsonObject exact=ToolKernels.execute("parallel_schedule","BOUNDED_BRANCH",input,new OperationBudget(500000));
        assertEquals(4,exact.get("makespan").getAsInt()); assertEquals(3,exact.get("lowerBound").getAsInt());
        assertTrue(ToolVerifier.verify("parallel_schedule",input,exact,new OperationBudget(500000)).passed);
        JsonObject serial=obj("{\"status\":\"ok\",\"starts\":[0,2,4],\"assigned\":[0,0,0],\"makespan\":6,\"lowerBound\":3}");
        assertFalse(ToolVerifier.verify("parallel_schedule",input,serial,new OperationBudget(500000)).passed);
        JsonObject large=obj("{\"durations\":[300,300,300],\"edges\":[],\"workers\":2}");
        JsonObject candidate=ToolKernels.execute("parallel_schedule","BOUNDED_BRANCH",large,new OperationBudget(500000));
        assertFalse(ToolVerifier.verify("parallel_schedule",large,candidate,new OperationBudget(500000)).passed);
    }
    @Test public void rejectsOverlapAndAlteredBoundsAndCycles() {
        JsonObject input=obj("{\"durations\":[3,3],\"edges\":[[0,1]],\"workers\":2}");
        JsonObject bogus=obj("{\"status\":\"ok\",\"starts\":[0,0],\"assigned\":[0,1],\"makespan\":3,\"lowerBound\":6}");
        assertFalse(ToolVerifier.verify("parallel_schedule",input,bogus,new OperationBudget(1000)).passed);
        JsonObject good=ToolKernels.execute("parallel_schedule","BOUNDED_BRANCH",input,new OperationBudget(1000));
        good.addProperty("lowerBound",3);
        assertFalse(ToolVerifier.verify("parallel_schedule",input,good,new OperationBudget(1000)).passed);
        try {
            ToolKernels.execute("parallel_schedule","BOUNDED_BRANCH",obj("{\"durations\":[2,2],\"edges\":[[0,1],[1,0]],\"workers\":2}"),new OperationBudget(1000));fail();
        } catch(IllegalArgumentException expected){}
    }
    @Test public void realLabVerifiesAndRestoresNewFamily() {
        final String[] saved={null};
        AutonomousToolLab.StateStore store=new AutonomousToolLab.StateStore(){
            public String read(){return saved[0];} public void write(String json){saved[0]=json;}
        };
        AutonomousToolLab lab=new AutonomousToolLab(store);
        JsonObject challenge=obj("{\"schema\":1,\"id\":\"plan-a\",\"family\":\"parallel_schedule\",\"input\":{\"durations\":[4,3,5,2],\"edges\":[[0,1],[1,3],[2,3]],\"workers\":2}}");
        JsonObject result=lab.solve(challenge,()->false);
        assertTrue(result.get("verified").getAsBoolean());assertNotNull(saved[0]);
        assertEquals(9,result.getAsJsonObject("result").get("makespan").getAsInt());
        AutonomousToolLab restored=new AutonomousToolLab(store);
        JsonObject result2=restored.solve(obj("{\"schema\":1,\"id\":\"plan-b\",\"family\":\"parallel_schedule\",\"input\":{\"durations\":[2,2,2],\"edges\":[],\"workers\":2}}"),()->false);
        assertTrue(result2.get("verified").getAsBoolean());
        assertEquals(4,result2.getAsJsonObject("result").get("makespan").getAsInt());
    }
    @Test public void computationalRoutingDistinguishesParallelTasksFromFixedIntervals() {
        String plan = "Dos trabajadores. A dura 4 minutos, B dura 3 despues de A, C dura 5, D dura 2 despues de B y C. Calcula el tiempo minimo y verifica con una herramienta.";
        assertEquals("parallel_schedule",AutonomousToolCommand.offeredFamilyFor(plan));
        assertTrue(AutonomousToolCommand.requiresVerifiedSolver(plan));
        assertEquals("schedule",AutonomousToolCommand.offeredFamilyFor("Intervalos A 0-5 valor 8 y B 5-7 valor 9. Maximiza sin solaparse."));
        assertEquals("dependencies",AutonomousToolCommand.offeredFamilyFor("Orden topologico de 3 tareas."));
        assertEquals("",AutonomousToolCommand.offeredFamilyFor("Tareas con dependencias, duracion 2, 3 y 4 y dos trabajadores."));
        assertEquals("",AutonomousToolCommand.offeredFamilyFor(plan + " No uses herramientas."));
    }
}