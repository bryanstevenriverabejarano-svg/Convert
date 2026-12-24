package salve.core.voice;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.sensors.DeviceSenses;
import salve.core.visual.SceneGraph;
import salve.core.web.BraveSearchApi;
public class Audit05RegressionTest {
    @Test public void delayedBargeInOnlyOnceAndRevocationWins() {
        BargeInDelivery d = new BargeInDelivery();
        d.begin(1); assertFalse(d.consume(1)); assertTrue(d.released(1,true));
        assertTrue(d.consume(1)); assertFalse(d.consume(1)); assertFalse(d.released(1,true));
        d.begin(2); assertTrue(d.released(2,true)); d.revoke(); assertFalse(d.consume(2));
        d.begin(3); assertFalse(d.released(2,true)); assertFalse(d.consume(3));
    }
    @Test public void neverAcceptFreeFormDuplicateOrLongEarText() {
        assertEquals("",EarMode.parseHeard("No pude interpretar").text);
        assertEquals("",EarMode.parseHeard("TEXTO: hola\nTEXTO: otro\nTONO: alegre").text);
        assertEquals("",EarMode.parseHeard("TEXTO: "+"x".repeat(601)+"\nTONO: normal").text);
        assertEquals("hola",EarMode.parseHeard("TEXTO: hola\nTONO: texto no fiable").text);
        assertEquals("",EarMode.parseHeard("TEXTO: hola\nTONO: texto no fiable").tone);
    }
    @Test public void sensorsRejectWidenedScopeAndImpossibleSample() {
        assertEquals(DeviceSenses.Group.ENERGIA,DeviceSenses.resolve("¿Cuánta batería tengo?","TODO"));
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.present(DeviceSenses.Kind.HUMIDITY,true);
        p.sample(DeviceSenses.Kind.HUMIDITY,new float[]{180f});
        assertFalse(p.has(DeviceSenses.Kind.HUMIDITY));
        p.sample(DeviceSenses.Kind.HUMIDITY,new float[]{50f}); assertTrue(p.has(DeviceSenses.Kind.HUMIDITY));
        p.sample(DeviceSenses.Kind.HUMIDITY,new float[]{Float.NaN}); assertFalse(p.has(DeviceSenses.Kind.HUMIDITY));
    }
    @Test public void sceneRestoreRejectsInvalidCoordinatesAndAmbiguousUnit() {
        assertNull(SceneGraph.fromJson("{\"schema\":1,\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[0,0,500,500]}]}"));
        assertNull(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[0,0,500,500]}]}"));
        assertNull(SceneGraph.parse("{\"objetos\":[{\"nombre\":\"objeto\",\"caja\":[0,0,\"NaN\",10]}]}"));
    }
    @Test public void noPrivateFieldsOrUnstructuredTelemetry() {
        assertNull(ScreenReadCommand.spoken("app","Pantalla de app.\n[1] Campo: SECRETO\n"));
        assertFalse(VoiceTurnMetrics.validLogLine("voice_turn token=1 result=INTERRUPTED secreto"));
        VoiceTurnMetrics m = new VoiceTurnMetrics(); m.begin(1,1); m.stop(1,2,VoiceConversationLoop.StopReason.USER);
        assertTrue(VoiceTurnMetrics.validLogLine(m.takeLogLine()));
    }
    @Test public void cancelledBatchDoesNotDeliverAStaleResponse() {
        java.util.concurrent.atomic.AtomicInteger delivered = new java.util.concurrent.atomic.AtomicInteger();
        VoiceReplyBatch<String> b = new VoiceReplyBatch<>(s->delivered.incrementAndGet());
        assertTrue(b.retain()); assertTrue(b.offer("previous")); b.cancel();
        assertFalse(b.offer("late")); b.complete(); b.complete();
        assertEquals(0,delivered.get());
    }
    @Test public void noSilentQueryTruncationOrHypotheticalActivation() {
        assertThrows(IllegalArgumentException.class,()->BraveSearchApi.requestUrl("q".repeat(401)));
        assertFalse(WakeWord.asksToEnable("¿activa la palabra Salve?"));
        assertNull(EarMode.parse("¿activa el modo oídos?"));
    }
}
