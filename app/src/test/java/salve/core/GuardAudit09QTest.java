package salve.core;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

/** Synthetic denial-only probes; no provider, network, Android worker or inference call. */
public class GuardAudit09QTest {
    @Test public void queryOrUnverifiedOwnerCannotQueueModel() {
        AtomicInteger calls = new AtomicInteger();
        BuscadorDescargadorModelos approved = new BuscadorDescargadorModelos(calls::incrementAndGet);
        for (String phrase : new String[]{"¿Descarga un modelo?", "Descarga un modelo?", "descarga lo que necesites", "busca un nuevo cerebro", "descarga\n un modelo"}) {
            assertFalse(BuscadorDescargadorModelos.esSolicitudExplicita(phrase));
            assertEquals(BuscadorDescargadorModelos.Status.BLOCKED, approved.solicitarDescarga(phrase, true).status);
        }
        assertEquals(BuscadorDescargadorModelos.Status.BLOCKED,
                new BuscadorDescargadorModelos(calls::incrementAndGet, () -> false).solicitarDescarga("descarga un modelo", true).status);
        assertEquals(0, calls.get());
    }
    private static String body(String parts) {
        return "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":"+parts+"}}]}";
    }
    @Test public void malformedPrivateMetadataAndToolPartsNeverBecomePublicSuccess() {
        for (String part : new String[]{"[{\"thought\":\"no\",\"text\":\"privado\"}]", "[{\"text\":42}]", "[{\"text\":\"publico\",\"functionCall\":{}}]"}) {
            ModelResult result = GeminiProtocol.response(200,body(part),2L);
            assertFalse(result.isSuccess()); assertNull(result.getText());
        }
        assertThrows(IllegalArgumentException.class, () -> GeminiProtocol.request("foto", Collections.singletonList(" ")));
    }
    @Test public void impossibleClockAlwaysStopsWatchdog() {
        assertNotEquals(GenerationWatchdog.Verdict.RUNNING, GenerationWatchdog.check(5, 6, 0,false,false));
        assertNotEquals(GenerationWatchdog.Verdict.RUNNING, GenerationWatchdog.check(8, 1, 9,false,false));
        assertNotEquals(GenerationWatchdog.Verdict.RUNNING, GenerationWatchdog.check(Long.MAX_VALUE, -1, 0,false,false));
        assertNotEquals(GenerationWatchdog.Verdict.RUNNING, GenerationWatchdog.check(8, 3, 2,false,false));
    }
    @Test public void missingOrImpossibleTimingDoesNotEnterStatistics() {
        GenerationSpeed.clear();
        try {
            GenerationSpeed.Sample empty=GenerationSpeed.measure(0,0,500,"texto de otro turno","x");
            assertFalse(empty.describe().contains("primera palabra"));
            GenerationSpeed.record(empty);
            GenerationSpeed.record(GenerationSpeed.measure(12,9,10,"uno dos tres","x"));
            assertEquals("",GenerationSpeed.summary());
            assertEquals(0.0,empty.wordsPerSecond(),0.0);
        } finally { GenerationSpeed.clear(); }
    }
    @Test public void reservedNamesAndScopeAreDeniedWithoutResolution() {
        for(String url:new String[]{"https://host.lan/","https://host.home/","https://host.onion/","https://host.alt/","https://host.localdomain/","https://[2001:4860::1%25fake]/"})
            assertFalse(NetworkResourcePolicy.validateKnowledgeUrl(url).allowed);
    }
    @Test public void capturedConnectionListDoesNotChangeLater() {
        Recuerdo first=new Recuerdo("a","neutral",7,7,Collections.emptyList(),x->x,1L);
        List<String> snapshot=first.getConexiones();
        first.conectarCon(first);
        first.conectarCon(new Recuerdo("","neutral",7,7,Collections.emptyList(),x->x,2L));
        assertTrue(first.getConexiones().isEmpty());
        first.conectarCon(new Recuerdo("b","neutral",7,7,Collections.emptyList(),x->x,3L));
        assertTrue(snapshot.isEmpty());
    }
}
