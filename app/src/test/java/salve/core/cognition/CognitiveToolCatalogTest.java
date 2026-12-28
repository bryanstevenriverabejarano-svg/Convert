package salve.core.cognition;

import com.google.gson.JsonObject;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

/** The catalog is a controller-owned allowlist, never a model-selected permission. */
public class CognitiveToolCatalogTest {
    private static final CognitiveToolCatalog.Dispatch NO_OP = (name, args) ->
            new CognitiveTurn.Receipt("ok");

    @Test public void photoTurnCannotExposeExecutableTools() {
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                "Escribe hola por WhatsApp y sincroniza mi nube", true, true, true, NO_OP);
        assertTrue(tools.isEmpty());
    }

    @Test public void nonCreatorDoesNotSeePrivateMemoryOrCloud() {
        Map<String, CognitiveTurn.Tool> guest = CognitiveToolCatalog.build(
                "sincroniza tus recuerdos", false, false, false, NO_OP);
        assertFalse(guest.containsKey("memory.lookup"));
        assertFalse(guest.containsKey("cloud.sync"));
        assertFalse(guest.containsKey("runtime.status"));
        assertTrue(guest.containsKey("web.search"));
        Map<String, CognitiveTurn.Tool> creator = CognitiveToolCatalog.build(
                "sincroniza tus recuerdos", false, true, false, NO_OP);
        assertTrue(creator.containsKey("memory.lookup"));
        assertTrue(creator.containsKey("cloud.sync"));
    }

    @Test public void runtimeTelemetryOfferedOnlyForActualOperationalRequest() {
        for (String input : new String[]{"Hola", "¿Qué es la NPU?", "¿Cómo podemos aprender mejor?",
                "Busca en tus recuerdos Nuvarel", "Dibuja una figura"})
            assertFalse(input,CognitiveToolCatalog.build(input,false,true,false,NO_OP).containsKey("runtime.status"));
        for (String input : new String[]{"¿Cuánta RAM tienes disponible?", "Muéstrame tu estado operativo"}) {
            assertTrue(input,CognitiveToolCatalog.build(input,false,true,false,NO_OP).containsKey("runtime.status"));
            assertTrue(input,CognitiveToolCatalog.build(input,false,false,false,NO_OP).containsKey("runtime.status"));
        }
    }
    @Test public void cloudNeverAppearsWithoutExplicitSyncIntent() {
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                "¿Cómo te encuentras?", false, true, false, NO_OP);
        assertFalse(tools.containsKey("cloud.sync"));
        assertTrue(CognitiveToolCatalog.build("restaura mi memoria de pCloud",
                false, true, false, NO_OP).containsKey("cloud.sync"));
        assertFalse(CognitiveToolCatalog.build("restaura mi memoria de pCloud",
                false, false, false, NO_OP).containsKey("cloud.sync"));
    }

    @Test public void sensitiveToolsRequireBothOriginalIntentAndServiceAvailability() {
        assertFalse(CognitiveToolCatalog.build("toca la pantalla",
                false, true, false, NO_OP).containsKey("TAP"));
        assertFalse(CognitiveToolCatalog.build("hola",
                false, true, true, NO_OP).containsKey("TAP"));
        Map<String, CognitiveTurn.Tool> allowed = CognitiveToolCatalog.build(
                "toca la pantalla", false, true, true, NO_OP);
        assertTrue(allowed.containsKey("TAP"));
        assertTrue(allowed.containsKey("ESCRIBIR"));
        assertFalse(allowed.containsKey("DEPLOY_WEB"));
        assertTrue(CognitiveToolCatalog.build("publica mi página web",
                false, true, false, NO_OP).containsKey("DEPLOY_WEB"));
    }

    @Test public void invalidArgumentKeysNeverReachAndroidExecutor() {
        AtomicInteger calls = new AtomicInteger();
        CognitiveToolCatalog.Dispatch counted = (name, args) -> {
            calls.incrementAndGet();
            return new CognitiveTurn.Receipt("ejecutado");
        };
        Map<String, CognitiveTurn.Tool> allowed = CognitiveToolCatalog.build(
                "toca la pantalla", false, true, true, counted);
        String bad = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"TAP\",\"arguments\":{\"x\":1,\"y\":2,\"hidden\":\"danger\"}}}";
        CognitiveTurn.run((receipts, repair, left) -> {
            return salve.core.ModelResult.success(bad, 0);
        }, allowed, () -> false);
        assertEquals(0, calls.get());
    }

    @Test public void noToolEscalationThroughActionText() {
        Map<String, CognitiveTurn.Tool> normal = CognitiveToolCatalog.build(
                "Hola", false, true, false, NO_OP);
        assertFalse(normal.containsKey("TAP"));
        assertFalse(normal.containsKey("ESCRIBIR"));
        assertFalse(normal.containsKey("DEPLOY_WEB"));
        assertFalse(normal.containsKey("AVATAR_CREATE"));
        assertFalse(normal.containsKey("SOLVE_CHALLENGE"));
        assertTrue(normal.containsKey("memory.lookup"));
    }

    @Test public void wardrobeStillSupportsSelectionBySavedId() {
        Map<String, CognitiveTurn.Tool> catalog = CognitiveToolCatalog.build(
                "viste tu avatar", false, true, false, NO_OP);
        assertTrue(catalog.containsKey("AVATAR_LIST"));
        assertTrue(catalog.containsKey("AVATAR_WEAR"));
        assertTrue(catalog.containsKey("AVATAR_CREATE"));
        // The dispatch preserves the existing AvatarDesignRequest alternative of id/name.
        // A strict validator in the actual Android executor remains authoritative.
        assertTrue(catalog.get("AVATAR_WEAR").description.contains("id:string"));
    }

    @Test public void evidenceToolIsPrivateRelevantAndSurvivesTinyCatalog() {
        Map<String, CognitiveTurn.Tool> creator = CognitiveToolCatalog.build(
                "¿Qué aprendiste mientras dormías?", false, true, false, NO_OP);
        assertTrue(creator.containsKey("evidence.inspect"));
        assertTrue(CognitivePrompt.limitTools(
                CognitivePrompt.prioritize(creator, "¿Qué aprendiste mientras dormías?"))
                .containsKey("evidence.inspect"));
        Map<String, CognitiveTurn.Tool> guest = CognitiveToolCatalog.build(
                "¿Qué aprendiste mientras dormías?", false, false, false, NO_OP);
        assertFalse(guest.containsKey("evidence.inspect"));
        assertFalse(CognitiveToolCatalog.build("Hola", false, true, false, NO_OP)
                .containsKey("evidence.inspect"));
        assertFalse(CognitiveToolCatalog.build("Muéstrame tu registro de ejecución",
                true, true, false, NO_OP).containsKey("evidence.inspect"));
    }

    @Test public void modelCannotPassUndocumentedEvidenceArguments() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                "tu registro de ejecución", false, true, false, (name, args) -> {
                    calls.incrementAndGet(); return new CognitiveTurn.Receipt("datos locales");
                });
        String bad = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"evidence.inspect\",\"arguments\":{\"scope\":\"both\",\"delete\":true}}}";
        CognitiveTurn.run((results,repair,left) -> salve.core.ModelResult.success(bad,0),
                tools, () -> false);
        assertEquals(0, calls.get());
    }

    @Test public void catalogNeverExecutesUntilCognitiveTurnAuthorizesCall() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                "investiga", false, true, false, (name, args) -> {
                    calls.incrementAndGet();
                    return new CognitiveTurn.Receipt("ok");
                });
        assertEquals(0, calls.get());
        assertTrue(tools.containsKey("web.search"));
        assertTrue(CognitivePrompt.limitTools(tools).size() <= tools.size());
        assertEquals(0, calls.get());
    }

    /** Regresión 2026-11-01: «memoria» y «busca» subían otras herramientas y el recorte dejaba fuera self.code. */
    @Test public void selfInspectionSurvivesTheCatalogLimitForBryan() {
        String bryan = salve.core.reports.SelfReportTest.BRYAN;
        for (int budget : new int[] {3000, 4000, 6000, 10500}) {
            Map<String, CognitiveTurn.Tool> offered = CognitivePrompt.limitTools(CognitivePrompt.prioritize(
                    CognitiveToolCatalog.build(bryan, false, true, false, NO_OP), bryan), budget);
            assertTrue("self.code con presupuesto " + budget, offered.containsKey(salve.core.mind.SelfCode.TOOL));
            assertTrue("report.save con presupuesto " + budget, offered.containsKey(salve.core.reports.SelfReport.TOOL));
        }
        for (int budget : new int[] {6000, 10500}) {
            assertTrue("self.read con presupuesto " + budget, CognitivePrompt.limitTools(CognitivePrompt.prioritize(
                    CognitiveToolCatalog.build(bryan, false, true, false, NO_OP), bryan), budget)
                    .containsKey(salve.core.mind.SelfSource.TOOL));
        }
        Map<String, CognitiveTurn.Tool> guest = CognitiveToolCatalog.build(bryan, false, false, false, NO_OP);
        assertFalse(guest.containsKey(salve.core.mind.SelfSource.TOOL));
        assertFalse(guest.containsKey(salve.core.mind.SelfCode.TOOL));
        assertFalse(guest.containsKey(salve.core.reports.SelfReport.TOOL));
        assertFalse(CognitiveToolCatalog.build("hola Salve", false, true, false, NO_OP)
                .containsKey(salve.core.reports.SelfReport.TOOL));
    }

    @Test public void pointerToolsNeedIntentAndAccessibility() {
        Map<String, CognitiveTurn.Tool> allowed = CognitiveToolCatalog.build(
                "toca donde pone Clásicos", false, true, true, NO_OP);
        assertTrue(allowed.containsKey("TOCAR"));
        assertTrue(CognitiveToolCatalog.build("haz clic en buscar", false, true, true, NO_OP).containsKey("TOCAR"));
        assertFalse(CognitiveToolCatalog.build("toca donde pone Clásicos",
                false, true, false, NO_OP).containsKey("TOCAR"));
        assertFalse(CognitiveToolCatalog.build("¿qué tal estás?", false, true, true, NO_OP).containsKey("TOCAR"));
    }

    @Test public void writeAcceptsAnOptionalFieldButNothingElse() {
        java.util.List<String> seen = new java.util.ArrayList<>();
        CognitiveToolCatalog.Dispatch record = (name, args) -> { seen.add(args.toString()); return new CognitiveTurn.Receipt("ok"); };
        Map<String, CognitiveTurn.Tool> allowed = CognitiveToolCatalog.build("escribe Ken-Y en el buscador",
                false, true, true, record);
        String[] replies = {
                "{\"texto\":\"Ken-Y\"}",
                "{\"texto\":\"Ken-Y\",\"campo\":\"buscador\"}",
                "{\"texto\":\"Ken-Y\",\"oculto\":\"x\"}"};
        for (String arguments : replies) {
            String reply = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"ESCRIBIR\",\"arguments\":" + arguments + "}}";
            CognitiveTurn.run((receipts, repair, left) -> salve.core.ModelResult.success(reply, 0), allowed, () -> false);
        }
        assertEquals(2, seen.size());
        assertTrue(seen.get(1).contains("buscador"));
        assertFalse(seen.toString().contains("oculto"));
    }

    private static final String GROUNDED_SCHEDULE =
            "2 trabajadores. J dura 6 minutos, K dura 4, L dura 2. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";

    private static String solverReply(String arguments) {
        return "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"SOLVE_CHALLENGE\",\"arguments\":" + arguments + "}}";
    }

    @Test public void groundedMalformedSolverEnvelopeIsRejectedBeforeDispatch() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                GROUNDED_SCHEDULE, false, true, false, (name, args) -> {
                    calls.incrementAndGet();
                    return CognitiveTurn.Receipt.handoff();
                });
        assertTrue(tools.containsKey("SOLVE_CHALLENGE"));
        for (String invalid : new String[]{"{}", "{\"challenge\":null}", "{\"challenge\":\"texto\"}",
                "{\"challenge\":{},\"extra\":true}"}) {
            CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, left) ->
                    salve.core.ModelResult.success(solverReply(invalid), 0), tools, () -> false, "SOLVE_CHALLENGE");
            assertEquals(0, calls.get());
            assertFalse(result.handedOff);
            assertTrue(result.rejectedBeforeDispatch("SOLVE_CHALLENGE"));
            assertFalse(result.rejectedBeforeDispatch("web.search"));
        }
    }

    @Test public void groundedSolverRuntimeFailureCannotBeMistakenForPreDispatchRejection() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(
                GROUNDED_SCHEDULE, false, true, false, (name, args) -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("unknown execution outcome");
                });
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, left) ->
                salve.core.ModelResult.success(solverReply("{\"challenge\":{}}"), 0),
                tools, () -> false, "SOLVE_CHALLENGE");
        assertEquals(1, calls.get());
        assertFalse(result.rejectedBeforeDispatch("SOLVE_CHALLENGE"));
    }

    @Test public void ambiguousMixedUnitsDoesNotOpenGroundedRecovery() {
        String mixed = "2 trabajadores. J dura 6 minutos, K dura 4 horas, L dura 2. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";
        assertNull(salve.core.autonomy.ParallelScheduleGrounding.interpret(mixed));
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(mixed, false, true, false,
                (name, args) -> { calls.incrementAndGet(); return CognitiveTurn.Receipt.handoff(); });
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, left) ->
                salve.core.ModelResult.success(solverReply("{}"), 0), tools, () -> false, "SOLVE_CHALLENGE");
        assertEquals(0, calls.get());
        assertFalse(result.rejectedBeforeDispatch("SOLVE_CHALLENGE"));
    }

    @Test public void validGroundedEnvelopeDispatchesOnceAndNeverRecoversAfterHandoff() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(GROUNDED_SCHEDULE, false, true, false,
                (name, args) -> { calls.incrementAndGet(); return CognitiveTurn.Receipt.handoff(); });
        JsonObject frame = salve.core.autonomy.ParallelScheduleGrounding.parse(GROUNDED_SCHEDULE);
        assertNotNull(frame);
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, left) ->
                salve.core.ModelResult.success(solverReply(
                        salve.core.autonomy.ParallelScheduleGrounding.challenge(frame).toString()), 0),
                tools, () -> false, "SOLVE_CHALLENGE");
        assertEquals(1, calls.get());
        assertTrue(result.handedOff);
        assertFalse(result.rejectedBeforeDispatch("SOLVE_CHALLENGE"));
    }

    @Test public void previousToolReceiptPreventsGroundedRecovery() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(GROUNDED_SCHEDULE, false, true, false,
                (name, args) -> { calls.incrementAndGet(); return new CognitiveTurn.Receipt("checked"); });
        // Prior authorized read-only evidence must still block recovery. A schedule question
        // no longer offers unrelated runtime telemetry.
        assertFalse(tools.containsKey("runtime.status"));
        assertTrue(tools.containsKey("memory.lookup"));
        String priorRead = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"memory.lookup\",\"arguments\":{\"query\":\"planificación\"}}}";
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, left) ->
                salve.core.ModelResult.success(receipts.size()==0 ? priorRead : solverReply("{}"), 0),
                tools, () -> false, "SOLVE_CHALLENGE");
        assertEquals(1, calls.get());
        assertEquals(2, result.receipts().size());
        assertFalse(result.rejectedBeforeDispatch("SOLVE_CHALLENGE"));
    }

    @Test public void explicitSyntheticPdfIsOfferedOnlyWithOwnerAccess() {
        String request = "Crea un informe PDF de prueba sobre tres figuras geometricas: circulo, triangulo y cuadrado. Usa solo esos datos de prueba, sin recuerdos personales.";
        assertTrue(CognitiveToolCatalog.build(request, false, true, false, NO_OP)
                .containsKey(salve.core.reports.SelfReport.TOOL));
        assertFalse(CognitiveToolCatalog.build(request, false, false, false, NO_OP)
                .containsKey(salve.core.reports.SelfReport.TOOL));
        assertFalse(CognitiveToolCatalog.build("No generes un PDF.", false, true, false, NO_OP)
                .containsKey(salve.core.reports.SelfReport.TOOL));
    }
}
