package salve.sketch;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import salve.core.visual.VisualViewport;

/** Independent, local-only full-screen view of a chat drawing. It never writes to the library or restarts the stage. */
public final class SketchViewerDialog extends Dialog {
    private final SketchScene scene;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ZoomSurface surface;
    private final Runnable expiryCheck = new Runnable() {
        @Override public void run() {
            if (!isShowing()) return;
            if (scene.isObservedPreview() && TransientSketchPreview.resolve(scene.key) == null) {
                dismiss();
                return;
            }
            if (scene.isObservedPreview()) main.postDelayed(this, 1000L);
        }
    };

    public SketchViewerDialog(Activity activity, SketchScene scene) {
        this(activity,scene,null);
    }

    /** Optional explicit report action is supplied only by the verified-owner chat controller. */
    public SketchViewerDialog(Activity activity, SketchScene scene,Runnable reportAction) {
        super(activity, android.R.style.Theme_Material_NoActionBar);
        this.scene = scene;
        setOwnerActivity(activity);
        setCancelable(true);
        setCanceledOnTouchOutside(false);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B1628);
        root.setSaveEnabled(false);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(6), dp(8), dp(6));
        TextView title = new TextView(activity);
        title.setText(scene.title);
        title.setTextColor(0xFFD8FBFF);
        title.setTextSize(20);
        title.setMaxLines(2);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = button(activity, "Cerrar");
        close.setOnClickListener(v -> dismiss());
        header.addView(close);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        surface = new ZoomSurface(activity, scene);
        root.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView hint = new TextView(activity);
        hint.setGravity(Gravity.CENTER);
        hint.setText("Pellizca para ampliar · arrastra para explorar");
        hint.setTextColor(0xBBD8FBFF);
        hint.setTextSize(13);
        hint.setPadding(dp(8), dp(4), dp(8), dp(4));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(activity);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(dp(8), dp(2), dp(8), dp(8));
        Button minus = button(activity, "−");
        minus.setContentDescription("Reducir dibujo");
        minus.setOnClickListener(v -> surface.scaleCentered(1f / 1.5f));
        Button reset = button(activity, "Ajustar");
        reset.setContentDescription("Ajustar dibujo a la pantalla");
        reset.setOnClickListener(v -> surface.reset());
        Button plus = button(activity, "+");
        plus.setContentDescription("Ampliar dibujo");
        plus.setOnClickListener(v -> surface.scaleCentered(1.5f));
        controls.addView(minus); controls.addView(reset); controls.addView(plus);
        root.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        if(reportAction!=null) {
            Button report=button(activity,"Informe PDF con este dibujo");
            report.setOnClickListener(v->{dismiss();reportAction.run();});
            root.addView(report,new LinearLayout.LayoutParams(-1,-2));
        }

        setContentView(root);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(0xFF0B1628);
            window.setNavigationBarColor(0xFF0B1628);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    @Override public void show() {
        if (scene.isObservedPreview() && TransientSketchPreview.resolve(scene.key) == null) return;
        super.show();
        Window window = getWindow();
        if (window != null) window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        main.removeCallbacks(expiryCheck);
        if (scene.isObservedPreview()) main.post(expiryCheck);
    }

    @Override public void dismiss() {
        main.removeCallbacks(expiryCheck);
        super.dismiss();
    }

    private Button button(Context context, String text) {
        Button b = new Button(context);
        b.setText(text);
        b.setTextColor(0xFFD8FBFF);
        b.setAllCaps(false);
        b.setMinHeight(dp(48));
        return b;
    }
    private int dp(float d) { return Math.round(d * getContext().getResources().getDisplayMetrics().density); }

    /**
     * Render completed vector strokes, not an enlarged bitmap. The existing painter is used once
     * its cached animation is available, with a vector fallback while preparing it.
     */
    private static final class ZoomSurface extends View {
        private final SketchScene scene;
        private final VisualViewport viewport = new VisualViewport();
        private final SketchPainter painter;
        private final Paint fallback = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path[] paths;
        private final RectF rect = new RectF();
        private final ScaleGestureDetector pinch;
        private final GestureDetector gestures;
        private final float density, inset;
        private boolean multiTouch;
        private int pendingFrames;

        ZoomSurface(Context context, SketchScene scene) {
            super(context);
            this.scene = scene;
            density = getResources().getDisplayMetrics().density;
            inset = 10f * density;
            painter = new SketchPainter(density);
            setContentDescription("Dibujo ampliable: " + scene.title);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setSaveEnabled(false);
            setClickable(true);
            paths = new Path[scene.strokes.size()];
            for (int i = 0; i < paths.length; i++) {
                float[] line = scene.strokes.get(i);
                Path path = new Path();
                if (line.length >= 2) {
                    path.moveTo(line[0], line[1]);
                    for (int j = 2; j + 1 < line.length; j += 2) path.lineTo(line[j], line[j + 1]);
                }
                paths[i] = path;
            }
            fallback.setStyle(Paint.Style.STROKE);
            fallback.setStrokeCap(Paint.Cap.ROUND);
            fallback.setStrokeJoin(Paint.Join.ROUND);
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    viewport.zoomBy(d.getScaleFactor(), d.getFocusX() - inset, d.getFocusY() - inset);
                    invalidate(); return true;
                }
            });
            pinch.setQuickScaleEnabled(false);
            gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (!multiTouch && !pinch.isInProgress()) {
                        viewport.panBy(-dx, -dy); invalidate();
                    }
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (viewport.zoom() > 1.01f) viewport.reset();
                    else viewport.zoomBy(2f, e.getX() - inset, e.getY() - inset);
                    invalidate(); return true;
                }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
            });
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            viewport.resize(w - 2*inset, h - 2*inset, scene.width, scene.height);
        }

        void reset() { viewport.reset(); invalidate(); }
        void scaleCentered(float factor) {
            viewport.zoomBy(factor, getWidth()/2f - inset, getHeight()/2f - inset);
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) multiTouch = false;
            if (event.getPointerCount() > 1) multiTouch = true;
            pinch.onTouchEvent(event);
            gestures.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) multiTouch = false;
            return true;
        }

        @Override public boolean performClick() { super.performClick(); return true; }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (scene.isObservedPreview() && TransientSketchPreview.resolve(scene.key) == null) return;
            rect.set(inset + viewport.left(), inset + viewport.top(), inset + viewport.right(), inset + viewport.bottom());
            if (rect.width() <= 0f || rect.height() <= 0f) return;
            canvas.save();
            canvas.clipRect(inset, inset, getWidth() - inset, getHeight() - inset);
            SketchAnimation animation = Sketches.animation(scene);
            if (animation != null) painter.draw(canvas, animation, 1e6f, rect, 1f, false);
            else {
                SketchRenderFit.Fit fit=SketchRenderFit.fit(rect.left,rect.top,rect.right,rect.bottom,scene.width,scene.height,density,false);
                if(fit==null){canvas.restore();return;}
                float scale=fit.scale;
                canvas.translate(fit.left,fit.top);
                canvas.scale(scale, scale);
                float unit = 1f / Math.max(1e-4f, scale);
                fallback.setColor(0x4636C8FF);
                fallback.setStrokeWidth(SketchRenderFit.GLOW_DP * density * unit);
                for (Path line : paths) canvas.drawPath(line, fallback);
                fallback.setColor(0xFFD8FBFF);
                fallback.setStrokeWidth(SketchRenderFit.CORE_DP * density * unit);
                for (Path line : paths) canvas.drawPath(line, fallback);
                if (pendingFrames++ < 40) postInvalidateDelayed(150);
            }
            canvas.restore();
        }
    }
}
