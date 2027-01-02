package salve.avatar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shared, asynchronously decoded RGBA sprites. No WebView, network or 3D dependencies.
 * Dibuja la versión del cuerpo elegida en {@link AvatarBodyVersions} (avatar/realistic por defecto).
 * Una versión con solo base.png usa su cuerpo vivo para todas las posturas.
 */
final class RealisticSpriteRenderer {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-z0-9_]{1,40}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("base|base_hd|views|view_hd_0[2-8]|turn_g[1-4]|walk|walk_inbetween|wave|bend|dance|poses|sleep|wake");

    private static final class Sheet {
        final Bitmap bitmap;
        final Rect[] frames;
        final float[] referenceHeights;
        final float anchorX;
        final AvatarTurnGeometry turnGeometry;
        Sheet(Bitmap bitmap, Rect[] frames, float[] referenceHeights, float anchorX) {
            this(bitmap,frames,referenceHeights,anchorX,null);
        }
        Sheet(Bitmap bitmap, Rect[] frames, float[] referenceHeights, float anchorX, AvatarTurnGeometry turnGeometry) {
            this.bitmap = bitmap; this.frames = frames; this.referenceHeights = referenceHeights; this.anchorX=anchorX;
            this.turnGeometry=turnGeometry;
        }
    }
    /** Vistas que esperan a que termine de cargar cualquier cuerpo (o a que cambie la versión). */
    private static final List<Runnable> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<String, Assets> LOADED = new HashMap<>();
    private static boolean versionHooked;

    private static void notifyChanged() { for (Runnable listener : LISTENERS) listener.run(); }

    private static final class Assets {
        final String folder;
        volatile Map<String, Sheet> sheets;
        volatile float uprightEnvelope;
        /** Capa viva del cuerpo astral (opcional: sin ella se dibuja el PNG tal cual). */
        volatile Astral astral;
        Assets(Context context, String folder) {
            this.folder = folder;
            Handler main = new Handler(Looper.getMainLooper());
            ExecutorService worker = Executors.newSingleThreadExecutor();
            worker.execute(() -> {
                Map<String, Sheet> ready = new HashMap<>();
                try {
                    JSONObject root = readJson(context, "avatar/" + folder + "/manifest.json");
                    JSONObject manifest = root.getJSONObject("sheets");
                    if (!manifest.has("base")) throw new java.io.IOException("Sprite base ausente en " + folder);
                    loadSheets(context, folder, manifest, ready, true);
                    // Una variante (otro pecho, otra base) toma el resto de hojas de su cuerpo principal.
                    String parent = root.optString("extends", "");
                    if (REGEX_1.matcher(parent).matches() && !parent.equals(folder))
                        loadSheets(context, parent, readJson(context, "avatar/" + parent + "/manifest.json")
                                .getJSONObject("sheets"), ready, false);
                    if (ready.containsKey("wake")) loadWakeRepairs(context,ready);
                    // The corrected authored front is retained at its native resolution in assets.
                    // Its decoded 1024x1536 texture replaces the old logical base only when the
                    // existing rig coordinate system matches exactly. No inherited variant sees it.
                    boolean selectedFront=false;
                    Sheet correctedFront = ready.remove("base_hd");
                    if (correctedFront != null) {
                        Sheet legacy = ready.get("base");
                        if (legacy != null && AvatarTurn.compatibleFrontTexture(
                                legacy.bitmap.getWidth(), legacy.bitmap.getHeight(),
                                correctedFront.bitmap.getWidth(), correctedFront.bitmap.getHeight())
                                && legacy.frames.length == 1 && correctedFront.frames.length == 1
                                && correctedFront.anchorX == .5f) {
                            ready.put("base", correctedFront);
                            selectedFront=true;
                            legacy.bitmap.recycle();
                        } else {
                            correctedFront.bitmap.recycle();
                        }
                    }
                    JSONObject front=manifest.optJSONObject("base_hd");
                    boolean calibratedFront=front!=null && AvatarFrontCalibration.applies(folder,front.optString("calibration"),
                            front.optString("sha256"),selectedFront);
                    Astral living = loadAstral(context, folder, ready.get("base"),calibratedFront);
                    float envelope=turnEnvelope(ready);
                    main.post(() -> { uprightEnvelope=envelope; sheets = ready; astral = living; notifyChanged(); });
                } catch (Exception | OutOfMemoryError error) {
                    for (Sheet sheet : ready.values()) sheet.bitmap.recycle();
                    Log.e("SalveSprites", "No se pudieron cargar los sprites; se conserva el respaldo ilustrado", error);
                } finally { worker.shutdown(); }
            });
        }
    }
    private static JSONObject readJson(Context context, String path) throws Exception {
        try (InputStream input = context.getAssets().open(path)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return new JSONObject(bytes.toString("UTF-8"));
        }
    }

    /** Four individually authored repairs shared with the gallery. Decode at half resolution on mobile. */
    private static void loadWakeRepairs(Context context, Map<String, Sheet> ready) {
        for(int i=2;i<=5;i++){
            Bitmap bitmap=null;
            try(InputStream input=context.getAssets().open(WakeRepairFrames.asset(i))){
                BitmapFactory.Options options=new BitmapFactory.Options(); options.inScaled=false; options.inSampleSize=2;
                bitmap=BitmapFactory.decodeStream(input,null,options);
                if(bitmap==null||bitmap.getWidth()!=512||bitmap.getHeight()!=768||!bitmap.hasAlpha())
                    throw new java.io.IOException("Invalid repaired wake frame "+i);
                ready.put(WakeRepairFrames.sheet(i),new Sheet(bitmap,new Rect[]{new Rect(0,0,512,768)},
                        new float[]{WakeRepairFrames.referenceHeight(i)/2f},.5f));
                bitmap=null;
            }catch(Exception|OutOfMemoryError failure){
                Log.w("SalveSprites","Wake repair unavailable; using retained adjacent frame",failure);
            }finally{if(bitmap!=null)bitmap.recycle();}
        }
    }
    /** Carga las hojas del manifiesto de {@code folder} que aún no estén en {@code ready}. */
    private static void loadSheets(Context context, String folder, JSONObject manifest, Map<String, Sheet> ready, boolean includeHd) throws Exception {
        for (java.util.Iterator<String> names = manifest.keys(); names.hasNext(); ) {
            String name = names.next();
            if (!REGEX_2.matcher(name).matches()) continue;
            if (ready.containsKey(name)) continue;
            boolean hd=AvatarTurn.isAuthoredHd(name);
            boolean preview=AvatarBodyVersions.BABEL.equals(folder) || AvatarBodyVersions.BABEL_LOOK.equals(folder);
            if(hd&&!includeHd)continue; // do not apply a new body's art to another variant
            JSONObject spec = manifest.getJSONObject(name);
            // Cada giro original es 1024x1536; decodificar a la mitad conserva detalle
            // para Canvas y evita gastar 24 MiB de RAM en solo cuatro giros.
            int sample = hd?AvatarTurn.hdDecodeSample(spec.getInt("width"),spec.getInt("height")):
                    name.startsWith("turn_g") ? 2 : 1;
            Bitmap bitmap = null;
            JSONObject alternate = "realistic".equals(folder) && name.matches("view_hd_0[78]")
                    ? spec.optJSONObject("alternate") : null;
            if (alternate != null) {
                bitmap = loadAlternateView(context, folder, name, alternate);
                if (bitmap != null) {
                    spec = alternate;
                    sample = 1;
                }
            }
            if (bitmap == null) try (InputStream file = context.getAssets().open("avatar/" + folder + "/" + name + ".png")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inSampleSize = sample;
                options.inMutable = sample == 1 && spec.has("eyeOverlay") && "realistic".equals(folder) && name.matches("view_hd_0[234678]");
                bitmap = BitmapFactory.decodeStream(file, null, options);
            }
            if (bitmap == null) throw new java.io.IOException("Missing sprite " + name);
            // Add immediately so any validation failure also releases this bitmap.
            JSONArray regions = spec.getJSONArray("frames");
            Rect[] frames = new Rect[regions.length()];
            float[] referenceHeights = new float[regions.length()];
            float anchorX=(hd||preview)?(float)spec.optDouble("anchorX",.5):.5f;
            ready.put(name,new Sheet(bitmap,frames,referenceHeights,anchorX));
            AvatarTurnGeometry turnGeometry = null;
            JSONObject geometry = (hd && "realistic".equals(folder) || preview) ? spec.optJSONObject("turnGeometry") : null;
            if(geometry!=null && AvatarTurnGeometry.COLLECTION.equals(geometry.optString("collection"))) {
                turnGeometry=new AvatarTurnGeometry(spec.getInt("width"),spec.getInt("height"),
                        geometry.getInt("opaqueTop"),geometry.getInt("opaqueBottom"),
                        geometry.getInt("visibleLeft"),geometry.getInt("visibleRight"),
                        (float)geometry.getDouble("footCenterX"),anchorX);
            }
            ready.put(name, new Sheet(bitmap, frames, referenceHeights, anchorX,turnGeometry));
            if(!Float.isFinite(anchorX)||anchorX<.35f||anchorX>.65f)
                throw new java.io.IOException("Invalid sprite anchor "+name);
            if (bitmap.getWidth() != spec.getInt("width") / sample
                    || bitmap.getHeight() != spec.getInt("height") / sample
                    || !bitmap.hasAlpha()) throw new java.io.IOException("Invalid sprite " + name);
            for (int i = 0; i < frames.length; i++) {
                JSONArray r = regions.getJSONArray(i);
                frames[i] = new Rect(r.getInt(0) / sample, r.getInt(1) / sample,
                        r.getInt(2) / sample, r.getInt(3) / sample);
                referenceHeights[i] = (float)spec.getJSONArray("frameHeights").getDouble(i) / sample;
                if (!Float.isFinite(referenceHeights[i]) || referenceHeights[i] <= 0)
                    throw new java.io.IOException("Invalid sprite scale " + name);
                if (frames[i].isEmpty() || frames[i].left < 0 || frames[i].top < 0
                        || frames[i].right > bitmap.getWidth() || frames[i].bottom > bitmap.getHeight())
                    throw new java.io.IOException("Invalid sprite region " + name);
            }
            if(hd){
                if(frames.length!=1||frames[0].left!=0||frames[0].top!=0
                    ||frames[0].width()!=bitmap.getWidth()||frames[0].height()!=bitmap.getHeight()
                    ||Math.abs(referenceHeights[0]-bitmap.getHeight())>.01f)
                    throw new java.io.IOException("Invalid individual HD view "+name);
                applyEyeOverlay(context, folder, name, spec, bitmap, sample);
                int height=AvatarTurn.hdDisplayHeight(bitmap.getHeight());
                if(height<bitmap.getHeight()){
                    int width=Math.max(1,Math.round(bitmap.getWidth()*(height/(float)bitmap.getHeight())));
                    Bitmap scaled=Bitmap.createScaledBitmap(bitmap,width,height,true);
                    if(scaled!=bitmap){
                        ready.put(name,new Sheet(scaled,new Rect[]{new Rect(0,0,width,height)},new float[]{height},anchorX,turnGeometry));
                        bitmap.recycle();
                    }
                }
            }
        }
    }

    /** Prefer the two authored opposite views; decode just one texture per angle. */
    private static Bitmap loadAlternateView(Context context, String folder, String name, JSONObject spec) {
        Bitmap bitmap = null;
        try {
            String filename = spec.getString("file");
            if (!filename.equals(name + "_new.png") || spec.getInt("width") != 1024
                    || spec.getInt("height") != 1536 || !Float.isFinite((float)spec.getDouble("anchorX"))
                    || spec.getDouble("anchorX") < .35 || spec.getDouble("anchorX") > .65
                    || spec.getJSONArray("frames").length() != 1
                    || spec.getJSONArray("frameHeights").length() != 1
                    || spec.getJSONArray("frameHeights").getInt(0) != 1536)
                throw new java.io.IOException("Invalid alternate view geometry");
            JSONArray region = spec.getJSONArray("frames").getJSONArray(0);
            if (region.length() != 4 || region.getInt(0) != 0 || region.getInt(1) != 0
                    || region.getInt(2) != 1024 || region.getInt(3) != 1536)
                throw new java.io.IOException("Invalid alternate frame");
            try (InputStream input = context.getAssets().open("avatar/" + folder + "/" + filename)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                bitmap = BitmapFactory.decodeStream(input, null, options);
            }
            if (bitmap == null || bitmap.getWidth() != 1024 || bitmap.getHeight() != 1536 || !bitmap.hasAlpha())
                throw new java.io.IOException("Invalid alternate pixels");
            return bitmap;
        } catch (Exception | OutOfMemoryError error) {
            if (bitmap != null) bitmap.recycle();
            Log.w("SalveSprites", "Se conserva la vista anterior: " + name, error);
            return null;
        }
    }
    /** Local authored eye correction; replace only the validated small rectangle before HD scaling. */
    private static void applyEyeOverlay(Context context, String folder, String name,
            JSONObject spec, Bitmap bitmap, int sample) {
        JSONObject overlay = spec.optJSONObject("eyeOverlay");
        if (overlay == null || !"realistic".equals(folder) || !name.matches("view_hd_0[234678]")
                || sample != 1 || !bitmap.isMutable()) return;
        Bitmap patch = null;
        try {
            String filename = overlay.getString("file");
            int x = overlay.getInt("x"), y = overlay.getInt("y");
            int w = overlay.getInt("width"), h = overlay.getInt("height");
            if (!filename.equals(name + "_eyes.png") || x < 0 || y < 0
                    || w <= 0 || h <= 0 || w > 256 || h > 160
                    || (long)x + w > bitmap.getWidth() || (long)y + h > bitmap.getHeight())
                throw new java.io.IOException("Invalid eye overlay geometry");
            try (InputStream input = context.getAssets().open("avatar/" + folder + "/" + filename)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                patch = BitmapFactory.decodeStream(input, null, options);
            }
            if (patch == null || patch.getWidth() != w || patch.getHeight() != h || !patch.hasAlpha())
                throw new java.io.IOException("Invalid eye overlay pixels");
            int[] pixels = new int[w * h], original = new int[w * h];
            patch.getPixels(pixels, 0, w, 0, 0, w, h);
            bitmap.getPixels(original, 0, w, x, y, w, h);
            for (int i = 0; i < pixels.length; i++) {
                if ((pixels[i] >>> 24) != (original[i] >>> 24))
                    throw new java.io.IOException("Eye overlay would alter the silhouette");
            }
            bitmap.setPixels(pixels, 0, w, x, y, w, h);
        } catch (Exception | OutOfMemoryError error) {
            // A missing or malformed optional correction never invalidates the original sprite.
            Log.w("SalveSprites", "Se conserva la vista original: " + name, error);
        } finally {
            if (patch != null) patch.recycle();
        }
    }
    private static final class Astral {
        final AstralBodyRig rig;
        final Bitmap eyes, glow, headphonesGlow;
        /** Bocas dibujadas para hablar (null si esta versión no tiene). */
        final Bitmap mouth;
        Astral(AstralBodyRig rig, Bitmap eyes, Bitmap glow, Bitmap mouth, Bitmap headphonesGlow) {
            this.rig = rig; this.eyes = eyes; this.glow = glow; this.mouth = mouth;
            this.headphonesGlow = headphonesGlow;
        }
    }

    private static Bitmap featherEyes(Bitmap source,AstralBodyRig rig) {
        int w=rig.eyeRight-rig.eyeLeft,h=rig.eyeBottom-rig.eyeTop;
        if(source.getWidth()!=w || source.getHeight()!=h*2)return source;
        int[] pixels=new int[w*h*2];
        source.getPixels(pixels,0,w,0,0,w,h*2);
        for(int y=0;y<h*2;y++)for(int x=0;x<w;x++){
            int i=y*w+x,a=AvatarFrontCalibration.eyeAlpha(pixels[i]>>>24,x,y%h,w,h);
            pixels[i]=(pixels[i]&0xffffff)|(a<<24);
        }
        return Bitmap.createBitmap(pixels,w,h*2,Bitmap.Config.ARGB_8888);
    }

    private static Bitmap frontGlow(Bitmap source,AstralBodyRig rig) {
        int w=source.getWidth()/2,h=source.getHeight()/2;
        Bitmap sampled=Bitmap.createScaledBitmap(source,w,h,true);
        try {
            int[] pixels=new int[w*h];
            sampled.getPixels(pixels,0,w,0,0,w,h);
            int[] glow=AvatarFrontCalibration.glowMask(pixels,w,h,rig.eyeLeft,rig.eyeTop,rig.eyeRight,rig.eyeBottom);
            return Bitmap.createBitmap(glow,w,h,Bitmap.Config.ARGB_8888);
        } finally { if(sampled!=source)sampled.recycle(); }
    }
    private static Astral loadAstral(Context context, String folder, Sheet base,boolean calibratedFront) {
        if (base == null) return null;
        try (InputStream input = context.getAssets().open("avatar/" + folder + "/astral.json")) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192]; int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            AstralBodyRig rig = AstralBodyRig.parse(bytes.toString("UTF-8"),calibratedFront);
            if (rig.width != base.bitmap.getWidth() || rig.height != base.bitmap.getHeight()) return null;
            Bitmap eyes = decode(context, "avatar/" + folder + "/astral_eyes.png");
            Bitmap glow = calibratedFront ? null : decode(context, "avatar/" + folder + "/astral_glow.png");
            if (eyes == null || (!calibratedFront && glow == null)) {
                if (eyes != null) eyes.recycle();
                if (glow != null) glow.recycle();
                return null;
            }
            // Keep the approved PNG and both old atlas files untouched. Only the current
            // frontal's animation layers are aligned and calculated at load time.
            if(calibratedFront) {
                try {
                    Bitmap adjusted=featherEyes(eyes,rig);
                    if(adjusted!=eyes){eyes.recycle();eyes=adjusted;}
                    glow=frontGlow(base.bitmap,rig);
                } catch(RuntimeException | OutOfMemoryError unavailable) {
                    Log.w("SalveSprites","No se pudieron calibrar todas las capas de la frontal; se omite la luz no alineada.",unavailable);
                }
            }
            Bitmap mouth = null;
            if (rig.mouthFrames > 0) {
                try { mouth = decode(context, "avatar/" + folder + (rig.mouthFrames == 4 ? "/astral_mouth_b1234.png"
                        : rig.mouthFrames == 3 ? "/astral_mouth_h123.png" : "/astral_mouth.png")); }
                catch (java.io.IOException missing) { mouth = null; }
                int frameHeight = rig.mouthBottom - rig.mouthTop;
                if (mouth != null && (mouth.getWidth() != rig.mouthRight - rig.mouthLeft
                        || mouth.getHeight() != frameHeight * rig.mouthFrames)) mouth = null;
            }
            return new Astral(rig, eyes, glow, mouth, loadHeadphonesGlow(folder, rig, glow));
        } catch (Exception | OutOfMemoryError error) {
            Log.w("SalveSprites", "Cuerpo astral sin capa viva; se dibuja la ilustración fija", error);
            return null;
        }
    }

    private static Bitmap decode(Context context, String path) throws java.io.IOException {
        try (InputStream file = context.getAssets().open(path)) {
            BitmapFactory.Options options = new BitmapFactory.Options(); options.inScaled = false;
            return BitmapFactory.decodeStream(file, null, options);
        }
    }

    /** Only the validated frontal current body has known earpiece positions. No guessed overlay on other sprites. */
    private static Bitmap loadHeadphonesGlow(String folder, AstralBodyRig rig, Bitmap glow) {
        if (glow == null || !AvatarBodyVersions.CURRENT.equals(folder) || rig.width != 1024 || rig.height != 1536
                || glow.getWidth() != 512 || glow.getHeight() != 768) return null;
        try {
            int width = glow.getWidth(), height = glow.getHeight();
            int[] pixels = new int[width * height];
            glow.getPixels(pixels, 0, width, 0, 0, width, height);
            if (!ListeningHeadphonesMask.restrict(pixels, width, height)) return null;
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            // Preserve the approved body and ordinary energy animation on low memory.
            return null;
        }
    }

    private final Context context;
    private final AvatarTurn turn = new AvatarTurn();
    private final PoseTransition transition = new PoseTransition();
    /** Desde cuándo duerme y cuándo se despertó (uptime en ms; −1 si no). */
    private long sleepSince = -1, wakeAt = -1;
    private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mouthPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** Apertura de la boca (0..1) y reloj del fotograma: los pone draw() antes de dibujar el cuerpo vivo. */
    private float mouthOpen, talkClock;
    private boolean talking;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF destination = new RectF();
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect eyeSource = new Rect();
    private final RectF eyeDestination = new RectF();
    private final android.graphics.Path ring = new android.graphics.Path();
    private float[] vertices;
    /** Desplazamiento del relieve en la cara: ojos y boca lo siguen. */
    private final float[] faceShift = new float[2];
    private static final android.graphics.ColorFilter CIRCUIT =
            new android.graphics.PorterDuffColorFilter(0xFFA6F4FF, android.graphics.PorterDuff.Mode.SRC_IN);
    private static final android.graphics.ColorFilter WAVE =
            new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
    /** Cian brillante de la luz que recorre las líneas. */
    private static final android.graphics.ColorFilter FLOW =
            new android.graphics.PorterDuffColorFilter(0xFFB8FBFF, android.graphics.PorterDuff.Mode.SRC_IN);
    private final Paint flowMask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] flowColors = new int[48];
    private final float[] flowStops = new float[48];

    RealisticSpriteRenderer(Context context) {
        this.context = context.getApplicationContext();
        flowMask.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
        for (int i = 0; i < flowStops.length; i++) flowStops[i] = i / (float) (flowStops.length - 1);
        synchronized (RealisticSpriteRenderer.class) {
            if (!versionHooked) {
                versionHooked = true;
                // Al cambiar de versión en el Vestuario, las vistas piden el cuerpo nuevo en su siguiente fotograma.
                AvatarBodyVersions.addListener(() -> new Handler(Looper.getMainLooper()).post(RealisticSpriteRenderer::notifyChanged));
            }
        }
        assets();
    }

    /** El cuerpo de la versión elegida; se carga la primera vez y se suelta el de la versión anterior. */
    private Assets assets() {
        String folder = AvatarBodyVersions.selected(context);
        synchronized (RealisticSpriteRenderer.class) {
            Assets current = LOADED.get(folder);
            if (current == null) {
                LOADED.clear(); // sin recycle(): otra vista aún podría estar dibujando el anterior
                current = new Assets(context, folder);
                LOADED.put(folder, current);
            }
            return current;
        }
    }
    boolean hasReadyBody() {
        Map<String, Sheet> sheets = assets().sheets;
        return sheets != null && sheets.containsKey("base");
    }
    static boolean supports(AvatarDesignSpec design) {
        return "core".equals(design.template) && design.palette == AvatarDesignSpec.Palette.ORIGINAL
                && design.pattern == AvatarDesignSpec.Pattern.NONE;
    }
    void addListener(Runnable listener) { if (!LISTENERS.contains(listener)) LISTENERS.add(listener); }
    void removeListener(Runnable listener) { LISTENERS.remove(listener); }
    /** Girarla con el dedo: {@code turns} = vueltas acumuladas del arrastre (1 = 360°). */
    void grabRotate(float turns) { turn.grab(turns); }
    /** Soltar: vuelve sola al frente. */
    void releaseRotate() { turn.release(); }
    /** ¿Se la está girando con el dedo ahora mismo? */
    boolean grabbed() { return turn.grabbed(); }
    /** Activate normalization only when all eight explicitly authored views loaded correctly. */
    private static float turnEnvelope(Map<String,Sheet> sheets) {
        float envelope=0f;
        for(int i=0;i<8;i++){
            Sheet member=sheets.get(i==0?"base":"view_hd_0"+(i+1));
            if(member==null || member.turnGeometry==null)return 0f;
            envelope=Math.max(envelope,member.turnGeometry.normalizedEnvelope);
        }
        return envelope;
    }

    boolean drawView(Canvas canvas, int index, float width, float height) {
        Assets assets = assets();
        Map<String, Sheet> sheets = assets.sheets;
        if (sheets == null || width <= 0 || height <= 0) return false;
        String name=AvatarTurn.viewSheet(index,sheets.keySet());
        Sheet sheet = sheets.get(name);
        if (sheet == null) { sheet = sheets.get("base"); name="base"; index = 0; } // versión sin vistas giradas
        Rect source = sheet.frames["views".equals(name)?Math.max(0,Math.min(sheet.frames.length-1,index)):0];
        float envelope=assets.uprightEnvelope;
        if(envelope>0 && sheet.turnGeometry!=null) {
            AvatarTurnGeometry.Placement p=sheet.turnGeometry.gallery(width,height,envelope);
            destination.set(p.left,p.top,p.right,p.bottom);
            canvas.drawBitmap(sheet.bitmap,source,destination,paint);
            return true;
        }
        float scale = Math.min(width / (source.width()*AvatarTurn.anchorEnvelope(sheet.anchorX)), height / source.height()) * .94f;
        float w = source.width() * scale, h = source.height() * scale;
        destination.set(width/2-w*sheet.anchorX, (height - h) / 2, width/2+w*(1-sheet.anchorX), (height + h) / 2);
        canvas.drawBitmap(sheet.bitmap, source, destination, paint);
        return true;
    }
    boolean draw(Canvas canvas, AvatarState state, AvatarMotion.Snapshot motion, float height,
                 float gaitPhase, float time, boolean sleeping) {
        return draw(canvas, state, motion, null, height, gaitPhase, time, sleeping);
    }

    boolean draw(Canvas canvas, AvatarState state, AvatarMotion.Snapshot motion, AstralBody.Snapshot body, float height,
                 float gaitPhase, float time, boolean sleeping) {
        Assets assets = assets();
        Map<String, Sheet> sheets = assets.sheets;
        if (sheets == null) return false;
        talking = motion != null && motion.speaking;
        mouthOpen = motion == null ? 0 : motion.mouthOpen;
        talkClock = time;
        RealisticSpriteAnimation.Frame selected = RealisticSpriteAnimation.select(state, motion, gaitPhase, time, sleeping);
        if (sleeping && sleepSince < 0) { sleepSince = android.os.SystemClock.uptimeMillis(); wakeAt = -1; }
        // Recién despierta: se frota el ojo, se estira, bosteza, guiña y se levanta (si nadie le pide otra cosa).
        RealisticSpriteAnimation.Frame waking = sleeping ? null : wakingFrame(state, motion, sheets);
        if (waking != null) selected = waking;
        // Bostezar, estirarse o guiñar ya incluyen arrodillarse y levantarse: sin giros ni otra transición.
        boolean scripted = waking != null || (SleepWakeAnimation.handles(motion.gesture)
                && (state.getPose() == AvatarState.Pose.IDLE || state.getPose() == AvatarState.Pose.KNEELING));
        // Al sentarse, agacharse o arrodillarse (y al levantarse) pasa por sus posturas intermedias.
        RealisticSpriteAnimation.Frame between = sleeping ? null : transition.frame(state.getPose(), time);
        if (scripted) between = null;
        if (between != null && sheets.containsKey("bend") && between.index < sheets.get("bend").frames.length)
            selected = between;
        // Vistas giradas: dar la vuelta, mirar hacia donde va o mirar a un lado de vez en cuando.
        if (!sleeping && !scripted && selected != between && sheets.containsKey("views")) {
            AvatarState.Pose pose = state.getPose();
            boolean upright = pose == AvatarState.Pose.IDLE || pose == AvatarState.Pose.WALKING;
            boolean idle = pose == AvatarState.Pose.IDLE && motion.gesture == AvatarMotion.Gesture.NONE
                    && !motion.speaking && !motion.listening && !motion.thinking
                    && !salve.core.voice.VoiceCaptureIndicator.current().isActive();
            float spin = motion.gesture == AvatarMotion.Gesture.SPIN ? motion.gestureProgress : -1;
            int view = upright ? turn.view(state.isFacingRight(), pose == AvatarState.Pose.WALKING, idle, spin, time) : -1;
            String turnName = AvatarTurn.intermediateSheet(view, assets.uprightEnvelope > 0f);
            if (turnName != null && sheets.containsKey(turnName))
                selected = new RealisticSpriteAnimation.Frame(turnName, 0, false, 1);
            else if (view >= 0) {
                int base = AvatarTurn.fallback(view);
                // De frente es su propia base (viva), no la vista 0: cada versión conserva su pecho y su cara.
                String name=AvatarTurn.viewSheet(base,sheets.keySet());
                if(!"views".equals(name))selected=new RealisticSpriteAnimation.Frame(name,0,false,1);
                else if (base >= 0 && base < sheets.get("views").frames.length)
                    selected = new RealisticSpriteAnimation.Frame("views", base, false, 1);
            }
        }
        selected=WakeRepairFrames.resolve(selected,sheets.keySet());
        Sheet sheet = sheets.get(selected.sheet);
        // Older body versions have only eight walking frames: reuse the preceding original.
        if (sheet == null && "wave".equals(selected.sheet)) {
            // Versión sin saludo animado: la mano arriba de siempre (poses 4).
            selected = new RealisticSpriteAnimation.Frame("poses", 4, false, 1);
            sheet = sheets.get("poses");
        }
        if (sheet == null && ("wake".equals(selected.sheet) || "sleep".equals(selected.sheet))) {
            // Versión sin despertar ilustrado: de rodillas de siempre (poses 1) o, de pie, su base.
            boolean kneel = state.getPose() == AvatarState.Pose.KNEELING;
            selected = new RealisticSpriteAnimation.Frame(kneel ? "poses" : "base", kneel ? 1 : 0, false, kneel ? .67f : 1);
            sheet = sheets.get(selected.sheet);
        }
        if (sheet == null && "walk_inbetween".equals(selected.sheet)) {
            Sheet legacy = sheets.get("walk");
            if (legacy != null && selected.index < legacy.frames.length) {
                selected = new RealisticSpriteAnimation.Frame("walk", selected.index,
                        selected.mirror, selected.heightScale);
                sheet = legacy;
            }
        }
        if (sheet == null) {
            // Esta versión no tiene esa hoja (pasos, baile, posturas): su cuerpo vivo lo hace todo.
            Astral living = assets.astral;
            Sheet base = sheets.get("base");
            if (body == null || living == null || base == null) {
                selected = new RealisticSpriteAnimation.Frame("base", 0, false, 1);
                sheet = base;
            } else {
                drawLivingPose(canvas, state, base, living, body, height, time, sleeping);
                return true;
            }
        }
        Rect source = sheet.frames[selected.index];
        float drawnHeight = height * selected.heightScale;
        // All walk frames use one scale even where the measured source regions differ in width.
        if ("walk".equals(selected.sheet) || "walk_inbetween".equals(selected.sheet)) drawnHeight *= .94f;
        drawnHeight *= source.height() / sheet.referenceHeights[selected.index];
        float width = drawnHeight * source.width() / source.height();
        // The source atlas regions are measured, not assumed to be equal-sized cells.
        // Fit their widest silhouette into the stage's existing safe envelope.
        float anchoredWidth=width*AvatarTurn.anchorEnvelope(sheet.anchorX);
        if (anchoredWidth>height*.76f) {
            float fit=height*.76f/anchoredWidth;drawnHeight*=fit;width*=fit;
        }
        canvas.save();
        if (selected.mirror) canvas.scale(-1, 1);
        float breath = sleeping ? 0 : motion.breath * height * .0015f;
        float envelope=assets.uprightEnvelope;
        if(envelope>0 && sheet.turnGeometry!=null) {
            AvatarTurnGeometry.Placement p=sheet.turnGeometry.stage(height*selected.heightScale,breath,envelope);
            destination.set(p.left,p.top,p.right,p.bottom);
            drawnHeight=p.bottom-p.top;
        } else destination.set(-width*sheet.anchorX, -drawnHeight - breath, width*(1-sheet.anchorX), -breath);
        int repairedWake=WakeRepairFrames.logicalIndex(selected.sheet);
        if(repairedWake>=0) destination.offset(0,drawnHeight*WakeRepairFrames.bottomOffsetFraction(repairedWake));
        Astral living = assets.astral;
        if (body != null && living != null && "base".equals(selected.sheet) && !selected.mirror)
            drawLiving(canvas, sheet.bitmap, living, body, drawnHeight / source.height(), false);
        else canvas.drawBitmap(sheet.bitmap, source, destination, paint);
        canvas.restore();
        return true;
    }

    /**
     * Salve dormida sobre la cama: con la hoja «sleep» cambia de postura en sueños y respira; sin ella, su
     * ilustración tumbada (poses, fotograma 3) reflejada. Devuelve false si esta versión no tiene ninguna
     * (entonces se usa la de pie girada).
     */
    boolean drawLying(Canvas canvas) {
        Map<String, Sheet> sheets = assets().sheets;
        Sheet sleep = sheets == null ? null : sheets.get("sleep");
        long now = android.os.SystemClock.uptimeMillis();
        if (sleepSince < 0) sleepSince = now;
        wakeAt = -1;
        if (sleep != null && sleep.frames.length >= 4) {
            // Se da la vuelta en sueños: de lado, acurrucada y hecha un ovillo, con un fundido suave.
            float slept = (now - sleepSince) / 1000f;
            SleepWakeAnimation.Lying lying = SleepWakeAnimation.lying(slept);
            float breath = 1 + .008f * (float) Math.sin(slept * 1.4f);
            drawInBed(canvas, sleep, lying.from, 1 - lying.mix, breath, false);
            if (lying.mix > 0) drawInBed(canvas, sleep, lying.to, lying.mix, breath, false);
            return true;
        }
        Sheet poses = sheets == null ? null : sheets.get("poses");
        if (poses == null || poses.frames.length < 4) return false;
        if (poses.frames[3].width() <= poses.frames[3].height()) return false; // no es una figura tumbada
        drawInBed(canvas, poses, 3, 1, 1, true); // cabeza a la derecha en el original: se refleja
        return true;
    }

    /**
     * Llamar en cada fotograma estando despierta, antes de dibujarla de pie: detecta que acaba de despertarse
     * y dice si todavía está en la cama abriendo los ojos (entonces se dibuja con {@link #drawWaking}).
     */
    boolean wakingInBed() {
        long now = android.os.SystemClock.uptimeMillis();
        if (sleepSince >= 0) { sleepSince = -1; wakeAt = now; }
        Map<String, Sheet> sheets = assets().sheets;
        if (wakeAt < 0 || sheets == null || !sheets.containsKey("sleep") || !sheets.containsKey("wake")) return false;
        return SleepWakeAnimation.inBed((now - wakeAt) / 1000f);
    }

    /** Abre los ojos en la cama (hoja «sleep», fotograma 3), en las mismas unidades que {@link #drawLying}. */
    boolean drawWaking(Canvas canvas) {
        Map<String, Sheet> sheets = assets().sheets;
        Sheet sleep = sheets == null ? null : sheets.get("sleep");
        if (sleep == null || sleep.frames.length < 4 || wakeAt < 0) return false;
        float elapsed = (android.os.SystemClock.uptimeMillis() - wakeAt) / 1000f;
        // Medio segundo de fundido desde la última postura dormida.
        float mix = Math.max(0, Math.min(1, elapsed / .5f));
        if (mix < 1) drawInBed(canvas, sleep, 0, 1 - mix, 1, false);
        drawInBed(canvas, sleep, 3, mix, 1, false);
        return true;
    }

    /** Despertar ya fuera de la cama, o null si no toca (o si se le ha pedido otra cosa). */
    private RealisticSpriteAnimation.Frame wakingFrame(AvatarState state, AvatarMotion.Snapshot motion, Map<String, Sheet> sheets) {
        if (sleepSince >= 0) { sleepSince = -1; wakeAt = android.os.SystemClock.uptimeMillis(); }
        if (wakeAt < 0) return null;
        if (!sheets.containsKey("wake") || state.getPose() != AvatarState.Pose.IDLE
                || (motion != null && motion.gesture != AvatarMotion.Gesture.NONE)) { wakeAt = -1; return null; }
        float elapsed = (android.os.SystemClock.uptimeMillis() - wakeAt) / 1000f;
        RealisticSpriteAnimation.Frame frame = SleepWakeAnimation.wake(elapsed);
        if (frame == null) { wakeAt = -1; return null; }
        // Sin la cama a la vista (vista compacta), el primer paso se salta: ya se está frotando el ojo.
        return "sleep".equals(frame.sheet) ? SleepWakeAnimation.frame("wake", 0) : frame;
    }

    /**
     * Una ilustración tumbada sobre la cama, en unidades locales de la cama (colchón de x −104..104,
     * superficie ≈ y −30). El cuerpo apoya en el colchón y el pelo cae por detrás.
     */
    private void drawInBed(Canvas canvas, Sheet sheet, int index, float alpha, float breath, boolean mirror) {
        if (alpha <= 0) return;
        Rect source = sheet.frames[index];
        float width = 186f, height = width * source.height() / source.width();
        float bottom = -30f + height * .18f;
        canvas.save();
        if (mirror) canvas.scale(-1, 1); // cabeza hacia la almohada (a la izquierda de la cama)
        canvas.scale(1, breath, 0, bottom); // respira despacio mientras duerme
        destination.set(-width / 2, bottom - height, width / 2, bottom);
        fadePaint.setAlpha(Math.round(255 * Math.min(1, alpha)));
        canvas.drawBitmap(sheet.bitmap, source, destination, fadePaint);
        canvas.restore();
    }

    /**
     * Posturas de una versión sin hojas propias: de pie (andar, gestos, escuchar), con balanceo al bailar
     * y tumbada con los ojos cerrados al dormir. El origen es el suelo, centrado (como las demás hojas).
     */
    private void drawLivingPose(Canvas canvas, AvatarState state, Sheet base, Astral living, AstralBody.Snapshot body,
                                float height, float time, boolean sleeping) {
        Rect source = base.frames[0];
        canvas.save();
        if (sleeping) {
            // Tumbada sobre la cama: el cuerpo, de largo como el colchón (≈ 76 % del alto de escena).
            float length = height * .76f;
            float scale = length / source.height(), depth = source.width() * scale;
            canvas.translate(length / 2, -depth * .5f);
            canvas.rotate(-90);
            destination.set(-depth / 2, -length, depth / 2, 0);
            drawLiving(canvas, base.bitmap, living, body, scale, true);
            canvas.restore();
            return;
        }
        AvatarState.Pose pose = state.getPose();
        if (pose == AvatarState.Pose.DANCE_POP || pose == AvatarState.Pose.DANCE_URBAN) {
            float tempo = pose == AvatarState.Pose.DANCE_POP ? 5.8f : 3.6f;
            canvas.rotate((float) Math.sin(time * tempo) * 3f, 0, -height * .45f);
            canvas.translate(0, -Math.abs((float) Math.sin(time * tempo)) * height * .012f);
        }
        float drawnHeight = height;
        float width = drawnHeight * source.width() / source.height();
        if (width > height * .9f) { drawnHeight *= height * .9f / width; width = height * .9f; }
        destination.set(-width / 2, -drawnHeight, width / 2, 0);
        drawLiving(canvas, base.bitmap, living, body, drawnHeight / source.height(), false);
        canvas.restore();
    }

    /** La ilustración base como cuerpo vivo: malla de pelo y cabeza, párpados y circuitos de luz. */
    private void drawLiving(Canvas canvas, Bitmap base, Astral living, AstralBody.Snapshot body, float scale, boolean eyesClosed) {
        AstralBodyRig rig = living.rig;
        canvas.save();
        canvas.translate(destination.left, destination.top);
        canvas.scale(scale, scale);
        canvas.rotate(body.sway, rig.feetX, rig.feetY);
        vertices = rig.deform(body, vertices);
        canvas.drawBitmapMesh(base, rig.cols, rig.rows, vertices, 0, null, 0, paint);
        float blink = eyesClosed ? 1f : body.blink;
        if (blink > .02f) {
            // Fundido continuo a los ojos cerrados dibujados: sin saltos entre «abierto», «medio» y «cerrado».
            float t = Math.min(1f, blink / .85f);
            eyePaint.setAlpha(Math.round(255 * t * t * (3 - 2 * t)));
            int frame = 1;
            int h = rig.eyeBottom - rig.eyeTop;
            eyeSource.set(0, frame * h, rig.eyeRight - rig.eyeLeft, (frame + 1) * h);
            eyeDestination.set(rig.eyeLeft, rig.eyeTop, rig.eyeRight, rig.eyeBottom);
            rig.parallax((rig.eyeLeft + rig.eyeRight) * .5f, (rig.eyeTop + rig.eyeBottom) * .5f, body, faceShift);
            canvas.save();
            canvas.translate(body.headShiftX + faceShift[0], body.headShiftY + faceShift[1]);
            canvas.rotate(body.headTilt, rig.neckX, rig.neckY);
            canvas.drawBitmap(living.eyes, eyeSource, eyeDestination, eyePaint);
            canvas.restore();
        }
        drawMouth(canvas, living, body, eyesClosed);
        float glow = Math.max(0, Math.min(1, body.glow));
        if (living.glow != null && glow > .02f) {
            glowPaint.setColorFilter(CIRCUIT);
            glowPaint.setAlpha(Math.round(glow * 210));
            canvas.drawBitmapMesh(living.glow, rig.cols, rig.rows, vertices, 0, null, 0, glowPaint);
            drawFlow(canvas, living, body);
            if (body.glowRing >= 0) {
                // Una onda de energía sale del corazón y recorre los circuitos.
                float radius = body.glowRing * rig.height * .62f, band = 120f;
                ring.reset();
                ring.setFillType(android.graphics.Path.FillType.EVEN_ODD);
                ring.addCircle(rig.heartX, rig.heartY, radius + band, android.graphics.Path.Direction.CW);
                ring.addCircle(rig.heartX, rig.heartY, Math.max(0, radius - band), android.graphics.Path.Direction.CW);
                canvas.save();
                canvas.clipPath(ring);
                glowPaint.setColorFilter(WAVE);
                glowPaint.setAlpha(Math.round(230 * (1 - body.glowRing)));
                canvas.drawBitmapMesh(living.glow, rig.cols, rig.rows, vertices, 0, null, 0, glowPaint);
                canvas.restore();
            }
        }
        if (!eyesClosed && !talking && living.headphonesGlow != null
                && salve.core.voice.VoiceCaptureIndicator.current().isActive()) {
            // Same mesh as the real circuit mask: fixed light follows the headphones
            // through the living head/hair motion. No body energy timing is modified.
            glowPaint.setColorFilter(FLOW);
            glowPaint.setAlpha(255);
            canvas.drawBitmapMesh(living.headphonesGlow, rig.cols, rig.rows, vertices, 0, null, 0, glowPaint);
        }
        canvas.restore();
    }

    /**
     * Al hablar, la boca dibujada se funde sobre la base según la apertura de la voz: casi siempre la
     * «a» entreabierta y, una de cada cuatro sílabas, la «o» redondeada. Sigue a la cabeza como los ojos.
     */
    private void drawMouth(Canvas canvas, Astral living, AstralBody.Snapshot body, boolean asleep) {
        AstralBodyRig rig = living.rig;
        if (living.mouth == null || asleep || !talking) return;
        float open = Math.max(0, Math.min(1, mouthOpen / (rig.mouthFrames == 4 ? .75f : .45f)));
        if (open < .05f) return;
        int frame = RealisticSpriteAnimation.mouthFrame(open, talkClock, rig.mouthFrames);
        int h = rig.mouthBottom - rig.mouthTop;
        eyeSource.set(0, frame * h, rig.mouthRight - rig.mouthLeft, (frame + 1) * h);
        eyeDestination.set(rig.mouthLeft, rig.mouthTop, rig.mouthRight, rig.mouthBottom);
        // The new authored atlas contains a genuinely closed frame. Blend only near silence;
        // the opaque center replaces the resting lips, while the feathered edges preserve the face.
        float blend = rig.mouthFrames == 4 ? Math.max(0, Math.min(1, (open - .05f) / .16f)) : open;
        mouthPaint.setAlpha(Math.round(255 * blend * blend * (3 - 2 * blend)));
        rig.parallax((rig.mouthLeft + rig.mouthRight) * .5f, (rig.mouthTop + rig.mouthBottom) * .5f, body, faceShift);
        canvas.save();
        canvas.translate(body.headShiftX + faceShift[0], body.headShiftY + faceShift[1]);
        canvas.rotate(body.headTilt, rig.neckX, rig.neckY);
        canvas.drawBitmap(living.mouth, eyeSource, eyeDestination, mouthPaint);
        canvas.restore();
    }

    /**
     * Luz que recorre las líneas: dos frentes cian salen del núcleo y avanzan hacia manos y pies.
     * Se pinta la máscara de circuitos en una capa y se recorta con un degradado radial (DST_IN),
     * así solo brillan las líneas por donde pasa el frente, con bordes suaves.
     */
    private void drawFlow(Canvas canvas, Astral living, AstralBody.Snapshot body) {
        float strength = Math.max(0, Math.min(1, body.flowStrength));
        if (strength < .03f || !Float.isFinite(body.flow)) return;
        AstralBodyRig rig = living.rig;
        float band = .11f;
        for (int i = 0; i < flowColors.length; i++) {
            float at = flowStops[i], light = 0;
            for (float front : new float[]{body.flow, (body.flow + .5f) % 1f}) {
                float d = Math.abs(at - front);
                if (d < band) light = Math.max(light, 1 - d / band);
            }
            // Brillo suave (curva en campana) y más tenue cuanto más lejos del corazón.
            light = light * light * (3 - 2 * light) * (1 - at * .2f);
            flowColors[i] = Math.round(255 * light * strength) << 24 | 0xFFFFFF;
        }
        int layer = canvas.saveLayer(0, 0, rig.width, rig.height, null);
        glowPaint.setColorFilter(FLOW);
        glowPaint.setAlpha(255);
        canvas.drawBitmapMesh(living.glow, rig.cols, rig.rows, vertices, 0, null, 0, glowPaint);
        flowMask.setShader(new android.graphics.RadialGradient(rig.heartX, rig.heartY, rig.reach,
                flowColors, flowStops, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, rig.width, rig.height, flowMask);
        canvas.restoreToCount(layer);
    }
}
