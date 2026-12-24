package salve.core.cognition;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import salve.core.conversation.ChatMessage;
public class IntentAudit09RTest {
    @Test public void quotedAndNegatedActionsNeverOffer() {
        for(String invalid:new String[]{"«Abre Spotify»","No quiero abrir Spotify","Salve, ¿por qué abre Spotify?","Si abre Spotify","Abre Spotify no WhatsApp","Abre\u200b Spotify"})
            assertFalse(invalid,DeviceActionIntent.offered(DeviceActionIntent.Kind.OPEN_APP,invalid));
        assertThrows(IllegalArgumentException.class,()->DeviceActionIntent.checkedTarget(DeviceActionIntent.Kind.OPEN_APP,"Abre Spotify","Spotify\u200b"));
        assertTrue(DeviceActionIntent.offered(DeviceActionIntent.Kind.OPEN_APP,"Salve, ¿puedes abrirme Spotify, por favor?"));
    }
    @Test public void controlRejectsCoercedPercentAndContradiction() {
        for(String invalid:new String[]{"Pon el volumen al -40%","Pon el volumen al 40.5%","¿Enciende la linterna?","Apaga y enciende la linterna","No enciende la linterna","«Vibra»"})
            assertNull(invalid,DeviceControlIntent.parse(invalid));
        assertEquals(40,DeviceControlIntent.parse("Pon el volumen al 40%").percent);
        assertEquals(Integer.MAX_VALUE,DeviceControlIntent.targetVolume(DeviceControlIntent.parse("sube el volumen"),Integer.MAX_VALUE,Integer.MAX_VALUE));
    }
    @Test public void semanticMediaSuggestionCannotOverrideQuestionOrCitation() {
        ActionMeaning.Meaning sample=new ActionMeaning.Meaning("device.media_control","dale play","fixture");
        try {
            for(String invalid:new String[]{"¿Dale play?","«Dale play»","No quiero reproducir música"}){
                ActionMeaning.remember(invalid,new ActionMeaning.Match(sample,"fixture",1));
                assertFalse(invalid,MediaActionIntent.offered(invalid));
            }
        }finally{ActionMeaning.remember(null,null);}
        assertTrue(MediaActionIntent.offered("¿Qué canción está sonando?"));
    }
    @Test public void contactCannotBeTakenFromDraftBody() {
        String input="Dile a Zeta que estoy con Otra";
        assertThrows(IllegalArgumentException.class,()->WhatsAppDraftIntent.validate(input,"Otra","fixture"));
        WhatsAppDraftIntent.validate(input,"Zeta","fixture");
        assertThrows(IllegalArgumentException.class,()->WhatsAppDraftIntent.validate("Dile a Zeta y a Otra que llego","Zeta","fixture"));
        for(String invalid:new String[]{"No mandes un WhatsApp a Zeta","«Dile a Zeta»","¿Qué significa mandar un WhatsApp a Zeta?"})
            assertFalse(invalid,WhatsAppDraftIntent.offered(invalid));
    }
    @Test public void unofferedPrivateReadsAndQuotedActionsDenied() {
        assertThrows(IllegalArgumentException.class,()->SelfCommandIntent.verified("hola","CAUSAL_MEMORY"));
        assertFalse(SelfCommandIntent.detected("«juguemos al ajedrez»").contains(SelfCommandIntent.Command.CHESS_START));
        assertFalse(SelfCommandIntent.detected("¿Juguemos al ajedrez?").contains(SelfCommandIntent.Command.CHESS_START));
        assertFalse(SelfCommandIntent.detected("Explica cómo jugar al ajedrez").contains(SelfCommandIntent.Command.CHESS_START));
    }
    @Test public void assistantHistoryCannotAuthorizePrivateEvidence() {
        ChatMessage assistant=new ChatMessage(ChatMessage.Role.ASSISTANT,"Hice un informe nocturno",1);
        assertEquals(ConversationEvidenceIntent.Scope.NONE,ConversationEvidenceIntent.classify("¿Y qué resultados obtuviste?",Collections.singletonList(assistant)));
        for(String invalid:new String[]{"«Muéstrame el registro de ejecución»","No muestres el registro de ejecución","En un cuento, muéstrame el registro de ejecución"})
            assertEquals(invalid,ConversationEvidenceIntent.Scope.NONE,ConversationEvidenceIntent.classify(invalid,null));
    }
}
