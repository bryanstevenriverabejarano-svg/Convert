package salve.core.mind;

import static org.junit.Assert.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class MindMapTest {
    static SelfModel.Belief belief(String id, String about, String text, double c, String... sources) {
        SelfModel.Belief b = new SelfModel.Belief(); b.id = id; b.about = about; b.statement = text; b.confidence = c;
        b.sources = new ArrayList<>(Arrays.asList(sources)); return b;
    }
    static boolean edge(JsonObject map, String from, String to) {
        for (JsonElement e : map.getAsJsonArray("edges")) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("from").getAsString().equals(from) && o.get("to").getAsString().equals(to)) return true;
        }
        return false;
    }
    static boolean node(JsonObject map, String id) {
        for (JsonElement e : map.getAsJsonArray("nodes")) if (e.getAsJsonObject().get("id").getAsString().equals(id)) return true;
        return false;
    }

    @Test public void beliefsAreLinkedToTheMemoriesTheyComeFrom() {
        List<MindMap.Memory> mems = Arrays.asList(
                new MindMap.Memory(4, "Bryan me enseñó a dibujar un gorila", Arrays.asList("dibujo", "bryan", "hecho_usuario"), 10, 6),
                new MindMap.Memory(9, "Vivina hace la mejor tortilla", Arrays.asList("comida", "familia"), 20, 8),
                new MindMap.Memory(11, "Fuimos al Gorbea", Arrays.asList("montaña", "familia"), 30, 5));
        JsonObject map = MindMap.build("Me formo a partir de lo que vivo con Bryan.",
                Arrays.asList(belief("b1", "bryan", "A Bryan le gusta que dibuje", 0.8, "recuerdos:4"), belief("b2", "yo", "Aprendo con ejemplos", 0.6)),
                new ArrayList<>(), new ArrayList<>(), Arrays.asList(new MindMap.Person("Vivina Rivera", "madre")), mems,
                new ArrayList<>(), "Bryan Steven Rivera Bejarano");
        assertTrue(node(map, "yo"));
        assertTrue(edge(map, "p:bryan", "b:b1"));            // creencia sobre Bryan
        assertTrue(edge(map, "yo", "b:b2"));                 // creencia sobre ella
        assertTrue(edge(map, "b:b1", "m:4"));                // se basa en el recuerdo 4
        assertTrue(edge(map, "p:bryan", "p:vivina_rivera")); // familia
        assertTrue(node(map, "tema:familia"));               // tema repetido
        assertFalse(node(map, "tema:hecho_usuario"));        // etiqueta técnica no es tema
        assertTrue(edge(map, "p:vivina_rivera", "m:9"));     // sólo mención textual, no identificación
        for (JsonElement e : map.getAsJsonArray("edges")) {  // nunca aristas colgando
            JsonObject o = e.getAsJsonObject();
            assertTrue(node(map, o.get("from").getAsString()) && node(map, o.get("to").getAsString()));
        }
    }

    static long countEdges(JsonObject map, String from, String to, String kind) {
        long count = 0;
        for (JsonElement el : map.getAsJsonArray("edges")) {
            JsonObject e = el.getAsJsonObject();
            if (from.equals(e.get("from").getAsString()) && to.equals(e.get("to").getAsString())
                    && kind.equals(e.get("kind").getAsString())) count++;
        }
        return count;
    }

    @Test public void exactEvidenceRetainsDistinctRolesAndMissingRecordsStayMissing() {
        SelfModel.Belief b = belief("x", "yo", "Hipótesis de prueba", 0.4,
                "recuerdos:1", "recuerdo:1", "recuerdos:999999999999999999999", "external:2");
        b.contradictions.add("recuerdos:2");
        b.contradictions.add("recuerdos:3"); // deleted / unavailable in the supplied database
        b.revisionSources.add("recuerdos:4");
        SelfModel.Question q = new SelfModel.Question(); q.id = "q"; q.text = "¿Por qué?";
        q.sources.add("recuerdos:5");
        SelfModel.Thought th = new SelfModel.Thought(); th.id = "t"; th.text = "Considerar la alternativa";
        th.sources.add("recuerdos:6");
        List<MindMap.Memory> memories = new ArrayList<>();
        for (int id : Arrays.asList(1, 2, 4, 5, 6, 8))
            memories.add(new MindMap.Memory(id, "registro sintético " + id, new ArrayList<>(), 10, 0));
        JsonObject map = MindMap.build(null, Arrays.asList(b), Arrays.asList(q), Arrays.asList(th),
                null, memories, null, null);
        assertEquals(1L, countEdges(map, "b:x", "m:1", "se basa en"));
        assertEquals(1L, countEdges(map, "b:x", "m:2", "evidencia en contra"));
        assertEquals(1L, countEdges(map, "b:x", "m:4", "motivó una revisión"));
        assertEquals(1L, countEdges(map, "q:q", "m:5", "origina la pregunta"));
        assertEquals(1L, countEdges(map, "t:t", "m:6", "origina el pensamiento"));
        assertFalse(node(map, "m:3"));
        assertFalse(node(map, "m:8"));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5, 6),
                MindMap.referencedMemories(Arrays.asList(b), Arrays.asList(q), Arrays.asList(th)));
    }

    static String provenance(JsonObject map, String from, String to, String kind) {
        for (JsonElement el : map.getAsJsonArray("edges")) {
            JsonObject e = el.getAsJsonObject();
            if (from.equals(e.get("from").getAsString()) && to.equals(e.get("to").getAsString())
                    && kind.equals(e.get("kind").getAsString())) return e.get("provenance").getAsString();
        }
        return null;
    }

    @Test public void separatesTagAndNameCoincidencesFromExactReferences() {
        List<String> tags = Arrays.asList("busqueda_conversacional", "mi_cuento", "fuentes_externas",
                "archivo_automatico", "vocabulario_usuario", "astronomía", "astronomía");
        List<MindMap.Memory> memories = Arrays.asList(
                new MindMap.Memory(1, "La Luna es un satélite", tags, 10, 8),
                new MindMap.Memory(2, "Un eclipse", tags, 11, 8));
        JsonObject map = MindMap.build(null,
                Arrays.asList(belief("x", "yo", "Hipótesis astronómica", 0.4, "recuerdos:1")),
                null, null, Arrays.asList(new MindMap.Person("Luna", "amiga")), memories, null, "Bryan");
        assertTrue(node(map, "tema:astronomia"));
        for (String technical : tags.subList(0, 5)) assertFalse(node(map, "tema:" + technical));
        assertEquals("referencia_explicita", provenance(map, "b:x", "m:1", "se basa en"));
        assertEquals("etiqueta_compartida", provenance(map, "tema:astronomia", "m:1", "comparte etiqueta (asociación)"));
        assertEquals("mencion_textual_no_verificada", provenance(map, "p:luna", "m:1", "mención de nombre (sin identificar)"));
        assertEquals(0, countEdges(map, "p:luna", "m:1", "aparece en"));
        assertEquals(1, countEdges(map, "tema:astronomia", "m:1", "comparte etiqueta (asociación)"));
        String html = MindMap.html(map);
        assertTrue(html.contains("los enlaces no prueban hechos"));
        assertTrue(html.contains("setLineDash"));
    }

    @Test public void multiplePeopleSharingFirstNameDoNotGetAnArbitraryMention() {
        JsonObject map = MindMap.build(null, null, null, null,
                Arrays.asList(new MindMap.Person("Luna Ruiz", "amiga"), new MindMap.Person("Luna García", "prima")),
                Arrays.asList(new MindMap.Memory(3, "Luna nueva", new ArrayList<>(), 10, 9)), null, "Bryan");
        assertTrue(node(map, "p:luna_ruiz"));
        assertTrue(node(map, "p:luna_garcia"));
        assertFalse(edge(map, "p:luna_ruiz", "m:3"));
        assertFalse(edge(map, "p:luna_garcia", "m:3"));
        assertTrue(edge(map, "yo", "m:3"));
    }

    @Test public void accurateWindowAndRepeatedTextCountsWithoutMergingRecords() {
        List<MindMap.Memory> memories = new ArrayList<>();
        for (int id = 1; id <= 400; id++) {
            String text = id == 1 || id == 2 ? "registro repetido"
                    : id == 399 || id == 398 ? "texto fuera del mapa" : "recuerdo " + id;
            memories.add(new MindMap.Memory(id, text, new ArrayList<>(), 401 - id, id <= 50 ? 9 : 0));
        }
        JsonObject map = MindMap.build(null, Arrays.asList(belief("x", "yo", "Fuente antigua", .7, "recuerdos:400")),
                null, null, null, memories, null, "Bryan");
        JsonObject stats = map.getAsJsonObject("stats");
        assertEquals(400, stats.get("recuerdos_consultados").getAsInt());
        assertEquals(40, stats.get("recuerdos_mostrados").getAsInt());
        assertTrue(stats.get("ventana_no_archivo_completo").getAsBoolean());
        assertEquals(2, stats.get("grupos_texto_repetido_consultados").getAsInt());
        assertEquals(4, stats.get("registros_texto_repetido_consultados").getAsInt());
        assertEquals(1, stats.get("grupos_texto_repetido_mostrados").getAsInt());
        assertEquals(2, stats.get("registros_texto_repetido_mostrados").getAsInt());
        assertTrue(node(map, "m:1") && node(map, "m:2"));
        assertEquals("referencia_explicita", provenance(map, "b:x", "m:400", "se basa en"));
        assertTrue(MindMap.html(map).contains("no el archivo completo"));
        assertEquals(400, memories.size());
    }

    @Test public void repeatedTagsWithinOneRecordDoNotCreateATopic() {
        JsonObject map = MindMap.build(null, null, null, null, null,
                Arrays.asList(new MindMap.Memory(1, "rosa", Arrays.asList("flores", "flores"), 1, 8)), null, null);
        assertFalse(node(map, "tema:flores"));
    }

    private static SelfModel.Question question(String id, String origin, String... sources) {
        SelfModel.Question q = new SelfModel.Question();
        q.id = id; q.text = "Pregunta " + id + "?"; q.origin = origin; q.createdAt = 1000;
        q.sources = new ArrayList<>(Arrays.asList(sources));
        return q;
    }

    private static String detail(JsonObject map, String id) {
        for (JsonElement element : map.getAsJsonArray("nodes")) {
            JsonObject node = element.getAsJsonObject();
            if (id.equals(node.get("id").getAsString())) return node.get("detail").getAsString();
        }
        fail("missing node: " + id);
        return "";
    }

    @Test public void questionTraceDistinguishesRealAvailableReferencesByType() {
        SelfModel.Question q1 = question("q1", "reflexión", "recuerdos:1", "recuerdos:2", "acciones:a1");
        SelfModel.Question q2 = question("q2", "curiosidad", "web:example.test/compact#tag", "q:q1");
        SelfModel.Question q3 = question("q3", "reflexión", "recuerdos:3", "acciones:a2", "acciones:a3", "acciones:a4");
        List<MindMap.Memory> memories = new ArrayList<>();
        for (int id = 1; id <= 3; id++) memories.add(new MindMap.Memory(id, "registro " + id, new ArrayList<>(), 10, 0));
        JsonObject map = MindMap.build(null, null, null, null, Arrays.asList(q2, q3, q1),
                null, null, memories, null, "Bryan", Arrays.asList(
                        new Episode("acciones:a1", "Acción sintética", 1000),
                        new Episode("acciones:a2", "Acción sintética", 1000),
                        new Episode("acciones:a3", "Acción sintética", 1000)));
        assertEquals("referencia_explicita", provenance(map, "q:q1", "m:1", "origina la pregunta"));
        assertEquals("referencia_explicita", provenance(map, "q:q1", "m:2", "origina la pregunta"));
        assertEquals("referencia_explicita", provenance(map, "q:q3", "m:3", "origina la pregunta"));
        assertEquals("referencia_explicita", provenance(map, "q:q2", "q:q1", "referencia a otra pregunta"));
        assertEquals("referencia_explicita", provenance(map, "q:q1", "act:acciones:a1", "referencia a acción registrada"));
        assertFalse(node(map, "act:acciones:a4")); // no fabricated action
        assertTrue(detail(map, "q:q1").contains("Origen: reflexión"));
        assertTrue(detail(map, "q:q1").contains("1970-01-01T00:00:01Z"));
        assertTrue(detail(map, "q:q1").contains("Referencias únicas registradas: 3"));
        assertTrue(detail(map, "q:q2").contains("Web: 1 (referencias compactas, no verificadas ni navegables aquí)"));
        assertTrue(detail(map, "q:q3").contains("Acciones: 3 (2 disponibles)"));
        assertTrue(detail(map, "q:q3").contains("Referencias no representadas en este mapa: 1"));
        assertFalse(map.toString().contains("example.test")); // compact reference is never rendered as link
        assertEquals(0, map.getAsJsonObject("stats").get("preguntas_sin_referencias").getAsInt());
        assertEquals(2, map.getAsJsonObject("stats").get("preguntas_con_referencias_no_representadas").getAsInt());
        assertEquals(4, q3.sources.size()); // no deletion or mutation
    }

    @Test public void noReferenceIsDifferentFromMissingAndSelfReferences() {
        SelfModel.Question empty = question("q1", null);
        empty.createdAt = 0;
        SelfModel.Question missing = question("q2", "sorpresa", "recuerdos:123", "acciones:a9", "q:q9", "q:q2", "b1");
        JsonObject map = MindMap.build(null, null, Arrays.asList(empty, missing), null, null, null, null, null);
        assertTrue(detail(map, "q:q1").contains("Sin referencias registradas"));
        assertTrue(detail(map, "q:q1").contains("Origen: no registrado"));
        assertTrue(detail(map, "q:q1").contains("Fecha: no registrada"));
        assertTrue(detail(map, "q:q2").contains("Referencias únicas registradas: 5"));
        assertTrue(detail(map, "q:q2").contains("Referencias no representadas en este mapa: 5"));
        assertFalse(node(map, "q:q9"));
        assertFalse(node(map, "m:123"));
        assertFalse(node(map, "act:acciones:a9"));
        assertFalse(edge(map, "q:q2", "q:q2"));
        assertEquals(1, map.getAsJsonObject("stats").get("preguntas_sin_referencias").getAsInt());
        assertEquals(1, map.getAsJsonObject("stats").get("preguntas_con_referencias_no_representadas").getAsInt());
    }

    @Test public void referencesSkipUnshownOldThoughtsAndBlankRecords() {
        List<SelfModel.Thought> thoughts = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            SelfModel.Thought th = new SelfModel.Thought();
            th.text = i == 8 ? " " : "pensamiento";
            th.sources.add("recuerdos:" + i); thoughts.add(th);
        }
        assertEquals(Arrays.asList(3, 4, 5, 6, 7), MindMap.referencedMemories(null, null, thoughts));
    }

    @Test public void emptyMindStillRendersAPage() {
        JsonObject map = MindMap.build(null, null, null, null, null, null, null, null);
        assertTrue(node(map, "yo"));
        String html = MindMap.html(map);
        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertFalse("sin recursos de internet", html.contains("http://") || html.contains("https://"));
    }

    @Test public void textCannotBreakOutOfTheScript() {
        JsonObject map = MindMap.build("</script><script>alert(1)</script>", null, null, null, null, null, null, null);
        assertFalse(MindMap.html(map).contains("</script><script>alert"));
    }

    @Test public void commandIsAnExactPhrase() {
        assertTrue(MindMapCommand.matches("Enséñame el mapa de tu mente"));
        assertTrue(MindMapCommand.matches("Salve, abre tu mapa mental"));
        assertTrue(MindMapCommand.matches("mapa de tu mente"));
        assertFalse(MindMapCommand.matches("¿tienes un mapa de Vitoria en tu mente?"));
    }

    @Test public void salveWearsHerOwnFaceOnHerNode() throws Exception {
        JsonObject map = MindMap.build("Soy Salve.", null, null, null, null, null, null, null);
        MindMap.attachImages(map, new java.util.HashMap<>(), new java.util.HashMap<>(), "data:image/jpeg;base64,AAAA");
        String img = null;
        for (JsonElement e : map.getAsJsonArray("nodes")) {
            JsonObject n = e.getAsJsonObject();
            if (n.get("id").getAsString().equals("yo") && n.has("img")) img = n.get("img").getAsString();
        }
        assertEquals("data:image/jpeg;base64,AAAA", img);
    }

    @Test public void faceBoxFramesHerFaceFromTheRealAvatar() throws Exception {
        String json = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/main/assets/avatar/realistic/astral.json")), java.nio.charset.StandardCharsets.UTF_8);
        int[] box = MindMap.faceBox(json);
        assertNotNull(box);
        // Ojos (440..590, 140..182) y boca (hasta 228) dentro del recorte.
        assertTrue(box[0] <= 440 && box[0] + box[2] >= 590);
        assertTrue(box[1] <= 140 && box[1] + box[2] >= 228);
        assertNull(MindMap.faceBox("{}"));
        assertNull(MindMap.faceBox(null));
    }
}
