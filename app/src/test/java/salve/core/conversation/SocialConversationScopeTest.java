package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class SocialConversationScopeTest {
    @Test public void actualCheckinsAndIdentityQuestionsStayConversational() {
        for (String input : new String[] {
                "Salve estás bien?", "¿Qué te pasa?", "¿Por qué dices eso?", "¿Quién eres?",
                "¿Sabes qué significa tu nombre?", "Antes nunca decías eso", "No sé qué te pasa",
                "Sólo quería verte, ha sido un día duro", "Cómo estás?", "¿Cómo te sientes?",
                "Buenas noches", "Oye Salve, ¿qué tal vas?" }) {
            assertTrue(input, SocialConversationScope.social(input));
            assertFalse(input, SocialConversationScope.diagnosticsRequested(input));
            assertTrue(SocialConversationScope.guide(input).contains("No recites estado interno"));
        }
    }

    @Test public void explicitTechnicalInspectionDoesNotBecomeSmallTalk() {
        for (String input : new String[] {
                "¿Cómo estás de RAM?", "¿Estás bien con el motor?", "¿Qué te pasa con el micrófono?",
                "¿Cuál es tu modelo activo?", "¿Cómo va el rendimiento del sistema?" }) {
            assertFalse(input, SocialConversationScope.social(input));
            assertTrue(input, SocialConversationScope.diagnosticsRequested(input));
            assertEquals("", SocialConversationScope.guide(input));
        }
    }

    @Test public void recallAndOtherUsefulTasksRetainTheExistingPipeline() {
        for (String input : new String[] {
                "¿Recuerdas qué significa tu nombre?", "Busca en tus recuerdos duraderos Nuvarel",
                "¿Qué me dijiste sobre la curiosidad?", "¿Quién eres y qué recuerdas de Bryan?",
                "¿Qué significa el nombre Alba?", "¿Qué te pasa si no hay internet?",
                "¿Cuánto es 4 por 7?", "¿Qué opinas del nuevo dibujo?" }) {
            assertFalse(input, SocialConversationScope.social(input));
            assertEquals("", SocialConversationScope.guide(input));
        }
    }

    @Test public void noSyntheticAnswerOrMemoryWrite() {
        assertFalse(SocialConversationScope.social(null));
        assertEquals("", SocialConversationScope.guide(null));
        assertEquals("", SocialConversationScope.guide("Dibuja un círculo azul"));
    }
}
