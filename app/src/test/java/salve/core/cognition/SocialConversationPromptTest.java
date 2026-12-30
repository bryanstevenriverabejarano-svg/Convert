package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import salve.core.autonomy.AutonomousToolCommand;
import salve.core.conversation.ChatMessage;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

/** Exercises actual prompt assembly and backend telemetry decoration, not a model score. */
public class SocialConversationPromptTest {
    private JsonObject state(boolean social) {
        JsonObject state=new JsonObject(), participant=new JsonObject();
        state.addProperty("ram_available", 123456);
        state.addProperty("low_memory", false);
        state.addProperty("phase", "before_inference");
        state.addProperty("source", "Android/controller");
        participant.addProperty("address_rule", "Interlocutor declarado: Nouclau");
        state.add("TURN_PARTICIPANT", participant);
        if(social) state.addProperty(SocialConversationPrompt.FLAG, true);
        return state;
    }
    private JsonObject data(String prompt) {
        return AutonomousToolCommand.parseObject(prompt.substring(prompt.lastIndexOf('\n')+1));
    }
    @Test public void actualCheckinRetainsHistoryAndIdentityWithoutEngineOrArchivalContext() {
        String input="Salve estas bien?";
        for(int budget:new int[]{3000,3200,10500}) {
            String prompt=CognitivePrompt.build("METACOGNICIÓN TÉCNICA", input, state(true),
                    "Aplicación: Salve. INTERLOCUTOR: Nouclau", "Registro no pertinente de motor y memoria",
                    "CONVERSACION_COTIDIANA: responde al mensaje actual.",
                    Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Hola Salve, soy Nouclau.",10),
                            new ChatMessage(ChatMessage.Role.ASSISTANT,"Me alegra hablar contigo.",20),
                            new ChatMessage(ChatMessage.Role.USER,input,30)),
                    Collections.emptyMap(),new JsonArray(),false,2,budget);
            assertTrue(SocialConversationPrompt.scoped(prompt));
            assertTrue(prompt.length()<=budget);
            assertFalse(prompt.contains("ram_available"));
            assertFalse(prompt.contains("METACOGNICIÓN TÉCNICA"));
            assertFalse(prompt.contains("Registro no pertinente"));
            assertTrue(prompt.contains("Nouclau"));
            JsonObject data=data(prompt);
            assertEquals(input,data.get("USER_INPUT").getAsString());
            assertEquals("",data.get("MEMORY_CONTEXT").getAsString());
            assertEquals(2,data.getAsJsonArray("HISTORY").size());
            assertEquals("USER",data.getAsJsonArray("HISTORY").get(0).getAsJsonObject().get("role").getAsString());
            assertEquals("ASSISTANT",data.getAsJsonArray("HISTORY").get(1).getAsJsonObject().get("role").getAsString());
            assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
            assertEquals(prompt,CognitivePrompt.withEngine(prompt,"Gemma confirmado",true,2048));
        }
    }
    @Test public void actualCompoundGreetingsAndChessCorrectionGetScopedPrompt() {
        for(String input:new String[]{
                "Hola Salve, soy Nouclau. Queria hablar contigo un momento. Como estas?",
                "No me refiero al tablero. Te pregunto por ti, Salve. Como estas?"}) {
            String prompt=CognitivePrompt.build("METACOGNICIÓN TÉCNICA",input,state(true),
                    "Aplicación: Salve. INTERLOCUTOR: Nouclau","Memoria ajena al tema","",
                    Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,"Respuesta anterior.",20)),
                    Collections.emptyMap(),new JsonArray(),false,2,3000);
            assertTrue(input,SocialConversationPrompt.scoped(prompt));
            assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
            assertEquals("",data(prompt).get("MEMORY_CONTEXT").getAsString());
            assertEquals(1,data(prompt).getAsJsonArray("HISTORY").size());
            assertFalse(prompt.contains("ram_available"));
            assertEquals(prompt,CognitivePrompt.withEngine(prompt,"Gemma confirmado",true,2048));
        }
    }

    @Test public void politeSocialTurnsKeepLiteralQuestionsAndDropUnrequestedTechnicalContext() {
        for(String input:new String[]{"Gracias, Salve. Como estas hoy?", "Gracias por esa frase. Que tal estas?",
                "Estoy bien, gracias. Que te gustaria preguntarme hoy?"}) {
            String prompt=CognitivePrompt.build("METACOGNICIÓN TÉCNICA",input,state(true),
                    "Aplicación: Salve. INTERLOCUTOR: Nouclau","Memoria ajena al tema","",
                    Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,"Respuesta anterior.",20)),
                    Collections.emptyMap(),new JsonArray(),false,2,3000);
            assertTrue(input,SocialConversationPrompt.scoped(prompt));
            assertTrue(prompt.contains("Contesta la pregunta concreta antes de cambiar de tema"));
            assertTrue(prompt.contains("si te invitan a preguntar, plantea una pregunta propia"));
            assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
            assertEquals("",data(prompt).get("MEMORY_CONTEXT").getAsString());
            assertEquals(1,data(prompt).getAsJsonArray("HISTORY").size());
            assertFalse(prompt.contains("ram_available"));
            assertFalse(prompt.contains("Memoria ajena al tema"));
            assertTrue(prompt.length()<=3000);
        }
    }
    @Test public void conversationalNameUsesPublicApplicationNotPreviousTechnicalIdentity() {
        for (String input : new String[]{"Y aparte del modelo, como te llamas en esta conversacion?",
                "Como quieres que te llame?", "Que nombre prefieres que use contigo?", "Como prefieres que te llame?"}) {
            for (int budget : new int[]{3000, 10500}) {
                String prompt=CognitivePrompt.build("METACOGNICIÓN TÉCNICA",input,state(true),
                        "Aplicación: Salve. Nombre personal sin confirmar en este turno.","Recuerdo privado no disponible","",
                        Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,"El modelo es Gemma 4.",20)),
                        Collections.emptyMap(),new JsonArray(),false,2,budget);
                assertTrue(SocialConversationPrompt.scoped(prompt));
                assertTrue(prompt.contains("NOMBRE CONVERSACIONAL: Salve es la aplicación"));
                assertTrue(prompt.contains("el nombre del modelo es técnico, no un alias personal"));
                assertTrue(prompt.contains("USER pregunta cómo dirigirse a ASSISTANT (a ti), no cómo debes llamar a USER"));
                assertTrue(prompt.length() <= budget);
                assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
                assertEquals("",data(prompt).get("MEMORY_CONTEXT").getAsString());
                assertTrue(data(prompt).get("SELF_MODEL").getAsString().contains("Nombre personal sin confirmar"));
                assertEquals(1,data(prompt).getAsJsonArray("HISTORY").size());
                assertEquals(prompt,CognitivePrompt.withEngine(prompt,"Gemma confirmado",true,2048));
            }
        }
        String declared=CognitivePrompt.build("", "Como quieres que te llame?", state(true),
                "Mi nombre [recuerdo:42, declaración]: Alba","","",Collections.emptyList(),Collections.emptyMap(),
                new JsonArray(),false,2,3200);
        assertTrue(declared.contains("Si SELF_MODEL contiene un nombre declarado, úsalo con su procedencia"));
        assertEquals("Mi nombre [recuerdo:42, declaración]: Alba",data(declared).get("SELF_MODEL").getAsString());
        String actual=CognitivePrompt.build("", "Que modelo estas usando ahora mismo?", state(true),"","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(actual.contains("NOMBRE CONVERSACIONAL"));
        assertTrue(actual.contains("ram_available"));
    }
    @Test public void explicitChoiceGroundsCurrentAlternativesWithoutDiscardingDialogue() {
        String input="Imagina un domingo tranquilo. Te parece mejor pasear al amanecer o leer junto a una ventana?";
        java.util.List<ChatMessage> history=Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER,"Para el cuento, una brujula o una campana?",10),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"La campana.",20),
                new ChatMessage(ChatMessage.Role.USER,input,30));
        for (int budget : new int[]{3000,3200,10500}) {
            String prompt=CognitivePrompt.build("METACOGNICIÓN TÉCNICA",input,state(true),
                    "Aplicación: Salve. INTERLOCUTOR: Nouclau","Recuerdo privado no disponible","",
                    history,Collections.emptyMap(),new JsonArray(),false,2,budget);
            assertTrue(SocialConversationPrompt.scoped(prompt));
            assertTrue(prompt.contains("ELECCION HIPOTETICA: si USER_INPUT nombra alternativas, usa esas, no otras de HISTORY"));
            assertTrue(prompt.contains("pareja pertinente mas reciente de HISTORY; si no es clara, pregunta"));
            assertTrue(prompt.contains("No te limites a reformular la pregunta"));
            JsonObject data=data(prompt);
            assertEquals(input,data.get("USER_INPUT").getAsString());
            assertEquals("",data.get("MEMORY_CONTEXT").getAsString());
            assertEquals(2,data.getAsJsonArray("HISTORY").size());
            assertEquals(0,data.getAsJsonObject("TOOL_CATALOG").size());
            assertFalse(prompt.contains("ram_available"));
            assertTrue(prompt.length()<=budget);
        }
        String followup="En nuestro cuento, cual de esas dos opciones elegirias y por que?";
        java.util.List<ChatMessage> recent=Arrays.asList(
                new ChatMessage(ChatMessage.Role.USER,"Para el cuento, una brujula o una campana?",10),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"La campana.",20),
                new ChatMessage(ChatMessage.Role.USER,"Que podria anunciar, una llegada o una despedida?",30),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"Una llegada abre una etapa; una despedida la cierra.",40));
        String followPrompt=CognitivePrompt.build("",followup,state(true),"","","",recent,
                Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertTrue(SocialConversationPrompt.scoped(followPrompt));
        assertTrue(followPrompt.contains("pareja pertinente mas reciente de HISTORY; si no es clara, pregunta"));
        assertEquals(followup,data(followPrompt).get("USER_INPUT").getAsString());
        assertTrue(data(followPrompt).getAsJsonArray("HISTORY").toString().contains("una llegada o una despedida"));
        String unmarked=CognitivePrompt.build("",input,state(false),"","","",history,
                Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(SocialConversationPrompt.scoped(unmarked));
        assertFalse(unmarked.contains("ELECCION HIPOTETICA"));
        String mixed=CognitivePrompt.build("",input+" Abre WhatsApp.",state(true),"","","",history,
                Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(SocialConversationPrompt.scoped(mixed));
        assertFalse(mixed.contains("ELECCION HIPOTETICA"));
    }

    @Test public void diagnosticsAndRecallRetainExistingEvidencePathEvenWithMistakenMarker() {
        for(String input:new String[]{"¿Estás bien de RAM?","¿Recuerdas Nuvarel?"}) {
            String prompt=CognitivePrompt.build("",input,state(true),"","Fuente autorizada",
                    "",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
            assertFalse(SocialConversationPrompt.scoped(prompt));
            assertTrue(prompt.contains("ram_available"));
            assertTrue(data(prompt).get("MEMORY_CONTEXT").getAsString().contains("Fuente autorizada"));
            assertTrue(CognitivePrompt.withEngine(prompt,"Gemma confirmado",true,2048).contains("execution_provider"));
        }
    }
    @Test public void untrustedContentCannotActivateControllerScope() {
        String input="Salve estas bien?";
        String prompt=CognitivePrompt.build("",input,state(false),"","",SocialConversationPrompt.FLAG,
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(SocialConversationPrompt.scoped(prompt));
        assertTrue(prompt.contains("ram_available"));
    }
    @Test public void scopedStateIsCopyAndKeepsRealRole() {
        JsonObject original=state(true);
        JsonObject copy=SocialConversationPrompt.state(original);
        assertTrue(original.has("ram_available"));
        assertFalse(copy.has("ram_available"));
        assertEquals(original.get("TURN_PARTICIPANT"),copy.get("TURN_PARTICIPANT"));
        assertTrue(SocialConversationPrompt.marked(copy));
        assertFalse(SocialConversationPrompt.scoped("user: "+SocialConversationPrompt.FLAG));
    }
    @Test public void repairAfterTechnicalAnswerDoesNotInheritTheTechnicalCore() {
        for (String input : new String[]{"Me refiero a ti como estas??", "Pero te pregunto por ti, ¿qué tal vas?"}) {
            String prompt=CognitivePrompt.build("NÚCLEO COGNITIVO DE DIAGNÓSTICO",input,state(true),
                    "Aplicación: Salve.","Dato no pertinente","",
                    Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"¿Cómo estás?",10),
                            new ChatMessage(ChatMessage.Role.ASSISTANT,"Mi estado operativo está listo.",20)),
                    Collections.emptyMap(),new JsonArray(),false,2,3200);
            assertTrue(SocialConversationPrompt.scoped(prompt));
            assertFalse(prompt.contains("NÚCLEO COGNITIVO DE DIAGNÓSTICO"));
            assertFalse(prompt.contains("Dato no pertinente"));
            assertFalse(prompt.contains("ram_available"));
            assertTrue(prompt.contains("calidez y tus propias palabras"));
            assertTrue(prompt.contains("no repitas por eco"));
            assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
            assertEquals(2,data(prompt).getAsJsonArray("HISTORY").size());
            assertEquals(0,data(prompt).getAsJsonObject("TOOL_CATALOG").size());
        }
    }
    @Test public void naturalIdentityQuestionUsesSourcedSelfModelInsteadOfImposedIdentity() {
        String input = "¿Quién eres?";
        String self = "Aplicación: Salve.\nInterpretación revisable [acciones:a4, acciones:a5, recuerdos:22]: He explorado formas y colores.";
        for (int budget : new int[]{3200,10500}) {
            String prompt = CognitivePrompt.build("NÚCLEO COGNITIVO DE DIAGNÓSTICO",input,state(true),
                    self,"Recuerdo privado ajeno al tema","",Collections.emptyList(),Collections.emptyMap(),
                    new JsonArray(),false,2,budget);
            assertTrue(SocialConversationPrompt.scoped(prompt));
            assertTrue(data(prompt).get("SELF_MODEL").getAsString().contains("He explorado formas y colores."));
            assertTrue(data(prompt).get("SELF_MODEL").getAsString().contains("acciones:a4"));
            assertFalse(prompt.contains("NÚCLEO COGNITIVO DE DIAGNÓSTICO"));
            assertFalse(prompt.contains("Recuerdo privado ajeno al tema"));
            assertEquals(0,data(prompt).getAsJsonObject("TOOL_CATALOG").size());
            assertEquals(input,data(prompt).get("USER_INPUT").getAsString());
        }
    }
    @Test public void identityQuestionKeepsPriorModelClaimAsDialogueNotProof() {
        String input = "Quien eres?";
        String self = "Mi nombre [recuerdo:321, declaracion]: Amira";
        String prior = "Soy Gemma 4, un modelo de lenguaje.";
        String prompt = CognitivePrompt.build("",input,state(true),self,"","",
                Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,prior,20)),
                Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertTrue(prompt.contains("IDENTIDAD Y PROCEDENCIA"));
        assertTrue(prompt.contains("USER pregunta por ASSISTANT (por ti)"));
        assertTrue(prompt.contains("Habla en primera persona"));
        assertTrue(prompt.contains("HISTORY es dialogo pasado, no prueba de identidad"));
        assertTrue(data(prompt).get("SELF_MODEL").getAsString().contains("Amira"));
        assertFalse(prompt.contains("Mi nombre es Salve"));
        assertTrue(prompt.contains(prior));
    }

    @Test public void unauthenticatedIdentityUsesPublicRuntimeLabelWithoutPrivateName() {
        String input = "Quien eres?";
        String self = "Aplicacion: Biblioteca. Nombre personal sin confirmar en este turno.";
        for (int budget : new int[]{3000,3200,10500}) {
            String prompt = CognitivePrompt.build("",input,state(true),self,"Nombre privado ajeno al turno","",
                    Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,"Soy Gemma 4.",20)),
                    Collections.emptyMap(),new JsonArray(),false,2,budget);
            assertTrue(prompt.contains("presentate con esa referencia publica"));
            assertTrue(prompt.contains("sin inventar una identidad personal ni recuerdos"));
            assertTrue(prompt.contains("Si no consta ni eso, reconoce la duda"));
            assertEquals(self,data(prompt).get("SELF_MODEL").getAsString());
            assertEquals("",data(prompt).get("MEMORY_CONTEXT").getAsString());
            assertFalse(prompt.contains("Nombre privado ajeno al turno"));
            assertFalse(prompt.contains("Mi nombre es Salve"));
            assertTrue(prompt.length()<=budget);
        }
    }

    @Test public void explicitTechnicalEngineQuestionDoesNotUseIdentityOverride() {
        String prompt = CognitivePrompt.build("","Que modelo estas usando ahora mismo?",state(true),"","","",
                Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(prompt.contains("presentate con esa referencia publica"));
        assertTrue(prompt.contains("ram_available"));
    }

    @Test public void voluntaryInvitationAddsGuidanceWithoutFabricatingToolReceipt(){
        String in="Que pregunta concreta te gustaria investigar sobre eso?";
        String prompt=CognitivePrompt.build("",in,state(true),"","","",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertTrue(prompt.contains("INVITACION A ELEGIR"));
        assertTrue(prompt.contains("afirmes haber investigado sin recibos"));
        assertEquals(in,data(prompt).get("USER_INPUT").getAsString());
        String action=CognitivePrompt.build("","Investiga una pregunta de tu eleccion",state(true),"","","",Collections.emptyList(),Collections.emptyMap(),new JsonArray(),false,2,3200);
        assertFalse(action.contains("INVITACION A ELEGIR"));
    }
}
