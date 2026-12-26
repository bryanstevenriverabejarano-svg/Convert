package salve.avatar;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import com.salve.app.R;

/** A short local, non-musical entrance effect. No focus stealing, no volume changes. */
final class AvatarManifestationSound {
    private static volatile SoundPool pool;
    private static volatile int soundId;
    private static volatile boolean ready;
    private static boolean requested;
    private final AvatarManifestationAudioGate gate = new AvatarManifestationAudioGate();
    private int stream;
    static synchronized void prepare(Context context) {
        if (requested) return;
        requested = true;
        try {
            SoundPool created = new SoundPool.Builder().setMaxStreams(1)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .build();
            pool = created;
            created.setOnLoadCompleteListener((sp, id, status) -> {
                if (sp == pool && id == soundId) ready = status == 0;
            });
            soundId = created.load(context.getApplicationContext(), R.raw.salve_manifestation_sfx, 1);
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            SoundPool failed = pool;
            if (failed != null) failed.release();
            pool = null;
            ready = false;
        }
    }
    void follow(Context context, boolean started, float progress) {
        SoundPool current = pool;
        if (!gate.claim(started, progress, ready && current != null)) return;
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            NotificationManager notifications = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (audio == null || audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL
                    || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
                    || (notifications != null && notifications.getCurrentInterruptionFilter()
                    != NotificationManager.INTERRUPTION_FILTER_ALL)) return;
            stream = current.play(soundId, .72f, .72f, 0, 0, 1f);
            android.util.Log.d("SalveManifestation", stream != 0 ? "Entrance sound started" : "Entrance sound unavailable");
        } catch (RuntimeException ignored) {
            // A decorative effect must never block the portrait or conversation.
        }
    }
    void stop() {
        gate.cancel();
        SoundPool current = pool;
        if (current != null && stream != 0) current.stop(stream);
        stream = 0;
    }
}
