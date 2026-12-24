package salve.devices;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import java.util.List;

/**
 * La música que suena en otra app (Spotify primero). Con «Acceso a notificaciones» habla con su
 * reproductor directamente, como el Asistente: play/pausa/siguiente, «qué suena» y buscar-y-reproducir
 * de verdad. Sin ese permiso, play/pausa/siguiente van como el botón de unos auriculares a Spotify.
 * Nunca toca las sesiones de la propia Salve.
 */
public final class MusicController {
    private static final String TAG = "Salve/Musica";

    private MusicController() { }

    /** ¿Tiene Salve «Acceso a notificaciones» (lo que deja ver y controlar la música)? */
    public static boolean hasAccess(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) return false;
        ComponentName expected = new ComponentName(context, salve.services.SalveMusicListener.class);
        for (String token : enabled.split(":")) if (expected.equals(ComponentName.unflattenFromString(token))) return true;
        return false;
    }

    /** Abre el ajuste para conceder el acceso (solo con el móvil en la mano, nunca conduciendo). */
    public static boolean openAccessSettings(Context context) {
        Intent detail = Build.VERSION.SDK_INT >= 30
                ? new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            new ComponentName(context, salve.services.SalveMusicListener.class).flattenToString())
                : new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        try { context.startActivity(detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (RuntimeException unavailable) {
            try {
                context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (RuntimeException none) { return false; }
        }
    }

    /** Select a unique active external player; never guess among multiple candidates. */
    static MediaController controller(Context context) { return controller(context, null); }

    private static MediaController controller(Context context, String packageName) {
        if (!hasAccess(context)) return null;
        try {
            MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
            if (manager == null) return null;
            List<MediaController> sessions = manager.getActiveSessions(
                    new ComponentName(context, salve.services.SalveMusicListener.class));
            MediaController only = null, playing = null;
            int eligible = 0, active = 0;
            for (MediaController c : sessions) {
                if (context.getPackageName().equals(c.getPackageName())
                        || packageName != null && !packageName.equals(c.getPackageName())) continue;
                only = c; eligible++;
                PlaybackState state = c.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) { playing = c; active++; }
            }
            return active == 1 ? playing : active == 0 && eligible == 1 ? only : null;
        } catch (RuntimeException denied) { return null; }
    }

    public static boolean play(Context context) { return request(context, 0); }
    public static boolean pause(Context context) { return request(context, 1); }
    public static boolean next(Context context) { return request(context, 2); }
    public static boolean previous(Context context) { return request(context, 3); }
    /** true means a single targeted transport request, not confirmed playback. */
    private static boolean request(Context context, int operation) {
        MediaController c = controller(context);
        if (c == null || !hasAccess(context)) return false;
        try {
            switch (operation) {
                case 0: c.getTransportControls().play(); break;
                case 1: c.getTransportControls().pause(); break;
                case 2: c.getTransportControls().skipToNext(); break;
                case 3: c.getTransportControls().skipToPrevious(); break;
                default: return false;
            }
            return true;
        } catch (RuntimeException refused) { return false; }
    }

    /** «Título», de «Artista» de lo que suena; null si no se puede saber. */
    public static String nowPlaying(Context context) {
        MediaController c = controller(context);
        if (c == null) return null;
        MediaMetadata m = c.getMetadata();
        if (m == null) return null;
        String title = text(m, MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) title = text(m, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if (title == null) return null;
        String artist = text(m, MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null) artist = text(m, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        PlaybackState state = c.getPlaybackState();
        boolean paused = state == null || state.getState() != PlaybackState.STATE_PLAYING;
        return "«" + title + "»" + (artist == null ? "" : ", de " + artist) + (paused ? " (en pausa)" : "");
    }

    /**
     * Buscar y reproducir de verdad en el reproductor de Spotify (como el Asistente). Solo si ya hay
     * reproductor de Spotify y permiso; si no, false y se usa el camino de siempre (abrir Spotify).
     */
    public static boolean playFromSearch(Context context, String query, Bundle extras) {
        MediaController c = controller(context, PhoneActions.SPOTIFY);
        if (c == null || !hasAccess(context)) return false;
        try { c.getTransportControls().playFromSearch(query, extras == null ? new Bundle() : extras); return true; }
        catch (RuntimeException refused) { return false; }
    }

    private static String text(MediaMetadata m, String key) {
        CharSequence v = m.getText(key);
        String s = v == null ? null : v.toString().trim();
        return s == null || s.isEmpty() ? null : s;
    }
}
