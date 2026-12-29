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
                "Como quieres que te llame?", "Como puedo llamarte?", "Que nombre prefieres que use contigo?",
                "¿Con qué nombre quieres que te llame?", "¿Cómo te gustaría que te llamara?"}) {
            assertTrue(input, SocialConversationScope.social(input));
            assertFalse(input, SocialConversationScope.diagnosticsRequested(input));
            assertFalse(input, salve.core.mind.Interlocutor.asksOwnName(input));
        }
        for (String input : new String[]{"Aparte del modelo, dime tu RAM y como te llamas",
                "Como quieres que te llame y muestra una foto", "Traduce: como quieres que te llame",
                "Recuerdas tu nombre", "Que modelo estas usando ahora mismo?",
                "Que nombre prefieres que use contigo y abre WhatsApp", "Que nombre prefieres que use conmigo?",
                "Que nombre prefieres que use contigo y recuerda mi nombre", "Que nombre te puse?"})
            assertFalse(input, SocialConversationScope.social(input));
    }
    @Test public void explicitHypotheticalChoiceUsesCurrentConversation() {
        for (String input : new String[]{
                "Imagina un domingo tranquilo. Te parece mejor pasear al amanecer o leer junto a una ventana?",
                "Imagina una tarde tranquila. ¿Te parece mejor pintar un paisaje o leer poesía?",
                "Si estuvieras escribiendo una historia sobre ese domingo, empezarias con el paseo o con la lectura?",
                "Si tuvieras que escoger entre una llegada y una despedida para el final de nuestro cuento, que escogerias?",
                "En nuestro cuento, cual de esas dos opciones elegirias y por que?",
                "Salve, si pudieras elegir entre leer un cuento o mirar las estrellas, ¿qué elegirías y por qué?"}) {
            assertTrue(input, SocialConversationScope.hypotheticalChoice(input));
            assertTrue(input, SocialConversationScope.social(input));
        }
        for (String input : new String[]{
                "Imagina un domingo tranquilo. Te parece mejor pasear al amanecer o leer junto a una ventana? Abre WhatsApp.",
                "Imagina una historia. Te parece mejor leer o busca en internet?",
                "Si pudieras elegir entre el motor NPU o CPU, que elegirias?",
                "Si tuvieras que escoger entre tus recuerdos y mi historial, que escogerias?",
                "Traduce: Si pudieras elegir entre leer o pintar, que elegirias?",
                "Si tuvieras que elegir entre dos medicamentos y una dosis distinta, que elegirias?",
                "Imagina un paciente. Te parece mejor una operacion o esperar?",
                "En nuestro cuento, cual de esas dos opciones elegirias y por que? Busca una foto.",
                "Que conviene mas comprar en lugar de alquilar?",
                "Si pudieras elegir entre leer o pintar, que elegirias? Dibuja una estrella.",
                "Si tuvieras que elegir entre salir o leer, que elegirias y luego llama a mi madre?"}) {
            assertFalse(input, SocialConversationScope.hypotheticalChoice(input));
            assertFalse(input, SocialConversationScope.social(input));
        }
    }

    @Test public void noSyntheticAnswerOrMemoryWrite() {
        assertFalse(SocialConversationScope.social(null));
        assertEquals("", SocialConversationScope.guide(null));
        assertEquals("", SocialConversationScope.guide("Dibuja un círculo azul"));
    }
    @Test public void clarifiedPersonalCheckinsUseSocialPathWithoutSuppressingOtherRequests() {
        for (String input : new String[] {
                "Me refiero a ti como estas??", "Me refería a ti, ¿cómo te encuentras hoy?",
                "Pero te pregunto por ti, ¿qué tal vas?", "Y cómo estás de verdad?",
                "Ya estás bien?", "Hablaba de ti. ¿Cómo te sientes ahora?",
                "Salve, quiero saber de ti, cómo estás?" }) {
            assertTrue(input, SocialConversationScope.social(input));
            assertFalse(input, SocialConversationScope.diagnosticsRequested(input));
        }
        for (String input : new String[] {
                "Me refiero a ti como estás de RAM?", "Quiero saber de ti: ¿qué recuerdos conservas?",
                "Me refiero a ti, cómo estás? Abre WhatsApp.",
                "Me refiero a ti, cómo estás y qué recuerdas de Bryan?",
                "Traduce: me refiero a ti cómo estás?",
                "Me refiero a ti: dibuja una estrella. ¿Cómo estás?",
                "Me refiero a ti, ¿cómo estás? Busca una fotografía de una iguana.",
                "Me refiero a ti, ¿cómo funciona tu motor?" }) {
            assertFalse(input, SocialConversationScope.social(input));
        }
    }
}
