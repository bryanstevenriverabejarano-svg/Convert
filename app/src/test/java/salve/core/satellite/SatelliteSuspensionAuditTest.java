package salve.core.satellite;
import static org.junit.Assert.*;
import com.google.gson.JsonObject;
import org.junit.Test;
/** No network, model, UI, account or sensor is initialized by these compatibility boundaries. */
public class SatelliteSuspensionAuditTest {
    @Test public void legacyLinkAndAutoJoinAreInert() {
        SatelliteAutoJoin autoJoin=new SatelliteAutoJoin(null);
        autoJoin.startIfPending(); autoJoin.stop();
        SatelliteLink link=new SatelliteLink(null);
        assertFalse(link.register());
        assertNull(link.heartbeat(true));assertNull(link.heartbeat(false));
        assertFalse(link.serveOnce());
    }
    @Test public void payloadAndFlagsNeverAuthorizeExecution() {
        JsonObject params=new JsonObject();params.addProperty("prompt","fixture");
        SatelliteProtocol.Assignment compute=new SatelliteProtocol.Assignment("fixture","compute",params);
        JsonObject result=SatelliteCompute.execute(null,compute);
        assertDenied(result);assertFalse(result.has("text"));
        JsonObject screen=SatelliteScreen.execute(null,new SatelliteProtocol.Assignment("fixture","screen",params));
        assertDenied(screen);assertFalse(screen.has("screen"));
    }
    @Test public void everyLegacySensorRemainsDeniedDespiteTaskMetadata() {
        for(String kind:new String[]{"location","camera","mic"}) {
            JsonObject params=new JsonObject();params.addProperty("sensor",kind);
            JsonObject out=SatelliteSensors.execute(null,new SatelliteProtocol.Assignment("fixture","sensors",params));
            assertDenied(out); assertFalse(out.has("data"));assertFalse(out.has("lat"));assertFalse(out.has("image"));assertFalse(out.has("audio"));
        }
    }
    private static void assertDenied(JsonObject output){assertEquals("permiso_requerido",output.get("status").getAsString());}
}
