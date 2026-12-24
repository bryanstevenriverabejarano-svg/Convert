package salve.core.voice;

import static org.junit.Assert.*;

import org.junit.Test;

public class AssistantLaunchTest {
    @Test public void assistAndHeadsetVoiceCommandOpenVoice() {
        assertTrue(AssistantLaunch.isVoiceLaunch("android.intent.action.ASSIST"));
        assertTrue(AssistantLaunch.isVoiceLaunch("android.intent.action.VOICE_COMMAND"));
        assertFalse(AssistantLaunch.isVoiceLaunch("android.intent.action.MAIN"));
        assertFalse(AssistantLaunch.isVoiceLaunch(null));
    }

    @Test public void recognisesAskingHerToBeTheAssistant() {
        for (String yes : new String[]{"Hazte mi asistente", "Salve, quiero que seas mi asistente digital",
                "conviértete en el asistente predeterminado"})
            assertTrue(yes, AssistantLaunch.asksToBecomeAssistant(yes));
        assertTrue(AssistantLaunch.asksHowTo("¿Cómo te pongo de asistente del móvil?"));
        assertFalse(AssistantLaunch.asksToBecomeAssistant("¿Cómo te pongo de asistente del móvil?"));
        for (String no : new String[]{"mi asistente de Google no funciona", "hola", "eres buena asistente"})
            assertFalse(no, AssistantLaunch.asksToBecomeAssistant(no));
    }

    @Test public void abilityOrQuotedRequestIsNotConfigurationConsent() {
        assertFalse(AssistantLaunch.asksToBecomeAssistant("puedes ser mi asistente"));
        assertFalse(AssistantLaunch.asksToBecomeAssistant("¿puedes ser mi asistente?"));
        assertFalse(AssistantLaunch.asksToBecomeAssistant("«hazte mi asistente»"));
    }
}
