package salve.core.goals;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.agent.AgentRun;
import salve.core.agent.AgentExperience;
import salve.core.conversation.ChatMessage;
import java.util.Collections;
import java.util.Arrays;

public class IdeaJournalTest {
    private static class MemoryStore implements GoalAutonomy.Store {
        String data;
        boolean fail;
        public String read() { return data; }
        public void write(String json) throws Exception { if (fail) throw new Exception("write failed"); data = json; }
    }
    private static final String PROPOSAL = "Propongo un microexperimento visual, aún no realizado.";
    private static final String GOAL = "calcula 2+3";
    private static String save(IdeaJournal journal) throws Exception {
        String response = journal.saveLastProposal(Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT, PROPOSAL, 10)), 11);
        return response.split(" ")[1];
    }
    private static AgentRun verifiedRun() {
        AgentRun run = new AgentRun();
        run.id = "run-1";
        run.goal = GOAL;
        run.createdAt = 30; run.updatedAt = 40;
        run.status = "SUCCEEDED";
        run.answer = "5";
        AgentRun.Observation obs = new AgentRun.Observation("receipt-1", "math.compute", "SUCCESS", "RESULTADO_ARITMETICO=5");
        obs.fingerprint = AgentExperience.fingerprint("math.compute", GOAL);
        run.observations.add(obs); run.evidence.add(obs.id);
        run.goalVerification = "VERIFIED";
        run.verificationCriterion = "ARITHMETIC_EXACT";
        run.verificationEvidence = obs.id;
        run.verificationEvidenceIds.add(obs.id);
        return run;
    }
    @Test public void exactProposalRetainedAcrossRestartWithoutResultOrPersonalFact() throws Exception {
        MemoryStore store = new MemoryStore();
        IdeaJournal initial = new IdeaJournal(store);
        String id = save(initial);
        IdeaJournal reopened = new IdeaJournal(store);
        assertTrue(reopened.describe(id).contains(PROPOSAL));
        assertTrue(reopened.describe(id).contains("PROPOSED"));
        assertTrue(reopened.describe(id).contains("Sin resultado comprobado"));
        assertTrue(initial.saveLastProposal(Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT, PROPOSAL, 10)), 12).contains("ya"));
        assertTrue(reopened.plan(id, GOAL, 20).contains("no he ejecutado"));
        assertTrue(new IdeaJournal(store).describe(id).contains("PLANNED"));
        assertTrue(initial.plan(id, "otro objetivo", 21).contains("No he sustituido"));
    }
    @Test public void onlyExactLaterVerifiedReceiptCanPromote() throws Exception {
        MemoryStore store = new MemoryStore();
        IdeaJournal journal = new IdeaJournal(store);
        String id = save(journal);
        assertTrue(journal.linkVerified(id, verifiedRun(), 50).contains("no cambia"));
        journal.plan(id, GOAL, 20);
        AgentRun stale = verifiedRun(); stale.createdAt = 19;
        assertTrue(journal.linkVerified(id, stale, 50).contains("no cambia"));
        AgentRun wrong = verifiedRun(); wrong.goal = "calcula 2+4";
        assertTrue(journal.linkVerified(id, wrong, 50).contains("no cambia"));
        AgentRun fake = verifiedRun(); fake.observations.clear();
        assertTrue(journal.linkVerified(id, fake, 50).contains("no cambia"));
        AgentRun answerWrong = verifiedRun(); answerWrong.answer = "8";
        assertTrue(journal.linkVerified(id, answerWrong, 50).contains("no cambia"));
        assertTrue(journal.describe(id).contains("PLANNED"));
        assertTrue(journal.linkVerified(id, verifiedRun(), 50).contains("RESULTADO COMPROBADO"));
        assertTrue(new IdeaJournal(store).describe(id).contains("VERIFIED_RESULT"));
        assertTrue(new IdeaJournal(store).describe(id).contains("receipt-1"));
    }
    @Test public void userTextAndTruncatedDialogueAreNotAssistantProposals() throws Exception {
        MemoryStore store = new MemoryStore();
        IdeaJournal journal = new IdeaJournal(store);
        assertTrue(journal.saveLastProposal(Collections.singletonList(new ChatMessage(ChatMessage.Role.USER, PROPOSAL, 10)), 11).contains("No puedo"));
        assertTrue(journal.saveLastProposal(Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT, "[Contenido truncado por el límite de contexto]", 10)), 11).contains("No puedo"));
        assertNull(store.data);
    }
    @Test public void failedOrCorruptStoreNeverReplacesPreviousData() throws Exception {
        MemoryStore store = new MemoryStore();
        IdeaJournal journal = new IdeaJournal(store);
        String id = save(journal), original = store.data;
        store.fail = true;
        assertThrows(Exception.class, () -> journal.plan(id, GOAL, 20));
        assertEquals(original, store.data);
        store.fail = false; store.data = "{not valid";
        assertThrows(Exception.class, () -> journal.saveLastProposal(Arrays.asList(new ChatMessage(ChatMessage.Role.ASSISTANT, PROPOSAL, 10)), 11));
        assertEquals("{not valid", store.data);
    }
    @Test public void approvalIsAnExplicitCommandWithExactGoal() {
        assertNull(IdeaCommand.parse("Me parece una idea genial"));
        assertNull(IdeaCommand.parse("Imagina que guarda esta idea"));
        assertEquals(IdeaCommand.Action.SAVE_LAST, IdeaCommand.parse("guarda esta idea").action);
        assertEquals(GOAL, IdeaCommand.parse("planifica idea 12345678: " + GOAL).argument);
        assertEquals(IdeaCommand.Action.LINK_RESULT, IdeaCommand.parse("verifica idea 12345678 con plan 87654321").action);
    }

    @Test public void guestFictionAndLateAuthenticationCannotAuthorizeNotebook() {
        salve.core.identity.SessionIdentity identity = new salve.core.identity.SessionIdentity();
        assertFalse(IdeaCommand.authorized(identity, 0, false, 1000));
        identity.onBiometricSuccess(1000);
        long stamp = identity.memoryVerificationStamp(1001);
        assertFalse(IdeaCommand.authorized(identity, 0, false, 1001));
        assertFalse(IdeaCommand.authorized(identity, stamp, true, 1001));
        assertTrue(IdeaCommand.authorized(identity, stamp, false, 1001));
        identity.onDeclaredName("Invitado", "Creador", Collections.emptyList(), 1002);
        assertFalse(IdeaCommand.authorized(identity, stamp, false, 1003));
    }

    @Test public void naturalEarlierProjectQueryDoesNotUseUnrelatedConversation() throws Exception {
        String q = "Que proyecto creativo propusiste hace unos minutos y que faltaba decidir? Dos frases.";
        IdeaCommand command = IdeaCommand.parse(q);
        assertNotNull(command);
        assertEquals(IdeaCommand.Action.RECALL_EARLIER, command.action);
        assertTrue(command.readOnly());
        MemoryStore store = new MemoryStore();
        IdeaJournal journal = new IdeaJournal(store);
        assertTrue(journal.recallEarlierProposal().contains("No tengo un proyecto guardado"));
        assertNull(store.data);
        String id = save(journal);
        String persisted = store.data;
        // A later compass discussion is outside the typed notebook; no dialogue is passed to recall.
        assertNull(IdeaCommand.parse("¿Qué es una brújula y cómo se usa?"));
        String answer = new IdeaJournal(store).recallEarlierProposal();
        assertTrue(answer.contains(PROPOSAL));
        assertTrue(answer.contains(id));
        assertTrue(answer.contains("falta confirmar el plan"));
        assertFalse(answer.contains("brújula"));
        assertEquals(persisted, store.data);
        journal.plan(id, GOAL, 20);
        assertTrue(journal.recallEarlierProposal().contains("falta un resultado independientemente comprobado"));
        journal.linkVerified(id, verifiedRun(), 50);
        assertTrue(journal.recallEarlierProposal().contains("no para toda la propuesta"));
    }

    @Test public void multipleSavedIdeasRequireSelectionAndReadOnlyDoesNotRewrite() throws Exception {
        MemoryStore store = new MemoryStore();
        IdeaJournal journal = new IdeaJournal(store);
        String first = save(journal);
        String second = journal.saveLastProposal(Collections.singletonList(new ChatMessage(
                ChatMessage.Role.ASSISTANT, "Estudiar la luz de una linterna.", 12)), 13).split(" ")[1];
        String persisted = store.data;
        String answer = journal.recallEarlierProposal();
        assertTrue(answer.contains("varias propuestas"));
        assertTrue(answer.contains(first));
        assertTrue(answer.contains(second));
        assertEquals(persisted, store.data);
    }

    @Test public void naturalRecallRequiresExplicitEarlierSelfProposedProject() {
        assertTrue(IdeaCommand.parse("¿Cuál era el proyecto que me propusiste antes?").readOnly());
        assertTrue(IdeaCommand.parse("¿Recuerdas tu propuesta de hace un rato?").readOnly());
        assertNull(IdeaCommand.parse("¿Qué proyecto debería hacer ahora?"));
        assertNull(IdeaCommand.parse("¿Qué idea tenía Bryan antes?"));
        assertNull(IdeaCommand.parse("Imagina una historia ficticia sobre un proyecto que propusiste antes."));
        assertNull(IdeaCommand.parse("Cuéntame una historia sobre tu propuesta."));
    }
}
