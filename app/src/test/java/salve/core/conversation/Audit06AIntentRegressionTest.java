package salve.core.conversation;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import static org.junit.Assert.*;

public class Audit06AIntentRegressionTest {
    @Test public void rejectsRatherThanChoosesNegatedOption() {
        DialogueFocus.State s = new DialogueFocus.State();
        String q = "¿Prefieres frases básicas o gramática?";
        for (String message : new String[]{"no quiero gramática", "gramática no", "por favor evita gramática"}) {
            DialogueFocus.Reading reading = DialogueFocus.read(s, message, q, 1234);
            assertNotEquals(DialogueFocus.Kind.CHOOSE, reading.kind);
            assertEquals("", reading.choice);
        }
        assertEquals(DialogueFocus.Kind.CHOOSE, DialogueFocus.read(s, "gramática", q, 1234).kind);
        assertEquals(DialogueFocus.Kind.NONE, DialogueFocus.read(s, "sí", q, 1234).kind);
        assertEquals(DialogueFocus.Kind.NONE, DialogueFocus.read(s, "y", q, 1234).kind);
        assertEquals(DialogueFocus.Kind.NONE, DialogueFocus.read(s, "¿Qué es gramática?", q, 1234).kind);
        assertEquals(DialogueFocus.Kind.CHOOSE, DialogueFocus.read(s, "la segunda", q, 1234).kind);
    }

    @Test public void unrelatedTurnDoesNotExtendTaskAndExplicitChangeClearsIt() {
        DialogueFocus.State s = new DialogueFocus.State();
        DialogueFocus.observeUser(s, "Explícame fotosíntesis", 10);
        DialogueFocus.observeUser(s, "Qué tiempo hace mañana", 10 + DialogueFocus.TASK_IDLE_MS - 1);
        assertEquals("", DialogueFocus.read(s, "vale", null, 11 + DialogueFocus.TASK_IDLE_MS).task);
        DialogueFocus.observeUser(s, "Explícame física", 100);
        DialogueFocus.observeUser(s, "Explícame química", 105);
        assertEquals("Explícame química", s.task);
        DialogueFocus.observeUser(s, "cambiemos de tema", 110);
        assertEquals("", DialogueFocus.read(s, "vale", null, 111).task);
    }

    @Test public void quotedAndNegatedStoryCommandsDoNotActivate() {
        StoryMode.State state = new StoryMode.State();
        for (String text : new String[]{
                "No quiero jugar una historia", "¿Qué es un juego de rol?",
                "Ella dijo: juguemos a una historia", "La palabra «juguemos» es bonita"})
            assertFalse(StoryMode.enter(state, text, 1));
        assertTrue(StoryMode.enter(state, "Juguemos a una historia con un mundo donde no hay magia", 2));
        assertFalse(StoryMode.endsStory("Ella dijo «fin del juego»"));
        assertTrue(StoryMode.enter(state, "Camino hacia el bosque", 3));
        assertFalse(StoryMode.enter(state, "Fuera del juego, necesito hablar de compras", 4));
        assertFalse(state.active);
    }

    @Test public void restoredStoryIsBoundedAndClockRollbackClosesIt() {
        StoryMode.State state = new StoryMode.State();
        state.active = true; state.lastAt = 100;
        state.beats = new ArrayList<>();
        for (int i = 0; i < 15; i++) state.beats.add(String.join("", Collections.nCopies(300, "a")));
        state.beats.add(null);
        assertTrue(StoryMode.enter(state, "Miro el bosque", 101));
        assertTrue(state.beats.size() <= StoryMode.MAX_BEATS);
        assertTrue(state.beats.stream().allMatch(b -> b.length() <= 160));
        assertFalse(StoryMode.enter(state, "Miro el bosque", 99));
    }

    @Test public void negativeLanguageRequestIsNotConsentAndCodeIsNotProse() {
        String draft = "I am the assistant and I can answer you.";
        assertTrue(ReplyReviewer.review(draft, "No hables en inglés, responde en español", Collections.emptyList(), null, false).english);
        assertTrue(ReplyReviewer.review("Hello!", "Hola Salve", Collections.emptyList(), null, false).english);
        assertFalse(ReplyReviewer.review(draft, "Dímelo en inglés", Collections.emptyList(), null, false).english);
        assertFalse(ReplyReviewer.review("Hello!", "Tradúcelo al inglés", Collections.emptyList(), null, false).english);
        assertFalse(ReplyReviewer.review("Ejemplo: «I am the assistant and I can answer you».", "Dame un ejemplo", Collections.emptyList(), null, false).english);
        assertFalse(ReplyReviewer.review("Ejemplo:\n```text\nI am the assistant and I can answer you.\n```", "Dame código", Collections.emptyList(), null, false).english);
    }
}
