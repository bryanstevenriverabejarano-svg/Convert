package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class RecentDialoguePairTest {
    private static final String PRIOR = "En el observatorio ficticio Orel, la torre es amarilla.";
    private static final String REPLY = "Una respuesta extensa sobre esa situacion y sus antecedentes. ".repeat(120);
    private static final String QUERY = "Y de que color era esa torre?";
    private static final String MEMORY = "Otro episodio historico no relacionado. ".repeat(130);
    private static List<ChatMessage> history(boolean current) {
        ChatMessage p=new ChatMessage(ChatMessage.Role.USER,PRIOR,1);
        ChatMessage a=new ChatMessage(ChatMessage.Role.ASSISTANT,REPLY,2);
        return current?Arrays.asList(p,a,new ChatMessage(ChatMessage.Role.USER,QUERY,3)):Arrays.asList(p,a);
    }
    private static JsonObject data(String prompt) {
        return JsonParser.parseString(prompt.substring(prompt.lastIndexOf('\n')+1)).getAsJsonObject();
    }
    private static String build(List<ChatMessage> h,int budget) {
        return CognitivePrompt.build("",QUERY,new JsonObject(),"Historia propria. ".repeat(100),MEMORY,
                "Contexto amplio. ".repeat(100),h,Collections.emptyMap(),new JsonArray(),false,2,budget);
    }
    @Test public void oversizedAssistantReplyKeepsPriorUserAndAssistantInOrder() {
        for(int budget:new int[]{3500,6000,10500}) {
            String prompt=build(history(true),budget);JsonObject d=data(prompt);
            assertTrue(prompt.length()<=budget);
            assertEquals(QUERY,d.get("USER_INPUT").getAsString());
            JsonArray h=d.getAsJsonArray("HISTORY");
            assertEquals(2,h.size());
            assertEquals("USER",h.get(0).getAsJsonObject().get("role").getAsString());
            assertEquals(PRIOR,h.get(0).getAsJsonObject().get("content").getAsString());
            assertEquals("ASSISTANT",h.get(1).getAsJsonObject().get("role").getAsString());
            assertTrue(h.get(1).getAsJsonObject().get("content").getAsString().startsWith("Una respuesta extensa"));
            assertTrue(h.get(1).getAsJsonObject().get("content").getAsString().contains("[truncado]"));
            assertFalse(d.get("MEMORY_CONTEXT").getAsString().isEmpty());
        }
    }
    @Test public void samePairWhenCurrentMessageHasNotYetBeenAppended() {
        assertEquals(data(build(history(false),6000)).get("HISTORY"),data(build(history(true),6000)).get("HISTORY"));
    }
    @Test public void noPriorUserIsInvented() {
        List<ChatMessage> h=Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,REPLY,2));
        JsonArray output=data(build(h,6000)).getAsJsonArray("HISTORY");
        assertEquals(1,output.size());
        assertEquals("ASSISTANT",output.get(0).getAsJsonObject().get("role").getAsString());
    }
    @Test public void verySmallBudgetRetainsLiteralQueryAndRespectsLimit() {
        String prompt=build(history(true),3000);
        assertTrue(prompt.length()<=3000);
        assertEquals(QUERY,data(prompt).get("USER_INPUT").getAsString());
    }
    @Test public void shortTurnsAreNotAltered() {
        List<ChatMessage> h=Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Hola.",1),
                new ChatMessage(ChatMessage.Role.ASSISTANT,"Hola, que tal?",2));
        JsonArray output=data(build(h,6000)).getAsJsonArray("HISTORY");
        assertEquals("Hola.",output.get(0).getAsJsonObject().get("content").getAsString());
        assertEquals("Hola, que tal?",output.get(1).getAsJsonObject().get("content").getAsString());
    }
}