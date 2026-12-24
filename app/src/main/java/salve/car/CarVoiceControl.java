package salve.car;
import android.content.Context;
/** Car controls can display state or end a specific authorized voice session. Never start a microphone. */
public final class CarVoiceControl {
    private CarVoiceControl() { }
    public static boolean talk(Context ignored) { return false; }
    public static void end(String session) { salve.services.VoiceForegroundService.end(session); }
}
