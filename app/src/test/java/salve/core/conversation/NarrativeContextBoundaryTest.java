package salve.core.conversation;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.nio.file.Files;
import java.io.File;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.Test;
import com.google.gson.Gson;

public class NarrativeContextBoundaryTest {
    private static StoryMode.State active() {
        StoryMode.State state = new StoryMode.State();
        assertEquals(StoryMode.Route.STORY, StoryMode.advance(state, "Juguemos una historia interactiva de un faro", 100));
        StoryMode.addBeat(state, "Silas te mira desde el faro. La luz naranja se debilita.");
        return state;
    }

    @Test public void realCapturedCorrectionsExitAndStayNormalWithoutDestroyingStory() {
        String[] cases = {"Salve", "Salve para", "¿Qué te pasa Salve??🤣🤣🤣", "Salve, detente",
            "Para por favor", "Volvamos a hablar normal", "No quiero una historia", "¿Quién eres?",
            "Salve, ¿qué sabes de mí?", "Salve, muéstrame una iguana", "Busca en internet una imagen"};
        long now = 200;
        for (String exit : cases) {
            StoryMode.State s = active();
            assertTrue(exit, StoryMode.fictionalTurn(s, exit, now)); // separate preflight remains conservative
            assertEquals(exit, StoryMode.Route.PAUSED, StoryMode.advance(s, exit, now));
            assertFalse(s.active);
            assertEquals(now,s.contextStartAt);
            assertEquals(1,s.beats.size());
            assertEquals(StoryMode.Route.NORMAL,StoryMode.advance(s,"Hola Salve, ¿cómo estás?", now+1));
            assertFalse(StoryMode.fictionalTurn(s,"Hola",now+2));
            assertEquals(StoryMode.Route.STORY,StoryMode.advance(s,"Continuemos la historia",now+3));
            assertTrue(s.beats.get(0).contains("Silas"));
        }
    }

    @Test public void standaloneArtAndQuestionsNeverActivateInteractiveSession() {
        String[] cases = {"Cuéntame una historia", "Inventa una historia", "Escribe un relato de dragones",
            "¿Qué es una historia interactiva?", "Explícame cómo funciona un juego de rol",
            "No quiero una historia interactiva", "No juguemos una historia interactiva",
            "Ayer jugamos a una historia", "Te dije que juguemos a una fantasía",
            "El papel dice «juguemos una historia interactiva»", "Juguemos ajedrez",
            "Juguemos con tres vasos", "Dibuja una manzana roja", "Hola Salve", "¿Quién soy?"};
        for (String text : cases) {
            StoryMode.State s = new StoryMode.State();
            assertFalse(text, StoryMode.startsStory(text));
            assertEquals(text,StoryMode.Route.NORMAL,StoryMode.advance(s,text,100));
            assertEquals(StoryMode.Route.NORMAL,StoryMode.advance(s,"¿Cómo estás?",101));
        }
    }

    @Test public void actualInteractiveContinuationWorksAndLegacyActiveIsSuspendedOnUpgrade() {
        StoryMode.State s = active();
        assertEquals(StoryMode.Route.STORY,StoryMode.advance(s,"Recalibro el núcleo",200));
        assertEquals(StoryMode.Route.STORY,StoryMode.advance(s,"Abro la puerta",201));
        assertEquals(StoryMode.Route.STORY,StoryMode.advance(s,"Soy Ana.",202));
        String old = "{\"active\":true,\"lastAt\":202,\"startedAt\":100,\"premise\":\"Faro\",\"beats\":[\"Silas\"]}";
        StoryMode.State restored = new Gson().fromJson(old, StoryMode.State.class);
        assertEquals(0,restored.scopeVersion);
        assertEquals(StoryMode.Route.PAUSED,StoryMode.advance(restored,"Salve",203));
        StoryMode.State reopened=new Gson().fromJson(new Gson().toJson(restored),StoryMode.State.class);
        assertFalse(reopened.active);
        assertEquals(203,reopened.contextStartAt);
        assertEquals(Collections.singletonList("Silas"),reopened.beats);
        assertEquals(StoryMode.Route.NORMAL,StoryMode.advance(reopened,"Hola",204));
        assertEquals(StoryMode.Route.STORY,StoryMode.advance(reopened,"continuemos la historia",205));
        assertEquals(StoryMode.Route.PAUSED,StoryMode.advance(reopened,"Hola",205+StoryMode.IDLE_MS+1));
    }

    @Test public void priorNarrativeIsAbsentFromPromptButCheckpointDataRemainsAfterRestart() throws Exception {
        File dir = Files.createTempDirectory("salve-context-test").toFile();
        File file = new File(dir,"recent.bin");
        ConversationSession s = new ConversationSession(new FileConversationStore(file));
        s.addUser("Juguemos una aventura interactiva",false);
        s.addAssistant("Silas te mira desde el faro y la tormenta se acerca.");
        long boundary=s.beginContext(System.currentTimeMillis());
        s.addUser("Salve para",false);
        s.addAssistant("Aquí estoy. He pausado la historia.");
        assertFalse(s.asPromptTranscript().contains("Silas"));
        FileConversationStore.awaitWrites();
        assertEquals(4,new FileConversationStore(file).load().size());
        ConversationSession reopened = new ConversationSession(new FileConversationStore(file));
        reopened.selectContext(boundary);
        assertEquals(2,reopened.snapshot().size());
        assertFalse(reopened.asPromptTranscript().contains("Silas"));
        assertTrue(reopened.asPromptTranscript().contains("Aquí estoy"));
    }

    @Test public void sameMillisecondCannotLeakIntoNextEpisodeAndFictionCannotSetRealLocation() {
        ConversationSession s = new ConversationSession(16, 8000, Clock.fixed(Instant.ofEpochMilli(1000),ZoneOffset.UTC));
        s.addUser("Estoy en Madrid",false);
        assertFalse(s.relevantLocationContext("¿Dónde estoy?").contains("Madrid"));
        s.addAssistant("Faro");
        assertEquals(1001,s.beginContext(1000));
        s.addUser("Hola");
        assertEquals(1,s.snapshot().size());
        assertEquals("Hola",s.snapshot().get(0).getContent());
    }

    @Test public void onlyUserRequestCanEnableCreativeContinuationNotAssistantPromise() {
        ChatMessage normal = new ChatMessage(ChatMessage.Role.USER,"¿Qué tal?",1);
        ChatMessage promise = new ChatMessage(ChatMessage.Role.ASSISTANT,"Aquí tienes uno corto:",2);
        ChatMessage creative = new ChatMessage(ChatMessage.Role.USER,"Cuéntame un cuento",1);
        ChatMessage nudge = new ChatMessage(ChatMessage.Role.USER,"dale",3);
        assertFalse(CreativeRequest.isCreativeTurn("dale",Arrays.asList(normal,promise,nudge)));
        assertTrue(CreativeRequest.isCreativeTurn("dale",Arrays.asList(creative,promise,nudge)));
        assertFalse(CreativeRequest.isCreativeTurn("¿Cómo estás?",Arrays.asList(creative,promise)));
        assertTrue(CreativeRequest.isCreativeTurn("Cuéntame una historia",Collections.emptyList()));
        assertFalse(CreativeRequest.isCreativeTurn("Dibuja una casa",Arrays.asList(creative,promise)));
    }
}
