package salve.core.conversation;

import static org.junit.Assert.*;

import org.junit.Test;

public class TurnChecksTest {
    @Test public void saysBryansNameWhenHeAsksWhoHeIs() {
        assertNotNull(TurnChecks.problem("¿Y sabes quién soy yo?", "Claro, eres la persona con la que hablo cada día.", true));
        assertNull(TurnChecks.problem("¿Y sabes quién soy yo?", "Claro: eres Bryan, quien me creó.", true));
        assertNull("un invitado no es Bryan", TurnChecks.problem("¿sabes quién soy?", "No te conozco todavía.", false));
    }

    @Test public void aQuestionAboutHerGetsAnAnswerAboutHer() {
        assertNotNull(TurnChecks.problem("¿Qué intereses tienes?", "El arte, la ciencia y la música son temas fascinantes.", true));
        assertNull(TurnChecks.problem("¿Qué intereses tienes?", "Me encanta dibujar y estoy aprendiendo sobre las estrellas.", true));
        assertNotNull(TurnChecks.problem("Salve, ¿estás bien?", "¡Sí, gracias por preguntar! ¿Y tú?", true));
        assertNull("pedir ayuda no es preguntar por ella", TurnChecks.problem("¿Puedes explicarme la fotosíntesis?", "Las plantas usan la luz.", true));
    }

    @Test public void promisingIsNotDoing() {
        String real = "Es un placer ayudarte a descompasar esos conceptos. Analizaré cada uno por separado para ofrecerte una perspectiva clara.";
        assertTrue(TurnChecks.announcesOnly(real));
        assertNotNull(TurnChecks.problem("descompón libertad y lo de hundido", real, true));
        assertFalse(TurnChecks.announcesOnly("Voy a contarte un cuento: había una vez un zorro que quería volar."));
        assertEquals("a; b", TurnChecks.join("a", "b"));
        assertEquals("b", TurnChecks.join(null, "b"));
        assertNull(TurnChecks.join(null, null));
    }

    @Test public void checksLanguageAndOffTopicState() {
        String q = "salve pues hablarme en inglés";
        assertNotNull(TurnChecks.problem(q, "Claro, puedo hablarte en inglés.", true));
        assertNull(TurnChecks.problem(q, "Hello, how are you today?", true));
        assertFalse(LanguageGuard.requestsEnglish("¿Por qué me hablas en inglés?"));
        assertFalse(LanguageGuard.requestsEnglish("No me hables en inglés"));
        assertNotNull(TurnChecks.problem("Salve qué te gusta hacer",
                "Mi análisis de SYSTEM_STATE indica que tengo RAM disponible.", true));
    }

    @Test public void keepsSpeakerAndDistinguishesUserIdeasFromHypotheses() {
        String q = "¿Qué has descubierto sobre tus propias limitaciones?";
        assertTrue(TurnFocus.guide(q, null).contains("quién"));
        assertNotNull(TurnChecks.problem(q,"Tus propias limitaciones son desconocidas.",true));
        assertNotNull(TurnChecks.problem("Cuestiona mis ideas.","Si asumes que todo funciona...",true));
        assertTrue(TurnFocus.guide("Diseña un experimento", null).contains("mediciones"));
        assertEquals("",TurnFocus.guide("Hola", null));
    }

    @Test public void rechecksOnlyActualPairsAndDoesNotCopyDraftText() {
        String q = "¿Cuáles son tus errores recientes?";
        ChatMessage request = new ChatMessage(ChatMessage.Role.USER,"24*3",1);
        ChatMessage draft = new ChatMessage(ChatMessage.Role.ASSISTANT,"Son 77. Texto privado.",2);
        String guide = TurnFocus.guide(q,java.util.Arrays.asList(request,draft));
        assertTrue(guide.contains("72"));
        assertFalse(guide.contains("privado"));
        assertFalse(TurnFocus.guide(q,java.util.Arrays.asList(draft,request)).contains("72"));
    }

    @Test public void actualGuestAndUnknownHaveNoHardcodedCreatorCorrection() {
        salve.core.identity.SessionIdentity session = new salve.core.identity.SessionIdentity();
        session.onDeclaredName("Nouclau", "Bryan", java.util.Collections.emptyList(), 1000);
        salve.core.identity.TurnDispatchContext speaker = salve.core.identity.TurnDispatchContext.capture(session, "Bryan", 1001);
        assertNotNull(TurnChecks.problem("¿Cómo es la diferencia entre ambos mundos?",
                "Claro, Bryan, hay una diferencia.", speaker));
        assertNull(TurnChecks.problem("¿Cómo es la diferencia entre ambos mundos?",
                "Bryan usa un móvil, mientras un agente digital se ejecuta en sistemas.", speaker));
        assertNull(TurnChecks.problem("¿Sabes quién soy?", "Te presentaste como Nouclau.", speaker));
        assertNull(TurnChecks.problem("¿Sabes quién soy?", "No puedo confirmar quién escribe.",
                salve.core.identity.TurnDispatchContext.unknown("Bryan")));
    }
}
