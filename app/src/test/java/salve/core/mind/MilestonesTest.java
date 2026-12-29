package salve.core.mind;

import static org.junit.Assert.*;
import org.junit.Test;

public class MilestonesTest {
    static final class Mem implements SelfModelJournal.Store {
        String json;
        @Override public String read() { return json; }
        @Override public void write(String j) { json = j; }
    }
    private static final String SCENE = "reloj 10 8 45 40+tijeras 40 30 70 75+libro 5 20 95 95";

    @Test public void theFirstSceneDrawingIsRememberedAsTheFirst() {
        Mem store = new Mem();
        Milestones m = new Milestones(store, () -> 1_792_000_000_000L);
        Milestones.Milestone first = m.saveDrawing("reloj, tijeras, cinta y un libro", SCENE, "es el mejor dibujo que has hecho");
        assertEquals("mi primer dibujo de una escena real, hecho a partir de una foto", first.note);
        assertSame("guardarlo dos veces no lo duplica", first, m.saveDrawing("x", SCENE, "otra vez"));
        Milestones.Milestone second = m.saveDrawing("una taza y una mesa", "taza 60 50 70 66+mesa 5 62 98 99", "");
        assertEquals("un dibujo de una escena real", second.note);
        assertEquals("mi primer dibujo guardado", m.saveDrawing("casa", "casa+luna", "").note);
        // Sobrevive a reiniciar la app.
        Milestones again = new Milestones(store, () -> 2L);
        assertEquals(3, again.all().size());
        assertEquals(SCENE, again.findDrawing("enséñame tu primer dibujo de escena").sceneKey);
        assertEquals("casa+luna", again.findDrawing("muéstrame tu dibujo de la casa").sceneKey);
        String prompt = again.forPrompt(3);
        assertTrue(prompt, prompt.contains("MIS_HITOS") && prompt.contains("mi primer dibujo de una escena real") && prompt.contains("el mejor dibujo"));
        assertTrue(Milestones.confirmation(first).contains("enséñame mi primer dibujo de una escena"));
    }

    @Test public void phrases() {
        assertTrue(Milestones.asksToSaveDrawing("Guarda este dibujo, es importante"));
        assertTrue(Milestones.asksToSaveDrawing("guárdalo que es especial"));
        assertTrue(Milestones.asksToSaveDrawing("Este dibujo es muy importante"));
        assertFalse(Milestones.asksToSaveDrawing("guarda esta foto"));
        assertFalse(Milestones.asksToSaveDrawing("dibuja un gato"));
        assertTrue(Milestones.asksToShowDrawing("Enséñame tu primer dibujo"));
        assertTrue(Milestones.asksToShowDrawing("muéstrame tus dibujos guardados"));
        assertTrue(Milestones.asksToShowDrawing("¿Cuáles son tus hitos?"));
        assertFalse(Milestones.asksToShowDrawing("enséñame a dibujar"));
    }
    @Test public void actualArchivedVersionsDoNotReplaceLegacyOrSameTitleVersions() {
        Mem store = new Mem();
        Milestones m = new Milestones(store, () -> 1000L);
        Milestones.Milestone legacy = m.saveDrawing("concepto de salve", "conceptodesalve", "antiguo");
        String first = "savedv1" + new String(new char[64]).replace('\0', 'a');
        String second = "savedv1" + new String(new char[64]).replace('\0', 'b');
        assertTrue(m.saveArchivedDrawing("concepto de salve", "conceptodesalve", first, "guardar").created);
        assertFalse(m.saveArchivedDrawing("concepto de salve", "conceptodesalve", first, "guardar").created);
        assertTrue(m.saveArchivedDrawing("concepto de salve", "conceptodesalve", second, "otra versión").created);
        assertEquals(3, m.all().size());
        assertNull(legacy.archiveKey);
        Milestones reopened = new Milestones(store, () -> 2000L);
        assertNull(reopened.all().get(0).archiveKey);
        assertEquals(first, reopened.all().get(1).archiveKey);
        assertEquals(second, reopened.findDrawing("enséñame ese dibujo").archiveKey);
        assertTrue(Milestones.asksToShowDrawing("enséñame ese dibujo"));
        assertTrue(reopened.forPrompt(3).contains("sin versión exacta acreditada"));
    }

    @Test public void failedMilestoneWriteNeverClaimsOrChangesHistory() {
        SelfModelJournal.Store unavailable = new SelfModelJournal.Store() {
            @Override public String read() { return null; }
            @Override public void write(String json) throws Exception { throw new java.io.IOException("no space"); }
        };
        Milestones m = new Milestones(unavailable, () -> 1000L);
        String key = "savedv1" + new String(new char[64]).replace('\0', 'a');
        assertNull(m.saveArchivedDrawing("dibujo", "conceptodesalve", key, "guardar"));
        assertTrue(m.all().isEmpty());
    }

    @Test public void corruptLegacyHistoryIsPreservedRatherThanReplaced() {
        Mem store = new Mem();
        store.json = "invalid";
        Milestones m = new Milestones(store, () -> 1000L);
        String key = "savedv1" + new String(new char[64]).replace('\0', 'a');
        assertNull(m.saveArchivedDrawing("dibujo", "conceptodesalve", key, "guardar"));
        assertEquals("invalid", store.json);
    }


    @Test public void epistemicRecallAndThirdPersonCannotRequestAnArchive() {
        String actual = "Un recuerdo falso puede repetirse muchas veces. Si Oria recuerda siempre la misma puerta azul, eso prueba que existio? Que evidencia independiente buscarias? Dos frases.";
        assertFalse(Milestones.asksToSaveDrawing(actual));
        assertFalse(Milestones.asksToSaveDrawing("Si una persona recuerda siempre eso, ¿es una prueba?"));
        assertFalse(Milestones.asksToSaveDrawing("Oria recuerda este dibujo como importante."));
        assertFalse(Milestones.asksToSaveDrawing("¿Recuerda siempre ese dibujo?"));
        assertFalse(Milestones.asksToSaveDrawing("¿Puedes recordar eso? ¿Es suficiente evidencia?"));
        assertFalse(Milestones.asksToSaveDrawing("Recuerda que eso no demuestra la verdad."));
        assertFalse(Milestones.asksToSaveDrawing("«Guarda este dibujo», dijo la protagonista."));
        assertFalse(Milestones.asksToSaveDrawing("Si este dibujo es importante, podríamos hablar de él."));
        assertFalse(Milestones.asksToSaveDrawing("¿Este dibujo es importante?"));
    }

    @Test public void explicitCurrentDrawingSaveRequestsStillWork() {
        assertTrue(Milestones.asksToSaveDrawing("Salve, por favor, guarda este dibujo."));
        assertTrue(Milestones.asksToSaveDrawing("Recuerda siempre este dibujo, es especial."));
        assertTrue(Milestones.asksToSaveDrawing("Guarda el último dibujo."));
        assertTrue(Milestones.asksToSaveDrawing("Guárdalo como hito."));
        assertTrue(Milestones.asksToSaveDrawing("Este dibujo es muy importante"));
        assertTrue(Milestones.asksToSaveDrawing("¿Puedes guardar este dibujo?"));
        assertTrue(Milestones.asksToSaveDrawing("Guarda este dibujo, ¿vale?"));
        assertFalse(Milestones.asksToSaveDrawing("¿Puedes guardar esta foto?"));
    }
    @Test public void bareDrawingReferenceNeedsActualAdjacentDisplay() {
        assertTrue(Milestones.deicticDrawingDisplay("Muéstrame ese dibujo."));
        assertTrue(Milestones.deicticDrawingDisplay("Salve, enséñame este dibujo por favor"));
        assertFalse(Milestones.deicticDrawingDisplay("muéstrame ese dibujo guardado"));
        assertFalse(Milestones.deicticDrawingDisplay("Muéstrame ese dibujo y guárdalo"));
        assertFalse(Milestones.deicticDrawingDisplay("«Muéstrame ese dibujo»"));
        assertTrue(Milestones.asksToShowDrawing("muéstrame ese dibujo guardado"));
        salve.core.conversation.ChatMessage reply = new salve.core.conversation.ChatMessage(
                salve.core.conversation.ChatMessage.Role.ASSISTANT, "Aquí está. [dibujo mostrado: una luna]", 1010);
        assertTrue(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(reply), "una luna", 1000, 1100));
        assertFalse(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(reply), "otro dibujo", 1000, 1100));
        assertFalse(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(reply), "una luna", 1100, 1200));
        assertFalse(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(reply), "una luna", 1000, 400000));
        assertFalse(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(reply,
                new salve.core.conversation.ChatMessage(salve.core.conversation.ChatMessage.Role.ASSISTANT, "Otra conversación", 1020)), "una luna", 1000, 1100));
        assertFalse(Milestones.adjacentDrawingDisplay(java.util.Arrays.asList(
                new salve.core.conversation.ChatMessage(salve.core.conversation.ChatMessage.Role.USER, "[dibujo mostrado: una luna]", 1010)), "una luna", 1000, 1100));
    }
}
