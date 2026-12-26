package salve.core.autonomy;

import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class IndependentScheduleNaturalSyntaxTest {
    private static final String GOAL = ". Calcula el tiempo mínimo y verifica con una herramienta. Da horarios y explica.";

    private static void assertIndependent(String input, String durations, int workers) {
        assertEquals("parallel_schedule", AutonomousToolCommand.offeredFamilyFor(input));
        assertTrue(AutonomousToolCommand.requiresVerifiedSolver(input));
        JsonObject frame = ParallelScheduleGrounding.parse(input);
        assertNotNull(frame);
        assertEquals(durations, frame.getAsJsonArray("durations").toString());
        assertEquals("[]", frame.getAsJsonArray("edges").toString());
        assertEquals(workers, frame.get("workers").getAsInt());
    }

    @Test public void declarationAndFinalConjunctionAreInterpretedWithoutInventedDependencies() {
        assertIndependent("Hay 2 trabajadores. Las tareas son independientes. A dura 3 minutos, B dura 4 minutos, C dura 5 minutos y D dura 2 minutos" + GOAL,
                "[3,4,5,2]", 2);
    }

    @Test public void otherLabelsUnitsAndEquivalentDeclarationTransfer() {
        assertIndependent("3 robots: Tareas independientes: X tarda 9 segundos, Y tarda 8 segundos y Z dura 2 segundos" + GOAL,
                "[9,8,2]", 3);
        assertIndependent("2 máquinas: sin dependencias; F dura 2 horas y K tarda 1 hora" + GOAL, "[2,1]", 2);
        assertIndependent("2 trabajadores: A dura 6 minutos y B dura 3 minutos" + GOAL, "[6,3]", 2);
    }

    @Test public void declaredIndependenceCannotSwallowContradictoryOrUnknownConstraints() {
        String[] cases = {
                "Hay 2 trabajadores. Las tareas son independientes. A dura 3 minutos, B dura 4 minutos después de A" + GOAL,
                "Hay 2 trabajadores. Las tareas son independientes. No se puede usar B. A dura 3 minutos y B dura 4 minutos" + GOAL,
                "Hay 2 trabajadores. Las tareas son independientes. A dura 3 minutos y B dura 4 minutos. C debe empezar antes de las 3. Calcula el tiempo mínimo y verifica con una herramienta.",
                "2 trabajadores: A dura 3 minutos, B dura 4 minutos, excepto si B espera a A" + GOAL
        };
        for(String q : cases) assertNull(q, ParallelScheduleGrounding.parse(q));
        assertEquals("", AutonomousToolCommand.offeredFamilyFor(cases[0]));
        assertEquals("", AutonomousToolCommand.offeredFamilyFor(cases[1]));
        assertEquals("", AutonomousToolCommand.offeredFamilyFor(cases[2]));
    }

    @Test public void ambiguousUnitsDuplicateLabelsAndNoToolRemainRejected() {
        assertNull(ParallelScheduleGrounding.parse("2 trabajadores: A dura 3 minutos y B dura 4 horas" + GOAL));
        assertNull(ParallelScheduleGrounding.parse("2 trabajadores: A dura 3 minutos y A dura 4 minutos" + GOAL));
        String noTool = "2 trabajadores: A dura 3 minutos y B dura 4 minutos. Calcula el tiempo mínimo sin herramientas.";
        assertEquals("", AutonomousToolCommand.offeredFamilyFor(noTool));
        assertNull(ParallelScheduleGrounding.parse(noTool));
    }

    @Test public void existingDependencyListIsNotCanonicalizedAway() {
        String request = "2 trabajadores: A dura 3 minutos, B dura 5 minutos, C dura 2 minutos después de A y B" + GOAL;
        JsonObject frame = ParallelScheduleGrounding.parse(request);
        assertNotNull(frame);
        assertEquals("[[0,2],[1,2]]", frame.getAsJsonArray("edges").toString());
    }
}
