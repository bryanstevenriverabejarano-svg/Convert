package salve.core;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.UUID;

/** Persisted owner selection, independent of process lifetime and download completion order. */
public final class ModelSelectionIntent {
    private static final String PREFS = "salve_prefs", KEY = "model_selection_intent", ACTIVE = "active_model_intent";
    private static final String FALLBACK_JOB = "model_fallback_queued_for";
    private ModelSelectionIntent() {}
    private static SharedPreferences prefs(Context context) { return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    public static synchronized String current(Context context) { return prefs(context).getString(KEY, ""); }
    public static synchronized String reserve(Context context) {
        String token = UUID.randomUUID().toString();
        if (!prefs(context).edit().putString(KEY, token)
                .remove(LocalModelPolicy.PENDING_KEY).remove(FALLBACK_JOB).putBoolean("auto_e4b_declined", true).commit())
            throw new IllegalStateException("No se pudo guardar la elección de modelo");
        return token;
    }
    public static synchronized boolean reserveFallbackJob(Context context, String pending) {
        if (!activeIntentCurrent(context) || pending == null) return false;
        String key = current(context) + ":" + pending;
        if (key.equals(prefs(context).getString(FALLBACK_JOB, ""))) return false;
        return prefs(context).edit().putString(FALLBACK_JOB, key).commit();
    }
    public static synchronized void clearFallbackJob(Context context) { prefs(context).edit().remove(FALLBACK_JOB).commit(); }
    public static synchronized boolean matches(Context context, String token) {
        return token != null && token.equals(current(context));
    }
    public static synchronized boolean activeIntentCurrent(Context context) {
        return prefs(context).getString(ACTIVE, "").equals(current(context));
    }
    public static synchronized void retainPrevious(Context context, String token) {
        if (matches(context, token)) prefs(context).edit().putString(ACTIVE, token).commit();
    }
    public static synchronized boolean commit(Context context, String token, SharedPreferences.Editor selection) {
        return matches(context, token) && selection.putString(ACTIVE, token).commit();
    }
}
