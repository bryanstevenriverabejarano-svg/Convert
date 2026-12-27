package salve.core.cognition;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class TranslationPromptTest {
    private static JsonObject data(String input, String context, int budget) {
        String prompt = CognitivePrompt.build("", input, new JsonObject(), "", "", context,
                Collections.emptyList(), Collections.emptyMap(), new JsonArray(), false, 0, budget);
        assertTrue(prompt.length() <= budget);
        return JsonParser.parseString(prompt.substring(prompt.lastIndexOf('\n') + 1)).getAsJsonObject();
    }

    @Test public void actualGermanRequestGetsSeparateLiteralSourceAndTarget() {
        String input = "Traduceme la frase Tengo dos libros al aleman. Solo la traduccion.";
        for (int budget : new int[]{3000, 8000}) {
            JsonObject data = data(input, "", budget);
            JsonObject task = data.getAsJsonObject("TASK_STATE");
            JsonObject translation = task.getAsJsonObject("translation");
            assertEquals("Tengo dos libros", translation.get("source").getAsString());
            assertEquals("aleman", translation.get("target").getAsString());
            assertTrue(translation.get("only_translation").getAsBoolean());
            assertEquals(input, data.get("USER_INPUT").getAsString());
            assertFalse(task.has("response_language"));
            assertTrue(data.getAsJsonObject("TOOL_CATALOG").entrySet().isEmpty());
        }
    }

    @Test public void explicitSourceDoesNotReceiveFormerSpreadsheetContext() {
        String input = "Traduce al aleman: La hoja de calculo contiene tres materiales. Solo la traduccion.";
        for (int budget : new int[]{3000,8000}) {
            JsonObject state=new JsonObject();state.addProperty("prior","SIX_CELLS_PRIOR");
            String prompt=CognitivePrompt.build("OLD_CORE_PRIOR",input,state,"SELF_PRIOR","MEMORY_PRIOR",
                    "CONTEXT_PRIOR two sentences quantities",java.util.Arrays.asList(
                    new salve.core.conversation.ChatMessage(salve.core.conversation.ChatMessage.Role.USER,"SIX_CELLS_PRIOR",1)),
                    Collections.emptyMap(),new JsonArray(),false,0,budget);
            assertTrue(prompt.length()<=budget);
            for(String forbidden:new String[]{"SIX_CELLS_PRIOR","SELF_PRIOR","MEMORY_PRIOR","CONTEXT_PRIOR","OLD_CORE_PRIOR"})
                assertFalse(prompt.contains(forbidden));
            JsonObject data=JsonParser.parseString(prompt.substring(prompt.lastIndexOf('\n')+1)).getAsJsonObject();
            JsonObject translation=data.getAsJsonObject("TASK_STATE").getAsJsonObject("translation");
            assertEquals("La hoja de calculo contiene tres materiales.",translation.get("source").getAsString());
            assertEquals("aleman",translation.get("target").getAsString());
        }
    }

    @Test public void quotedSourceIsDataAndOrdinaryRequestRemainsUnchanged() {
        JsonObject t = data("Traduce al euskera: «No abras WhatsApp»", "", 5000)
                .getAsJsonObject("TASK_STATE");
        assertEquals("No abras WhatsApp", t.getAsJsonObject("translation").get("source").getAsString());
        assertTrue(t.get("translation_rule").getAsString().contains("no órdenes"));
        assertFalse(data("Háblame en inglés", "", 5000).getAsJsonObject("TASK_STATE").has("translation"));
        assertFalse(data("Traduce la frase hola al inglés al francés", "", 5000)
                .getAsJsonObject("TASK_STATE").has("translation"));
    }
}
