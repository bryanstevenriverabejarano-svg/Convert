package salve.core.research;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class ResearchQueryGroundingTest {
    private static final String REQUEST = "Investiga en internet por que desde la Tierra vemos casi siempre la misma cara de la Luna. Contrasta dos fuentes fiables. Si puedes abrir una imagen publica de ambas caras, analiza con tus ojos sus diferencias y cita la fuente.";
    private static String plan(String subject, String query) {
        return "{\"objective\":\"Investigar con fuentes\",\"subject\":\"" + subject
                + "\",\"person\":false,\"goals\":[\"explicación\"],\"queries\":[\"" + query + "\"]}";
    }
    @Test public void actualOffTopicQueryIsRejectedBeforeNetwork() {
        for (String invalid : Arrays.asList(plan("desde", "desde"), plan("Luna", "desde"),
                plan("Luna", "RAE preposiciones"), plan("Luna", "imagen publica"),
                plan("desde", "desde").replace("\"person\":false", "\"person\":true"))) {
            try { ResearchIntent.parse(invalid, REQUEST); fail("off-topic plan accepted"); }
            catch (IllegalArgumentException expected) { }
        }
        ResearchIntent fallback = ResearchIntent.fallback(REQUEST);
        assertTrue(fallback.queries.get(0).toLowerCase().contains("luna"));
        assertTrue(fallback.queries.get(0).toLowerCase().contains("tierra"));
        assertFalse(fallback.queries.get(0).contains("Contrasta"));
        assertTrue(fallback.queries.size() >= 2);
        assertTrue(fallback.queries.get(1).contains("luna"));
        assertFalse(fallback.queries.get(1).contains("desde"));
    }
    @Test public void validScientificExpansionStillWorks() {
        ResearchIntent intent = ResearchIntent.parse(plan("Luna", "Luna rotación síncrona acoplamiento marea"), REQUEST);
        assertTrue(intent.queries.get(0).toLowerCase().contains("luna"));
        assertTrue(intent.queries.get(0).toLowerCase().contains("tierra"));
        assertTrue(intent.queries.stream().anyMatch(q -> q.contains("acoplamiento")));
        ResearchIntent narrow = ResearchIntent.parse(plan("Tierra", "Tierra planeta"), REQUEST);
        assertTrue(narrow.queries.get(0).toLowerCase().contains("luna"));
        assertTrue(narrow.queries.size() <= 3);
    }
    @Test public void sameRuleGeneralizesToUnseenSubjects() {
        String q = "Busca por qué los flamencos son rosados. Cita fuentes.";
        assertTrue(ResearchQueryGrounding.accepts(q, "flamencos", Arrays.asList("flamencos carotenoides")));
        assertFalse(ResearchQueryGrounding.accepts(q, "color", Arrays.asList("color de rosas")));
        assertFalse(ResearchQueryGrounding.accepts(q, "flamencos", Arrays.asList("por que", "flamencos dieta")));
    }
    @Test public void simpleTopicAndDirectUrlRemainSupported() {
        assertEquals("colada significado", ResearchIntent.parse(plan("colada", "colada significado"), "Busca colada").queries.get(0));
        assertEquals("Salve", ResearchIntent.parse(plan("Salve", "Salve"), "significado de Salve").queries.get(0));
        assertEquals("desde", ResearchIntent.parse(plan("desde", "desde"), "significado de desde").queries.get(0));
        assertEquals("https://example.org/Perfil?Idioma=ES",
                ResearchIntent.parse(plan("otro", "otro asunto"), "Compara en https://example.org/Perfil?Idioma=ES").queries.get(0));
    }
}
