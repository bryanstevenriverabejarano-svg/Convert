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
}
