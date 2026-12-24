package salve.core.devicecontrol;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import salve.core.conversation.ChatMessage;
import salve.core.web.MediaRequest;
import salve.core.web.SourceList;
import salve.core.NetworkResourcePolicy;
import salve.core.tools.VirtualToolRecipe;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public class Audit04RegressionTest {
    @Test public void settingRejectsHypotheticalsAndVerifiesReadback() {
        assertNull(SystemSetting.parse("¿apaga el wifi?"));
        assertNull(SystemSetting.parse("apaga el wifi y enciende bluetooth"));
        assertNull(SystemSetting.parse("si te digo apaga el wifi"));
        assertEquals(SystemSetting.Verification.MATCHED, SystemSetting.verify(SystemSetting.parse("activa wifi"), "1"));
        assertEquals(SystemSetting.Verification.DIFFERENT, SystemSetting.verify(SystemSetting.parse("activa wifi"), "0"));
        assertEquals(SystemSetting.Verification.UNKNOWN, SystemSetting.verify(SystemSetting.parse("activa wifi"), "3"));
        assertEquals(SystemSetting.Verification.MATCHED, SystemSetting.verify(SystemSetting.parse("Pon el brillo al 40%"), "102"));
    }
    @Test public void wrongNamedEditableNeverFallsBack() {
        assertFalse(ScreenTargetMatcher.match("buscador", Arrays.asList(
                new ScreenTargetMatcher.Candidate("Notas",true,true,1,1,20,20)),true).found());
    }
    @Test public void staleMusicAuthorizationExpires() {
        assertNull(MusicFollowupCommand.parse("Lluvia Cepeda", Arrays.asList(
            new ChatMessage(ChatMessage.Role.USER,"pon música en Spotify",1),
            new ChatMessage(ChatMessage.Role.ASSISTANT,"¿Qué canción quieres?",2),
            new ChatMessage(ChatMessage.Role.USER,"Lluvia Cepeda",120003))));
    }
    @Test public void noFakeYoutubeOrUntrustedEmbeddedHost() {
        assertNull(MediaRequest.videoId("https://example.org/watch?v=abcdefghijk"));
        assertNull(MediaRequest.videoId("/watch?v=abcdefghijkl"));
        assertNull(MediaRequest.videoId("/watch?v=abcdefghijk&v=01234567890"));
        assertEquals("abcdefghijk", MediaRequest.videoId("/watch?v=abcdefghijk"));
        assertFalse(MobileBrowserPolicy.embeddedAllowed("https://youtube.com.example.org/watch"));
        assertTrue(MobileBrowserPolicy.embeddedAllowed("https://m.youtube.com/watch"));
    }
    @Test public void staleBrowserCallbackCannotMarkNewSearchReady() {
        BrowserRecovery b = new BrowserRecovery();
        b.begin("https://www.google.es/search?q=first",true,1);
        long old = b.generation();
        b.begin("https://www.google.es/search?q=second",true,2);
        assertFalse(b.ready(old,"https://www.google.es/search?q=first"));
        assertTrue(b.ready(b.generation(),"https://www.google.es/search?q=second"));
    }
    @Test public void recipeTimeoutCancelsAndIgnoresLateCallback() throws Exception {
        VirtualToolRecipe recipe = VirtualToolRecipe.parse("[{\"tool\":\"ABRIR_APP\",\"paquete\":\"com.sample.app\"}]");
        AtomicReference<Consumer<Boolean>> callback = new AtomicReference<>();
        AtomicReference<VirtualToolRecipe.Outcome> outcome = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        VirtualToolRecipe.Execution exec = new VirtualToolRecipe.Execution(recipe,new VirtualToolRecipe.StepExecutor() {
            @Override public void execute(String json, Consumer<Boolean> complete) { callback.set(complete); }
            @Override public void cancel() { cancelled.set(true); }
        },outcome::set);
        exec.start();
        java.lang.reflect.Method timeout = exec.getClass().getDeclaredMethod("timeOutStep",int.class);
        timeout.setAccessible(true); timeout.invoke(exec,0);
        callback.get().accept(true);
        assertTrue(cancelled.get());
        assertEquals(VirtualToolRecipe.Outcome.TIMEOUT,outcome.get());
    }
}
