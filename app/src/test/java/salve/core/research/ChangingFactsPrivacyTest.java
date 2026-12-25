package salve.core.research;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChangingFactsPrivacyTest {
    @Test public void implicitWeatherDoesNotSendPersonalLocationText() {
        assertNull(ResearchConversation.currentInfoTopic("¿Va a llover en mi casa?"));
    }
    @Test public void implicitNewsDoesNotSendPrivateTopic() {
        assertNull(ResearchConversation.currentInfoTopic("¿Qué noticias hay de mi empresa?"));
    }
    @Test public void existingPublicWeatherStillHasSameTopic() {
        assertEquals("tiempo hoy bilbao", ResearchConversation.currentInfoTopic("¿Qué tiempo hace en Bilbao?"));
    }
}
