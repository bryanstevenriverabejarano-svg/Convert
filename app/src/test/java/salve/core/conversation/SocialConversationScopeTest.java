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

    @Test public void compoundRealCheckinsAreNotArbitraryActionRequests() {
        for (String input : new String[] {
                "Hola Salve, soy Nouclau. Queria hablar contigo un momento. Como estas?",
                "No me refiero al tablero. Te pregunto por ti, Salve. Como estas?",
                "Hola Salve. Ha sido un dia duro. Como estas?" })
            assertTrue(input, SocialConversationScope.social(input));
        for (String input : new String[] {
                "Hola Salve, abre WhatsApp. Como estas?",
                "Soy Nouclau. Busca en Internet el precio. Como estas?",
                "Hola. Que modelo usas? Como estas?",
                "No me refiero al tablero. Mueve el peon a e4. Como estas?",
                "Hola. Recuerdas nuestro proyecto? Como estas?",
                "Soy Nouclau. Queria hablar contigo un momento. Borra el historial.",
                "Soy Nouclau." })
            assertFalse(input, SocialConversationScope.social(input));
    }

    @Test public void politeCheckinsAndInvitationsStaySocialWithoutHidingOtherTasks() {
        for (String input : new String[]{"Gracias, Salve. Como estas hoy?",
                "Gracias por esa frase. Que tal estas?", "Estoy bien, gracias. Que te gustaria preguntarme hoy?",
                "Muchas gracias por tu respuesta. ¿Cómo te encuentras?", "Que me quieres preguntar ahora?"})
            assertTrue(input, SocialConversationScope.social(input));
        for (String input : new String[]{"Gracias por esa frase. Abre WhatsApp. Como estas?",
                "Gracias, Salve. Que modelo estas usando ahora mismo?",
                "Estoy bien, gracias. Recuerda lo que dije de Nuvarel. Como estas?",
                "Gracias por la foto y busca otra. Como estas?", "Gracias por abrir el historial. Como estas?",
                "Estoy bien, gracias. Que te gustaria preguntarme hoy y dibuja una estrella?",
                "Gracias por esa frase", "Estoy bien, gracias",
                "Traduce: Gracias, Salve. Como estas hoy?"})
            assertFalse(input, SocialConversationScope.social(input));
    }
    @Test public void nameContrastIsScopedWithoutWideningStoredIdentityOrTools() {
        for (String input : new String[]{"Y aparte del modelo, como te llamas en esta conversacion?",
                "Como quieres que te llame?", "Como puedo llamarte?"}) {
            assertTrue(input, SocialConversationScope.social(input));
            assertFalse(input, SocialConversationScope.diagnosticsRequested(input));
            assertFalse(input, salve.core.mind.Interlocutor.asksOwnName(input));
        }
        for (String input : new String[]{"Aparte del modelo, dime tu RAM y como te llamas",
                "Como quieres que te llame y muestra una foto", "Traduce: como quieres que te llame",
                "Recuerdas tu nombre", "Que modelo estas usando ahora mismo?"})
            assertFalse(input, SocialConversationScope.social(input));
    }
    @Test public void noSyntheticAnswerOrMemoryWrite() {
        assertFalse(SocialConversationScope.social(null));
        assertEquals("", SocialConversationScope.guide(null));
        assertEquals("", SocialConversationScope.guide("Dibuja un círculo azul"));
    }
}
