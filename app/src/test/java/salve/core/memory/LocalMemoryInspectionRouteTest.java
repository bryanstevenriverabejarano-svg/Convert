package salve.core.memory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import org.junit.Test;
import salve.core.research.ResearchConversation;
import static org.junit.Assert.*;

/** Guard the actual Android entrypoints and preserve public research behavior. */
public class LocalMemoryInspectionRouteTest {
    private static String source(String name) throws Exception {
        Path path = Paths.get("src/main/java", name);
        if (!Files.exists(path)) path = Paths.get("app/src/main/java", name);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static String block(String text, String first, String next) {
        int a = text.indexOf(first), b = text.indexOf(next, a + first.length());
        assertTrue(first, a >= 0);
        assertTrue(next, b > a);
        return text.substring(a, b);
    }

    @Test public void observedRequestCannotBeRoutedToPublicResearchEvenInContinuation() {
        ResearchConversation research = new ResearchConversation();
        research.complete("precio de prueba", "resultado anterior");
        assertNull(ResearchConversation.requestTopic(LocalMemoryInspectionTest.OBSERVED));
        assertEquals(ResearchConversation.Kind.NONE,
                research.route(LocalMemoryInspectionTest.OBSERVED, Collections.emptyList()).kind);
        assertEquals(ResearchConversation.Kind.NONE,
                research.route("adelante", Collections.emptyList()).kind);
        assertEquals(ResearchConversation.Kind.SEARCH,
                research.route("Busca en internet la historia del cobre", Collections.emptyList()).kind);
    }

    @Test public void uiGuardPreventsRawCloudOutboxAndGraphBeforeGenericParser() throws Exception {
        String ui = source("salve/presentation/ui/MainActivity.java");
        String send = block(ui, "private void procesarMensajeUsuario(", "CICLO DE VIDA");
        String guarded = block(send, "if (salve.core.memory.LocalMemoryInspection.handles(limpio))", "// Keep the literal block");
        assertTrue(guarded.contains("motorConversacional.procesarEntrada(limpio, porVoz)"));
        assertTrue(guarded.contains("return;"));
        assertFalse(guarded.contains("guardarEventoNube"));
        assertFalse(guarded.contains("GrafoRecuerdos.generar"));
        assertFalse(guarded.contains("appendMessage(false, limpio)"));
        assertTrue(send.indexOf("LocalMemoryInspection.handles(limpio)") < send.indexOf("guardarEventoNube("));
    }

    @Test public void motorDispatchRechecksOwnerAndUsesOnlyLocalReadWithoutRecording() throws Exception {
        String motor = source("salve/core/MotorConversacional.java");
        String early = block(motor, "private void encolarEntradaConLectura(", "goalAutonomy.userActivity()");
        assertTrue(early.contains("literalMemoryEnvelope ? null : salve.core.memory.LocalMemoryInspection.parse(entrada)"));
        assertTrue(early.contains("ExplicitMemorySave.literalPayload(entrada)"));
        assertTrue(early.contains("encolarConsultaLocal(localMemory"));
        assertTrue(early.indexOf("LocalMemoryInspection.parse(entrada)") < early.indexOf("IsolatedReportDraft.handles"));
        String local = block(motor, "private void encolarConsultaLocal(", "/** Checked before UI cloud logging");
        assertTrue(local.contains("memoryVerificationStamp("));
        assertTrue(local.contains("LocalMemoryInspection.ownerReadStatus(identity,"));
         assertTrue(local.contains("StoryMode.fictionalTurn("));
        assertTrue(local.contains("storyState(), \"\", System.currentTimeMillis())"));
        assertFalse(local.contains("MemoryWritePolicy.nonFactualNarrative(entrada)"));
        assertTrue(local.contains("IdentityManager.get(context).session(),"));
        assertTrue(local.contains("IdentityManager.get(context).privateAccess()"));
        assertTrue(local.contains("if (cortexSeguridad.estaEnBloqueo())"));
        assertTrue(local.contains("VisualSemanticRecall.query(entrada) : request.topic"));
        assertTrue(local.contains("isPrivateBudgetInput(entrada) || isPrivateBudgetInput(topic)"));
        assertTrue(local.contains("vida.handles(entrada) || vida.handles(topic)"));
        assertTrue(local.indexOf("isPrivateBudgetInput(topic)") < local.indexOf("VisualSemanticDesk.retrieve("));
        assertTrue(local.indexOf("vida.handles(topic)") < local.indexOf("VisualSemanticDesk.retrieve("));
        assertTrue(local.contains("ownerGate.getAsBoolean() ? VisualSemanticDesk.retrieve(this,topic,stamp,ownerGate)"));
        assertTrue(local.contains("if (!ownerGate.getAsBoolean())result="));
        assertTrue(local.contains("memoria::recuperarContextoLocal"));
        assertTrue(local.contains("ConversationOutcomeEvidence.memory"));
        assertTrue(local.contains("SketchProtocol.literalText("));
        assertTrue(local.contains("MEMORIA_LOCAL_AUTORIZACION"));
        assertTrue(local.contains("AvatarMotionProtocol.parse(\"\"), false, true, true)"));
        assertFalse(local.contains("conversationSession.add"));
        assertFalse(local.contains("runCognitiveTurn"));
        assertFalse(local.contains("responderInvestigacionPublica"));
        assertFalse(local.contains("guardarRecuerdo"));
        assertFalse(local.contains("CloudSyncManager"));
        assertFalse(local.contains("SyncWorker"));
    }

    @Test public void actualLocalLookupUsesNoCloudOrModelProviders() throws Exception {
        String memory = source("salve/core/MemoriaEmocional.java");
        String local = block(memory, "ConversationMemoryGrounding.Result recuperarContextoLocal(", "/**\n     * Explicit, local-only diagnostic");
        assertTrue(local.contains("memoryWriteExecutor.awaitReady"));
        assertTrue(local.contains("new ConversationMemoryGrounding(recuerdoDao, null, null).retrieve(consulta, false)"));
        assertFalse(local.contains("CloudSyncManager"));
        assertFalse(local.contains("SyncWorker"));
        assertFalse(local.contains("setSemanticRecall"));
        assertFalse(local.contains("guardarRecuerdo"));
    }
}
