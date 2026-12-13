package salve.core.cognition;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import salve.core.conversation.ChatMessage;

/** «Dale», «ponla», «léemelo»: se entienden por lo que acaba de pasar o por la app que hay delante. */
public class ContextualIntentTest {
    private static ChatMessage user(String s) { return new ChatMessage(ChatMessage.Role.USER, s, 0); }
    private static ChatMessage salve(String s) { return new ChatMessage(ChatMessage.Role.ASSISTANT, s, 0); }

    @Test public void daleAfterAMusicRequestRepeatsThatRequest() {
        List<ChatMessage> h = Arrays.asList(user("salve pon música en Spotify"),
                salve("Solicité reproducir tu música en Spotify."), user("dale"));
        assertEquals("salve pon música en Spotify", ContextualIntent.resolve("dale", h, null));
        assertEquals("salve pon música en Spotify", ContextualIntent.resolve("venga, ponla", h, "com.spotify.music"));
    }

    @Test public void daleWithSpotifyInFrontIsPlay() {
        List<ChatMessage> h = Arrays.asList(user("hola"), salve("hola"), user("dale"));
        assertEquals("dale play", ContextualIntent.resolve("Salve, dale", h, "com.spotify.music"));
        assertNull("sin música ni Spotify, «dale» no significa nada claro", ContextualIntent.resolve("dale", h, "com.whatsapp"));
    }

    @Test public void aNewerOrderBreaksTheReference() {
        List<ChatMessage> h = Arrays.asList(user("pon música en Spotify"), salve("..."),
                user("llama a mamá"), salve("¿Llamo a mamá?"), user("dale"));
        assertNull(ContextualIntent.resolve("dale", h, null));
    }

    @Test public void readThisUsesTheAppInFront() {
        List<ChatMessage> h = Arrays.asList(user("léemelo"));
        assertEquals("léeme la pantalla", ContextualIntent.resolve("léemelo", h, "com.android.chrome"));
        assertEquals("léeme la pantalla", ContextualIntent.resolve("¿qué pone aquí?", h, "com.android.chrome"));
        assertNull(ContextualIntent.resolve("léemelo", h, null));
    }

    @Test public void longOrUnrelatedSentencesAreLeftToTheModel() {
        List<ChatMessage> h = Arrays.asList(user("x"));
        assertNull(ContextualIntent.resolve("dale una vuelta a la idea del gacha que te conté", h, "com.spotify.music"));
        assertNull(ContextualIntent.resolve("¿cómo estás?", h, "com.spotify.music"));
    }
}
