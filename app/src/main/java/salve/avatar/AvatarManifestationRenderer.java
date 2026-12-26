package salve.avatar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import java.io.InputStream;

/** Optional local artwork, decoded once at 1/4 resolution. No per-frame bitmaps or network. */
final class AvatarManifestationRenderer {
    private static volatile Bitmap platform;
    private static boolean requested;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect crop = new Rect();
    private final RectF target = new RectF();

    static synchronized void prepare(Context context) {
        if (requested) return;
        requested = true;
        Context app = context.getApplicationContext();
        Thread loader = new Thread(() -> {
            try (InputStream input = app.getAssets().open("avatar/manifestation_platform.png")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 4;
                options.inScaled = false;
                platform = BitmapFactory.decodeStream(input, null, options);
            } catch (Exception | OutOfMemoryError ignored) {
                // Optional effect: the timeline times out into the ordinary portrait.
            }
        }, "salve-manifestation-art");
        loader.start();
    }
    static boolean ready() { return platform != null; }

    /** Draw behind the body. The supplied independent platform is not baked into any pose. */
    void drawPlatform(Canvas canvas, AvatarManifestationTimeline.Frame frame, float h, float spaceBelow) {
        Bitmap bitmap = platform;
        if (bitmap == null || frame.platform <= 0f) return;
        // Original nominal crop [145,545..2005,1095] on a 2048x1536 RGBA source.
        crop.set(145 * bitmap.getWidth() / 2048, 545 * bitmap.getHeight() / 1536,
                2005 * bitmap.getWidth() / 2048, 1095 * bitmap.getHeight() / 1536);
        float halfWidth = h * .35f * (.9f + frame.platform * .1f);
        float depth = halfWidth * 2f * crop.height() / Math.max(1f, crop.width());
        float bottom = Math.max(0f, Math.min(spaceBelow, depth * .24f));
        target.set(-halfWidth, bottom - depth, halfWidth, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(Math.round(frame.platform * 255));
        canvas.drawBitmap(bitmap, crop, target, paint);
        paint.setAlpha(255);
    }

    /** Bounded procedural blue light rings and sparks; follows the reveal edge. */
    void drawEnergy(Canvas canvas, AvatarManifestationTimeline.Frame frame, float h) {
        if (frame.energy <= 0f) return;
        float center = -h * frame.reveal;
        float spread = h * (.06f + .12f * frame.energy);
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 3; i++) {
            float wave = (frame.progress * 4.5f + i / 3f) % 1f;
            float radius = h * (.13f + wave * .22f);
            paint.setColor(0xFF63DBFF);
            paint.setAlpha(Math.round(100 * frame.energy * (1f - wave)));
            paint.setStrokeWidth(Math.max(1f, h * .0025f));
            target.set(-radius, center - radius * .14f, radius, center + radius * .14f);
            canvas.drawOval(target, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 24; i++) {
            float offset = (i * .618034f + frame.progress * 2.2f) % 1f;
            float angle = i * 2.399963f + frame.progress * 5f;
            float x = (float)Math.cos(angle) * h * (.08f + offset * .25f);
            float y = center + (offset - .5f) * spread * 2f;
            float glow = (float)Math.sin(offset * Math.PI);
            paint.setColor(i % 3 == 0 ? 0xFFE7FDFF : 0xFF36BDFF);
            paint.setAlpha(Math.round(175f * frame.energy * glow));
            canvas.drawCircle(x, y, Math.max(1f, h * (.0015f + .002f * glow)), paint);
        }
        paint.setAlpha(255);
    }
}
