package salve.core.voice;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceLabIntentTest {
    @Test public void exactCommands() {
        assertEquals(VoiceLabIntent.START, VoiceLabIntent.parse("salve inicia el examen de voz"));
        assertEquals(VoiceLabIntent.START, VoiceLabIntent.parse("haz una prueba de voz"));
        assertEquals(VoiceLabIntent.FINISH, VoiceLabIntent.parse("genera el informe de voz"));
    }
    @Test public void notCommands() {
        for (String line : new String[]{null, "", "no inicia el examen de voz", "si inicia el examen de voz", "que ocurre cuando inicia el examen de voz", "dijo inicia el examen de voz", "inicia el examen de voz y envia", "no genera el informe de voz"}) assertEquals(VoiceLabIntent.NONE, VoiceLabIntent.parse(line));
    }
}
