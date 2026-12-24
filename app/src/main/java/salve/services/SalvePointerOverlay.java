package salve.services;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

/**
 * El puntero de Salve: una flecha neón con un halo que se desliza hasta donde va a tocar,
 * para que Bryan vea el destino antes de confirmar y el «clic» cuando ocurre.
 *
 * <p>Es solo visual. La ventana no recibe toques (FLAG_NOT_TOUCHABLE) ni foco, no aparece en el
 * árbol de accesibilidad y no lee nada de la pantalla: los toques siguen pasando por los métodos
 * revisados de {@link SalveAccessibilityService}. Se añade solo mientras hay una acción en curso y
 * se quita sola al terminar, para no dejar una capa encima de las apps.
 */
final class SalvePointerOverlay {
    private static final long MOVE_MS = 420L;
    private static final long CLICK_MS = 520L;
    /** Tiempo que el puntero sigue visible tras el último toque o escritura. */
    static final long LINGER_MS = 1600L;
    /** Mientras se revisa una acción, el puntero espera como mucho lo que dura la revisión. */
    static final long REVIEW_MS = 62_000L;

    private final Context context;
    private final WindowManager windowManager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();
    private final Runnable hideRunnable = this::hideNow;
    private PointerView view;
    private ValueAnimator move;
    private ValueAnimator click;
    private float lastX = -1, lastY = -1;

    SalvePointerOverlay(Context context) {
        this.context = context;
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    /** Desliza el puntero hasta (x, y). {@code clickAfter} dibuja la onda del toque al llegar. */
    void pointAt(int x, int y, boolean clickAfter, long visibleMillis) {
        final long expected = generation.incrementAndGet();
        runOnMain(() -> {
            if (expected != generation.get() || !attach()) return;
            main.removeCallbacks(hideRunnable);
            float fromX = lastX < 0 ? x : lastX, fromY = lastY < 0 ? y + view.density * 140 : lastY;
            if (move != null) { move.removeAllListeners(); move.removeAllUpdateListeners(); move.cancel(); }
            if (click != null) { click.removeAllListeners(); click.removeAllUpdateListeners(); click.cancel(); }
            view.ripple = -1f;
            view.alpha = 1f;
            move = ValueAnimator.ofFloat(0f, 1f).setDuration(MOVE_MS);
            move.setInterpolator(new DecelerateInterpolator(1.6f));
            move.addUpdateListener(a -> {
                if (expected != generation.get() || view == null) return;
                float t = (float) a.getAnimatedValue();
                view.x = fromX + (x - fromX) * t;
                view.y = fromY + (y - fromY) * t;
                view.invalidate();
            });
            move.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (clickAfter && expected == generation.get()) pulse(expected);
                }
            });
            lastX = x; lastY = y;
            move.start();
            main.postDelayed(hideRunnable, Math.max(MOVE_MS + CLICK_MS, visibleMillis));
        });
    }

    /** Onda del «clic» en el sitio actual del puntero. */
    private void pulse(long expected) {
        runOnMain(() -> {
            if (expected != generation.get() || view == null) return;
            if (click != null) click.cancel();
            click = ValueAnimator.ofFloat(0f, 1f).setDuration(CLICK_MS);
            click.addUpdateListener(a -> { if (expected == generation.get() && view != null) { view.ripple = (float) a.getAnimatedValue(); view.invalidate(); } });
            click.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (expected == generation.get() && view != null) { view.ripple = -1f; view.invalidate(); }
                }
            });
            click.start();
        });
    }

    /** Toca en (x, y) visualmente: se mueve, hace la onda y se va al cabo de un momento. */
    void tapAt(int x, int y) { pointAt(x, y, true, LINGER_MS); }

    void hideSoon() {
        runOnMain(() -> {
            main.removeCallbacks(hideRunnable);
            main.postDelayed(hideRunnable, LINGER_MS);
        });
    }

    void hideNow() {
        final long expected = generation.incrementAndGet();
        runOnMain(() -> { if (expected == generation.get()) detach(); });
    }

    private boolean attach() {
        if (view != null) return true;
        if (windowManager == null) return false;
        PointerView created = new PointerView(context);
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.START;
        layout.setTitle("Salve · puntero");
        try {
            windowManager.addView(created, layout);
            view = created;
            return true;
        } catch (RuntimeException exception) { return false; }
    }

    private void detach() {
        main.removeCallbacks(hideRunnable);
        if (move != null) { move.removeAllListeners(); move.removeAllUpdateListeners(); move.cancel(); }
        if (click != null) { click.removeAllListeners(); click.removeAllUpdateListeners(); click.cancel(); }
        move = null; click = null;
        if (view != null) {
            try { windowManager.removeView(view); } catch (RuntimeException ignored) { /* ya quitada */ }
            view = null;
        }
        lastX = -1; lastY = -1;
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run(); else main.post(r);
    }

    /** Flecha con borde neón azul (como Vida) y halo; la punta está exactamente en (x, y). */
    private static final class PointerView extends View {
        final float density;
        float x = -1000, y = -1000, alpha = 1f, ripple = -1f;
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();

        PointerView(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setLayerType(LAYER_TYPE_SOFTWARE, null); // BlurMaskFilter necesita capa software
            int neon = Color.rgb(64, 196, 255);
            glow.setColor(neon);
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(6 * density);
            glow.setMaskFilter(new BlurMaskFilter(8 * density, BlurMaskFilter.Blur.NORMAL));
            fill.setColor(Color.argb(235, 8, 10, 18));
            stroke.setColor(neon);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2.2f * density);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            ring.setColor(neon);
            ring.setStyle(Paint.Style.STROKE);
            float d = density;
            // Flecha clásica de cursor, de unos 30 dp de alto.
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 28 * d);
            arrow.lineTo(7 * d, 21 * d);
            arrow.lineTo(12 * d, 31 * d);
            arrow.lineTo(16.5f * d, 29 * d);
            arrow.lineTo(11.5f * d, 19.5f * d);
            arrow.lineTo(21 * d, 19.5f * d);
            arrow.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (x < -500) return;
            if (ripple >= 0f) {
                float r = (10 + 34 * ripple) * density;
                ring.setAlpha((int) (230 * (1f - ripple)));
                ring.setStrokeWidth((4 - 2.5f * ripple) * density);
                canvas.drawCircle(x, y, r, ring);
            }
            int save = canvas.save();
            canvas.translate(x, y);
            glow.setAlpha((int) (170 * alpha));
            canvas.drawPath(arrow, glow);
            canvas.drawPath(arrow, fill);
            canvas.drawPath(arrow, stroke);
            canvas.restoreToCount(save);
        }
    }
}
