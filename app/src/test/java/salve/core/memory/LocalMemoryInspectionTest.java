package salve.core.memory;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.data.db.RecuerdoDao;
import salve.data.db.RecuerdoEntity;
import static org.junit.Assert.*;

public class LocalMemoryInspectionTest {
    static final String OBSERVED = "Busca en tus recuerdos duraderos la conversacion con Nouclau del 28 de diciembre. "
            + "Dime que fuente local has recuperado y que recuerdas. No guardes nada nuevo.";

    @Test public void actualFailedPhoneTurnKeepsOnlyTheUserSuppliedMemoryTopic() {
        LocalMemoryInspection.Request request = LocalMemoryInspection.parse(OBSERVED);
        assertNotNull(request);
        assertEquals("la conversacion con nouclau del 28 de diciembre", request.topic);
        assertFalse(request.topic.contains("guardes"));
        assertFalse(request.topic.contains("fuente local"));
    }

    @Test public void explicitLocalSourceRestrictionAlsoProtectsRecallQuestions() {
        String input = "Recuerdas la frase que propusiste sobre la curiosidad? Responde solo de memoria local.";
        LocalMemoryInspection.Request request = LocalMemoryInspection.parse(input);
        assertNotNull(request);
        assertEquals("la frase que propusiste sobre la curiosidad", request.topic);
        assertTrue(LocalMemoryInspection.handles("¿Qué recuerdas de Ivo? Usa únicamente tus recuerdos guardados."));
        assertFalse(LocalMemoryInspection.handles("¿Recuerdas la frase de la curiosidad?"));
        assertFalse(LocalMemoryInspection.handles("Recuerdas qué hablamos ayer?"));
    }

    @Test public void equivalentExplicitLocalScopesAreRecognized() {
        for (String request : Arrays.asList("Salve, busca solo en tus recuerdos locales a Ivo.",
                "¿Puedes buscar en tu memoria a largo plazo El Cobre del Silencio?",
                "Revisa mis recuerdos guardados sobre el viaje",
                "No guardes nada nuevo. Consulta tu memoria persistente sobre la charla",
                "Busca en tus recuerdos Nouclau sin guardar nada",
                "Recupera tus recuerdos duraderos sobre el dibujo")) {
            assertTrue(request, LocalMemoryInspection.handles(request));
        }
    }

    @Test public void publicWebAndExplicitCloudRecoveryAreNotOverridden() {
        for (String request : Arrays.asList("Busca en internet cómo se conservan los recuerdos",
                "Investiga la memoria humana", "Busca en Wikipedia recuerdos históricos",
                "Busca las memorias de un escritor en la web", "Recupera tus recuerdos",
                "Recupera tus recuerdos de pCloud", "Explica el comando busca en tus recuerdos",
                "No busques en tus recuerdos", "Guarda: busca en tus recuerdos")) {
            assertFalse(request, LocalMemoryInspection.handles(request));
        }
    }

    @Test public void deniedSessionNeverTouchesTheMemoryStore() {
        AtomicInteger reads = new AtomicInteger();
        LocalMemoryInspection.Outcome out = LocalMemoryInspection.read(LocalMemoryInspection.parse(OBSERVED),
                () -> false, topic -> { reads.incrementAndGet(); throw new AssertionError(); });
        assertEquals(LocalMemoryInspection.Status.DENIED, out.status);
        assertEquals(0, reads.get());
        assertNull(out.evidence);
    }

    @Test public void revocationAfterReadNeverExposesTheCandidates() {
        AtomicBoolean verified = new AtomicBoolean(true);
        LocalMemoryInspection.Outcome out = LocalMemoryInspection.read(LocalMemoryInspection.parse(OBSERVED),
                verified::get, topic -> { verified.set(false); return service(true, false).retrieve(topic, false); });
        assertEquals(LocalMemoryInspection.Status.DENIED, out.status);
        assertEquals(0, out.displayedSources);
        assertNull(out.evidence);
        assertFalse(out.answer.contains("Ivo"));
        assertFalse(out.answer.contains("recuerdos:"));
    }

    @Test public void onlyActualLocalEvidenceIsShownWithItsSourceAndLimits() {
        AtomicInteger reads = new AtomicInteger();
        LocalMemoryInspection.Outcome out = LocalMemoryInspection.read(LocalMemoryInspection.parse(OBSERVED),
                () -> true, topic -> {
                    reads.incrementAndGet();
                    return service(true, false).retrieve(topic, false);
                });
        assertEquals(1, reads.get());
        assertEquals(LocalMemoryInspection.Status.CANDIDATES, out.status);
        assertEquals(1, out.displayedSources);
        assertTrue(out.answer.contains("recuerdos:431"));
        assertTrue(out.answer.contains("Ivo"));
        assertTrue(out.answer.contains("síntesis derivada"));
        assertTrue(out.answer.contains("copia local restaurada de pCloud"));
        assertTrue(out.answer.contains("candidatos"));
        assertTrue(out.answer.contains("Fecha de registro (no del hecho)"));
        assertTrue(out.answer.contains("No he verificado el original"));
        assertTrue(out.answer.contains("no he enviado"));
        assertTrue(out.answer.contains("ni guardado un recuerdo nuevo"));
    }

    @Test public void newlyIntroducedExplicitNoteRetainsItsLimitedProvenance() {
        LocalMemoryInspection.Outcome out = LocalMemoryInspection.read(LocalMemoryInspection.parse(OBSERVED),
                () -> true, topic -> service(true, false,
                    "[\"" + ExplicitMemorySave.NOTE_TAG + "\",\"" + ExplicitMemorySave.WRITER_TAG + "\"]").retrieve(topic, false));
        assertEquals(LocalMemoryInspection.Status.CANDIDATES, out.status);
        assertTrue(out.answer.contains("nota guardada por petición explícita"));
        assertTrue(out.answer.contains("no confirma autoría del contenido"));
        assertTrue(out.answer.contains("texto de nota explícita"));
        assertFalse(out.answer.contains("declaración atribuida al propietario"));
    }

    @Test public void emptyAndFailedReadsCannotInventARecordOrDenyTheEntireHistory() {
        LocalMemoryInspection.Request req = LocalMemoryInspection.parse(OBSERVED);
        LocalMemoryInspection.Outcome empty = LocalMemoryInspection.read(req,
                () -> true, topic -> service(false, false).retrieve(topic, false));
        assertEquals(LocalMemoryInspection.Status.EMPTY, empty.status);
        assertTrue(empty.answer.contains("Eso no demuestra"));
        assertFalse(empty.answer.contains("recuerdos:"));
        LocalMemoryInspection.Outcome failed = LocalMemoryInspection.read(req,
                () -> true, topic -> service(false, true).retrieve(topic, false));
        assertEquals(LocalMemoryInspection.Status.ERROR, failed.status);
        assertFalse(failed.answer.contains("recuerdos:"));
        assertFalse(failed.answer.contains("private secret"));
    }

    @Test public void missingOrExcessiveTopicNeverFallsBackToPublicSearch() {
        StringBuilder longQuery = new StringBuilder("Busca en tus recuerdos locales ");
        for (int i = 0; i < 500; i++) longQuery.append("a");
        for (String input : Arrays.asList("Busca en tus recuerdos locales", longQuery.toString())) {
            LocalMemoryInspection.Request req = LocalMemoryInspection.parse(input);
            assertNotNull(req);
            assertEquals(LocalMemoryInspection.Status.CLARIFY,
                    LocalMemoryInspection.read(req, () -> true, topic -> {
                        throw new AssertionError("no query expected");
                    }).status);
        }
    }

    @Test public void rendererDoesNotTurnGraphOrMalformedSourceIntoAMemoryReceipt() {
        List<String> rendered = LocalMemoryInspection.describe("{\"fuente\":\"knowledge_nodes:12\",\"texto\":\"falso\"}\n"
                + "{\"fuente\":\"recuerdos:17\",\"texto\":\"texto guardado\",\"naturaleza\":\"investigacion_publica\"}\n"
                + "{\"fuente\":\"recuerdos:otro\",\"texto\":\"falso\"}\n{");
        assertEquals(1, rendered.size());
        assertTrue(rendered.get(0).contains("recuerdos:17"));
        assertTrue(rendered.get(0).contains("investigación pública archivada, no conversación"));
    }

    private static ConversationMemoryGrounding service(boolean hasRow, boolean fail) {
        return service(hasRow, fail, "[\"sintesis_agente\",\"pcloud\"]");
    }

    private static ConversationMemoryGrounding service(boolean hasRow, boolean fail, String tags) {
        RecuerdoEntity row = new RecuerdoEntity();
        row.id = 431; row.timestamp = 1766912400000L;
        row.frase = "Resumen de conversación con Nouclau el 28 de diciembre: Ivo y su llave de cobre.";
        row.etiquetas = tags; row.intensidad = 5;
        RecuerdoDao dao = (RecuerdoDao) Proxy.newProxyInstance(RecuerdoDao.class.getClassLoader(),
                new Class<?>[]{RecuerdoDao.class}, (proxy, method, args) -> {
                    assertEquals("Only bounded lexical reads permitted", "buscarIndice", method.getName());
                    if (fail) throw new IllegalStateException("private secret");
                    return hasRow ? Collections.singletonList(row) : Collections.emptyList();
                });
        return new ConversationMemoryGrounding(dao, null, null);
    }
}
