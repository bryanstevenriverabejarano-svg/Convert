package salve.core.web;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import salve.core.text.FastText;

/**
 * Puente entre lo que Salve hace y la mini ventana flotante «Salve en directo»: lo que piensa,
 * lo que busca, las páginas que lee y lo que escribe. Es solo visualización; la ventana no tiene
 * acceso a la memoria.
 *
 * <p>Para no competir con el modelo por la RAM, no abre un navegador nuevo si queda poca
 * memoria libre: en ese caso la búsqueda sigue, pero sin ventana.</p>
 */
public final class SearchLive {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("\\[\\[[^\\]]*\\]\\]");

    public interface Listener {
        void onSearch(String query);
        void onReading(String url, String title);
        /** Lo que está haciendo ahora («Pensando qué responderte…»). */
        default void onActivity(String text) { }
        /** Lo que acaba de escribir: la ventana lo teclea letra a letra. */
        default void onTyping(String text) { }
        /** Lo que está escribiendo ahora mismo (cuentos y textos largos, palabra a palabra). */
        default void onDraft(String text) { }
        /** Abre Google Imágenes en la ventana y devuelve las miniaturas que se ven. */
        default void onImages(String subject, ImagesCallback callback) {
            callback.done(java.util.Collections.emptyList(), "esta ventana no sabe mirar imágenes");
        }
        /** Señala en la ventana la miniatura que está mirando (o la elegida). */
        default void onMarkImage(int index, String label, boolean chosen) { }
    }

    /** Miniatura vista en la ventana: imagen (incrustada o recortada de la pantalla) y su texto alternativo. */
    public static final class Thumb {
        public final int index;
        public final String alt, href;
        public final byte[] bytes;
        public Thumb(int index, String alt, String href, byte[] bytes) {
            this.index = index; this.alt = alt == null ? "" : alt; this.href = href == null ? "" : href; this.bytes = bytes==null?null:bytes.clone();
        }
    }

    public interface ImagesCallback {
        /** @param problem por qué no hay miniaturas (null si todo fue bien) */
        void done(java.util.List<Thumb> thumbs, String problem);
    }

    /**
     * Mira Google Imágenes en la ventana en directo, como lo haría una persona, y espera a ver las
     * miniaturas. Bloquea: llámalo fuera del hilo principal.
     * @param why recibe por qué no hubo miniaturas (ventana cerrada, verificación de Google…)
     * @return miniaturas en el orden de la página; vacía si no se pudo
     */
    public static java.util.List<Thumb> lookAtImages(Context context, String subject, long timeoutMs, StringBuilder why) {
        java.util.List<Thumb> none = java.util.Collections.emptyList();
        if (Looper.myLooper() == Looper.getMainLooper()) { note(why, "no se puede esperar en el hilo principal"); return none; }
        if (subject == null || subject.trim().isEmpty() || timeoutMs<=0 || !ownerVerified(context)) return none;
        long identityGeneration=salve.core.identity.IdentityManager.get(context).session().generation();
        if (!enabled(context)) { note(why, "la ventana en directo está desactivada"); return none; }
        Listener current = listener;
        if (current == null) {
            String problem = show(context);
            if (problem != null) { note(why, problem); return none; }
            long until = android.os.SystemClock.elapsedRealtime() + 4000; // el servicio tarda un momento en registrarse
            while ((current = listener) == null && android.os.SystemClock.elapsedRealtime() < until) {
                try { Thread.sleep(150); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); return none; }
            }
            if (current == null) { note(why, "la ventana no llegó a abrirse"); return none; }
        }
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<java.util.List<Thumb>> result = new java.util.concurrent.atomic.AtomicReference<>(none);
        java.util.concurrent.atomic.AtomicReference<String> problem = new java.util.concurrent.atomic.AtomicReference<>();
        Listener target = current;
        long requestGeneration = generation.get();
        java.util.concurrent.atomic.AtomicBoolean accepted = new java.util.concurrent.atomic.AtomicBoolean(true);
        MAIN.post(() -> {
            try {
                if (listener != target || generation.get()!=requestGeneration || !accepted.get() || !sameOwner(context,identityGeneration)) return;
                target.onImages(subject, (thumbs, reason) -> {
                    if (listener != target || generation.get()!=requestGeneration || !sameOwner(context,identityGeneration) || !accepted.compareAndSet(true,false)) return; // llegó tarde: ya se siguió sin ella
                    result.set(thumbs == null ? none : thumbs); problem.set(reason); ready.countDown();
                });
            } catch (RuntimeException failed) { problem.set("la ventana falló al abrir Google Imágenes"); ready.countDown(); }
        });
        try {
            if (!ready.await(Math.min(60_000, Math.max(1000, timeoutMs)), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                accepted.set(false);
                note(why, "Google Imágenes no cargó a tiempo"); return none;
            }
        } catch (InterruptedException stop) { accepted.set(false); Thread.currentThread().interrupt(); return none; }
        if(listener!=target||generation.get()!=requestGeneration||!sameOwner(context,identityGeneration)||!enabled(context))return none;
        if (problem.get() != null) note(why, problem.get());
        return result.get();
    }

    /** Señala en la ventana la miniatura que mira (azul) o la que eligió (verde). */
    public static void markImage(int index, String label, boolean chosen) {
        Listener current = listener;
        if (current != null && index >= 0 && index<12) { long owner=generation.get(); MAIN.post(() -> { if (listener==current && owner==generation.get()) current.onMarkImage(index, "", chosen); }); }
    }

    private static void note(StringBuilder why, String text) {
        if (why != null && text != null && !text.isEmpty()) why.append(why.length() == 0 ? "" : "; ").append(text);
    }

    private static final String PREFS = "salve_web_search";
    private static final String KEY = "live_panel";
    /** Margen de memoria para abrir un WebView (~150-250 MB) sin poner en riesgo el modelo. */
    private static final long MIN_FREE_BYTES = 600L * 1024 * 1024;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Listener listener;
    private static volatile String pendingQuery = "", lastActivity = "";
    private static final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();
    public static void endTurn() { generation.incrementAndGet(); pendingQuery = ""; lastActivity = ""; }
    private static final String PERMISSION_OFFERED = "live_permission_offered";

    private SearchLive() { }

    public static void register(Listener value) {
        listener = value;
        long requestGeneration=generation.incrementAndGet();
        String activity = lastActivity;
        if (value!=null&&!activity.isEmpty()) MAIN.post(() -> { if (listener == value && generation.get()==requestGeneration) value.onActivity(activity); });
    }
    public static void unregister(Listener value) { if (listener == value) { listener = null; endTurn(); } }
    public static boolean panelOpen() { return listener != null; }

    public static boolean enabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    public static void setEnabled(Context context, boolean value) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply();
        if (!value) endTurn();
    }

    public static boolean canShow(Context context) { return Settings.canDrawOverlays(context); }
    private static boolean ownerVerified(Context context) {
        return context!=null && salve.core.identity.IdentityManager.get(context).privateAccess();
    }
    private static boolean sameOwner(Context context,long expected) {
        return ownerVerified(context)&&salve.core.identity.IdentityManager.get(context).session().generation()==expected;
    }

    /** Open a status window before planning, without submitting the user's raw request to a browser. */
    public static String prepare(Context context, boolean foreground) {
        endTurn();
        if (!foreground || !enabled(context) || !ownerVerified(context)) return null;
        lastActivity="Interpretando el objetivo antes de buscar…";
        if (canShow(context)) return show(context);
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (foreground && !prefs.getBoolean(PERMISSION_OFFERED, false)) {
            prefs.edit().putBoolean(PERMISSION_OFFERED, true).apply();
            try {
                context.startActivity(new android.content.Intent(context, salve.presentation.ui.DeviceControlActivity.class)
                        .putExtra(salve.presentation.ui.DeviceControlActivity.EXTRA_PANEL, true)
                        .putExtra(salve.services.MobileWorkspaceService.LIVE, true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Te he abierto el ajuste de la ventana flotante. Confirma el permiso y vuelve: la ventana continuará automáticamente.";
            } catch (RuntimeException unavailable) { /* Android may reject background activity launches. */ }
        }
        return "La búsqueda continúa. Para ver la ventana, di «muestra tus búsquedas» y confirma el permiso de Android.";
    }

    /** Called after the user grants the real system permission. No simulated clicks or permission grants. */
    public static boolean resume(Context context) {
        if (!ownerVerified(context) || !enabled(context) || !canShow(context) || lowMemory(context)) return false;
        return salve.services.MobileWorkspaceService.openLive(context);
    }

    /**
     * Enseña la búsqueda en la mini ventana. Devuelve null si se muestra (o está desactivado) y
     * una explicación breve si no se pudo.
     */
    public static String begin(Context context, String query) {
        if (query == null || query.trim().isEmpty() || !ownerVerified(context) || !enabled(context)) return null;
        pendingQuery = "";
        Listener current = listener;
        final long owner = generation.get();
        if (current != null) { MAIN.post(() -> { if (listener==current && generation.get()==owner) current.onActivity("Búsqueda en curso"); }); return null; }
        if (!canShow(context)) return "Si quieres ver mis búsquedas en directo, di «muestra tus búsquedas» y permite que aparezca sobre otras apps.";
        if (lowMemory(context)) return "No abro la mini ventana ahora: queda poca memoria y la necesito para pensar.";
        return salve.services.MobileWorkspaceService.openLive(context) ? null
                : "Android no me dejó abrir la mini ventana.";
    }

    /** Abre la ventana en directo sin búsqueda. Mismas condiciones que {@link #begin}. */
    public static String show(Context context) {
        if (!ownerVerified(context)||!enabled(context)) return null;
        if (listener != null) return null;
        if (!canShow(context)) return "Para enseñarte lo que hago necesito permiso para aparecer sobre otras apps.";
        if (lowMemory(context)) return "Ahora queda poca memoria libre; abro la ventana cuando tenga más.";
        return salve.services.MobileWorkspaceService.openLive(context) ? null : "Android no me dejó abrir la mini ventana.";
    }

    /** Lo que está haciendo (solo si la ventana está abierta; si no, no cuesta nada). */
    public static void activity(String text) {
        Listener current = listener; long owner = generation.get();
        if (current != null) MAIN.post(() -> { if (listener==current && generation.get()==owner) current.onActivity("Trabajando…"); });
    }

    /** Do not mirror potentially private conversation or generated content to a floating window. */
    public static void typing(String text) { activity("Respuesta"); }
    public static void draft(String text) { activity("Borrador"); }
    public static void reading(String url, String title) { activity("Lectura"); }

    public static boolean lowMemory(Context context) {
        try {
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            return info.lowMemory || info.availMem < MIN_FREE_BYTES;
        } catch (RuntimeException unknown) { return true; }
    }
}
