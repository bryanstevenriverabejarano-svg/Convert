package salve.core.research;
import com.google.gson.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ResearchEvidenceWindowTest {
    private ResearchEvidenceWindow build(String text, String topic, int budget) {
        return ResearchEvidenceWindow.build(text, topic, "Selecciona evidencias. ", new JsonObject(), budget);
    }
    @Test public void prioritizesLiteralTopicWithoutChangingContent() {
        ResearchEvidenceWindow w = build("Menú de navegación. La Luna gira alrededor de la Tierra. La temperatura varía.", "Luna Tierra", 600);
        JsonObject note = w.validate("{\"relevant\":true,\"ids\":[\"E1\"]}");
        assertEquals("La Luna gira alrededor de la Tierra.",note.getAsJsonArray("quotes").get(0).getAsString());
        assertEquals("not_applicable",note.get("identity").getAsString());
    }
    @Test public void validEmptySelectionDoesNotCreateEvidence() {
        ResearchEvidenceWindow w = build("Una oración completamente ajena al tema.", "Luna", 600);
        assertEquals(0,w.validate("{\"relevant\":false,\"ids\":[]}").getAsJsonArray("quotes").size());
    }
    @Test public void rejectsUnknownOrRepeatedOrContradictorySelections() {
        ResearchEvidenceWindow w = build("La Luna gira alrededor de la Tierra. La temperatura varía.", "Luna", 600);
        for (String json : new String[]{
            "{\"relevant\":true,\"ids\":[\"E999\"]}",
            "{\"relevant\":true,\"ids\":[\"E1\",\"E1\"]}",
            "{\"relevant\":false,\"ids\":[\"E1\"]}",
            "{\"relevant\":true,\"ids\":[]}",
            "{\"relevant\":true,\"ids\":[1]}",
            "{\"relevant\":true,\"ids\":[\"E1\"],\"extra\":true}"}) {
            try { w.validate(json); fail(json); } catch (IllegalArgumentException expected) {}
        }
    }
    @Test public void omittedSpanCannotBeSelected() {
        ResearchEvidenceWindow w = build("Una oración con información relevante que supera el presupuesto.", "información", 40);
        assertTrue(w.isEmpty());
        assertTrue(w.prompt().length() <= 40);
        try { w.validate("{\"relevant\":true,\"ids\":[\"E1\"]}"); fail(); }
        catch (IllegalArgumentException expected) {}
    }
    @Test public void longSpansAreBoundedExactSubstrings() {
        String text = ("El ángulo varía según el observador y la posición. ").repeat(15) + ("palabra ").repeat(100);
        ResearchEvidenceWindow w = build(text, "ángulo", 1000);
        String payload = w.prompt().substring(w.prompt().indexOf('{'));
        JsonObject offered = JsonParser.parseString(payload).getAsJsonObject().getAsJsonObject("excerpts");
        for (JsonElement e : offered.asMap().values()) {
            String span = e.getAsString(); assertTrue(span.length() <= 220); assertTrue(text.contains(span));
        }
    }

    @Test public void diagnosticsNeverEchoModelText() {
        ResearchEvidenceWindow w = build("La Luna gira alrededor de la Tierra.", "Luna", 600);
        try { w.validate("{\"relevant\":true,\"ids\":[\"private-data\"]}"); fail(); }
        catch (IllegalArgumentException ex) { assertEquals("UNKNOWN_ID", ResearchEvidenceWindow.failureCategory(ex)); }
        try { w.validate("raw text that must not be logged"); fail(); }
        catch (IllegalArgumentException ex) { assertEquals("INVALID_JSON_OR_SCHEMA", ResearchEvidenceWindow.failureCategory(ex)); }
    }

    @Test public void anyThreeOfferedExcerptsFitTheCitationBudget() {
        String text = ("La Luna presenta " + "relieve visible ".repeat(20) + ". ")
                + ("La Luna tiene " + "zonas oscuras ".repeat(20) + ". ")
                + ("La Luna muestra " + "cráteres extensos ".repeat(20) + ".");
        ResearchEvidenceWindow w = build(text, "Luna relieve zonas cráteres", 4000);
        JsonArray quotes = w.validate("{\"relevant\":true,\"ids\":[\"E1\",\"E2\",\"E3\"]}").getAsJsonArray("quotes");
        int chars = 0;
        for (JsonElement quote : quotes) {
            assertTrue(quote.getAsString().length() <= 160);
            assertTrue(text.contains(quote.getAsString()));
            chars += quote.getAsString().length();
        }
        assertEquals(3, quotes.size());
        assertTrue(chars <= 500);
    }
}
