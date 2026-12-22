package salve.core.mind;
import static org.junit.Assert.*;
import org.junit.Test;

public class ActivityReportTest {
    @Test public void reportsOnlyRecordedActionsAndTheirRealOrigin() {
        SelfActionLog log = new SelfActionLog(new SelfModelJournal.Store() {
            public String read() { return null; }
            public void write(String json) {}
        }, () -> 1000L);
        String ask = "¿Qué problema has intentado resolver recientemente por iniciativa propia?";
        log.record(SelfActionLog.Kind.SEARCH,"encargo","",SelfActionLog.Origin.REQUEST);
        assertTrue(log.activity(ask,0,2000).contains("No tengo constancia"));
        log.record(SelfActionLog.Kind.EXPLORE,"curiosidad","",SelfActionLog.Origin.INDEPENDENT);
        String result = log.activity(ask,0,2000);
        assertTrue(result.contains("acciones:a2"));
        assertFalse(result.contains("encargo"));
        String idle = "¿Qué estuviste haciendo mientras yo no hablaba contigo?";
        assertFalse(log.activity(idle,1100,2000).contains("acciones:"));
        assertTrue(log.activity(idle,900,2000).contains("acciones:a1"));
        assertNull(log.activity("¿Qué puedes hacer?",900,2000));
    }
}
