package salve.avatar;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Malla del cuerpo astral generada por scripts/build_astral_body.py a partir de base.png.
 * Calcula, sin Android, dónde va cada vértice: el pelo cuelga y ondea, la cabeza se inclina,
 * y brazos, torso y piernas permanecen fijos sobre la ilustración aprobada.
 *
 * Relieve 3D: si el rig trae profundidad por vértice (máscara del cuerpo inflada; el pelo, detrás),
 * la malla gira como un relieve al mirarla desde un lado: lo cercano se desplaza más que lo lejano.
 */
public final class AstralBodyRig {
    public final int width, height, cols, rows;
    public final int eyeLeft, eyeTop, eyeRight, eyeBottom;
    public final float neckX, neckY, heartX, heartY, feetX, feetY;
    /** Altura donde empieza a colgar el pelo y largo de la caída (px de base.png). */
    public final float hairTop, hairSpan;
    /** Distancia del corazón al punto más lejano de la ilustración: hasta ahí llega la luz que recorre las líneas. */
    public final float reach;
    /** Recuadro de la boca (px de base.png) y nº de bocas dibujadas; 0 si esta versión no tiene. */
    public final int mouthLeft, mouthTop, mouthRight, mouthBottom, mouthFrames;
    private final float[] hair, head, rest;
    /** Profundidad por vértice en px de base.png (+ hacia quien mira); null si esta versión no tiene relieve. */
    private final float[] depth;

    private AstralBodyRig(JsonObject spec) {
        JsonArray size = spec.getAsJsonArray("size");
        if(size==null||size.size()!=2)throw new IllegalArgumentException("Tamaño inválido");
        width=integer(size.get(0));height=integer(size.get(1));
        if(width<=0||height<=0||width>4096||height>4096||(long)width*height>16_777_216L)throw new IllegalArgumentException("Tamaño inválido");
        JsonArray eye = spec.getAsJsonArray("eyeBox");
        if(eye==null||eye.size()!=4)throw new IllegalArgumentException("Ojos inválidos");
        eyeLeft=integer(eye.get(0));eyeTop=integer(eye.get(1));eyeRight=integer(eye.get(2));eyeBottom=integer(eye.get(3));
        if(!box(eyeLeft,eyeTop,eyeRight,eyeBottom,width,height))throw new IllegalArgumentException("Ojos fuera de imagen");
        JsonArray neck = spec.getAsJsonArray("neck"), heart = spec.getAsJsonArray("heart"), feet = spec.getAsJsonArray("feet");
        neckX=coordinate(neck,0,width);neckY=coordinate(neck,1,height);heartX=coordinate(heart,0,width);heartY=coordinate(heart,1,height);feetX=coordinate(feet,0,width);feetY=coordinate(feet,1,height);
        // La v1 no los traía: sus valores eran fijos en el código.
        hairTop = spec.has("hairTop") ? number(spec.get("hairTop")) : 300f;
        hairSpan = spec.has("hairSpan") ? number(spec.get("hairSpan")) : 700f;
        if(!Float.isFinite(hairTop)||hairTop<0||hairTop>height||!Float.isFinite(hairSpan)||hairSpan<1||hairSpan>height*2f)throw new IllegalArgumentException("Caída del pelo inválida");
        if(spec.has("mouthBox")!=spec.has("mouthFrames"))throw new IllegalArgumentException("Boca incompleta");
        if (spec.has("mouthBox")) {
            JsonArray mouth = spec.getAsJsonArray("mouthBox");
            if(mouth==null||mouth.size()!=4)throw new IllegalArgumentException("Boca inválida");
            mouthLeft=integer(mouth.get(0));mouthTop=integer(mouth.get(1));mouthRight=integer(mouth.get(2));mouthBottom=integer(mouth.get(3));
            mouthFrames = spec.getAsJsonArray("mouthFrames").size();
            if (!box(mouthLeft,mouthTop,mouthRight,mouthBottom,width,height)||mouthFrames<1||mouthFrames>16)
                throw new IllegalArgumentException("Boca inválida");
        } else { mouthLeft = mouthTop = mouthRight = mouthBottom = mouthFrames = 0; }
        JsonObject mesh = spec.getAsJsonObject("mesh");
        if(mesh==null)throw new IllegalArgumentException("Malla ausente");
        cols=integer(mesh.get("cols"));rows=integer(mesh.get("rows"));
        if(cols<2||rows<2||cols>128||rows>128||(long)(cols+1)*(rows+1)>16641)throw new IllegalArgumentException("Malla fuera de rango");
        int count=(cols+1)*(rows+1);
        hair = floats(mesh.getAsJsonArray("hair"), count);
        head = floats(mesh.getAsJsonArray("head"), count);
        if(mesh.has("depth")!=mesh.has("depthRange"))throw new IllegalArgumentException("Relieve incompleto");
        if (mesh.has("depth")) {
            float range = number(mesh.get("depthRange"));
            if (!Float.isFinite(range) || range <= 0 || range > 1000) throw new IllegalArgumentException("Relieve inválido");
            depth = floats(mesh.getAsJsonArray("depth"), count);
            for (int i = 0; i < count; i++) depth[i] = (depth[i] - .5f) * 2f * range;
        } else depth = null;
        rest = new float[count * 2];
        for (int r = 0; r <= rows; r++) for (int c = 0; c <= cols; c++) {
            int i = r * (cols + 1) + c;
            rest[2 * i] = width * (float) c / cols;
            rest[2 * i + 1] = height * (float) r / rows;
        }
        if (width <= 0 || height <= 0 || cols < 2 || rows < 2 || eyeRight <= eyeLeft || eyeBottom <= eyeTop)
            throw new IllegalArgumentException("Rig astral inválido");
        float far = 0;
        for (float[] corner : new float[][]{{0, 0}, {width, 0}, {0, height}, {width, height}})
            far = Math.max(far, (float) Math.hypot(corner[0] - heartX, corner[1] - heartY));
        reach = far;
    }

    public static AstralBodyRig parse(String json) {
        if(json==null||json.length()>1_000_000)throw new IllegalArgumentException("Rig demasiado grande");
        try(com.google.gson.stream.JsonReader r=new com.google.gson.stream.JsonReader(new java.io.StringReader(json))){r.setStrictness(com.google.gson.Strictness.STRICT);AstralBodyRig value=new AstralBodyRig(readStrict(r,0).getAsJsonObject());if(r.peek()!=com.google.gson.stream.JsonToken.END_DOCUMENT)throw new IllegalArgumentException("Rig incompleto");return value;}catch(java.io.IOException|RuntimeException invalid){throw new IllegalArgumentException("Rig inválido",invalid);}
    }
    private static float number(com.google.gson.JsonElement e){
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Número inválido");
        float n=e.getAsFloat();if(!Float.isFinite(n))throw new IllegalArgumentException("Número inválido");return n;
    }
    private static com.google.gson.JsonElement readStrict(com.google.gson.stream.JsonReader r,int depth)throws java.io.IOException{
        if(depth>32)throw new IllegalArgumentException("Rig demasiado profundo");
        switch(r.peek()){
            case BEGIN_OBJECT:
                JsonObject obj=new JsonObject();r.beginObject();
                while(r.hasNext()){String name=r.nextName();if(obj.has(name))throw new IllegalArgumentException("Clave duplicada");obj.add(name,readStrict(r,depth+1));}
                r.endObject();return obj;
            case BEGIN_ARRAY:
                JsonArray arr=new JsonArray();r.beginArray();while(r.hasNext())arr.add(readStrict(r,depth+1));r.endArray();return arr;
            case STRING:return new com.google.gson.JsonPrimitive(r.nextString());
            case NUMBER:return new com.google.gson.JsonPrimitive(new java.math.BigDecimal(r.nextString()));
            case BOOLEAN:return new com.google.gson.JsonPrimitive(r.nextBoolean());
            case NULL:r.nextNull();return com.google.gson.JsonNull.INSTANCE;
            default:throw new IllegalArgumentException("Rig incompleto");
        }
    }
    private static int integer(com.google.gson.JsonElement e){if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Entero inválido");double n=e.getAsDouble();if(!Double.isFinite(n)||n!=Math.rint(n)||n<Integer.MIN_VALUE||n>Integer.MAX_VALUE)throw new IllegalArgumentException("Entero inválido");return (int)n;}
    private static float coordinate(JsonArray a,int i,int max){if(a==null||a.size()!=2)throw new IllegalArgumentException("Punto inválido");float n=number(a.get(i));if(!Float.isFinite(n)||n<0||n>max)throw new IllegalArgumentException("Punto inválido");return n;}
    private static boolean box(int l,int t,int r,int b,int w,int h){return l>=0&&t>=0&&r>l&&b>t&&r<=w&&b<=h;}

    public int vertexCount() { return (cols + 1) * (rows + 1); }

    /** Vértices deformados en píxeles de base.png (formato de Canvas.drawBitmapMesh). */
    public float[] deform(AstralBody.Snapshot body, float[] out) {
        if (out == null || out.length != rest.length) out = new float[rest.length];
        float tilt = (float) Math.toRadians(body == null ? 0 : body.headTilt);
        float cos = (float) Math.cos(tilt), sin = (float) Math.sin(tilt);
        float swing = body == null ? 0 : body.hairSwing, wave = body == null ? 0 : body.hairWave;
        float hx = body == null ? 0 : body.headShiftX, hy = body == null ? 0 : body.headShiftY;
        for (int i = 0, n = vertexCount(); i < n; i++) {
            float x = rest[2 * i], y = rest[2 * i + 1];
            float h = head[i];
            // Cabeza: giro rígido alrededor del cuello, mezclado por peso hacia los hombros.
            float rx = neckX + (x - neckX) * cos - (y - neckY) * sin + hx;
            float ry = neckY + (x - neckX) * sin + (y - neckY) * cos + hy;
            float dx = (rx - x) * h, dy = (ry - y) * h;
            float w = hair[i];
            if (w > 0) {
                float hang = Math.max(0, (y - hairTop) / hairSpan);
                hang = hang * (float) Math.sqrt(hang);
                float side = x < neckX ? 0f : 1.7f;
                dx += w * (swing * hang + 2.6f * hang * (float) Math.sin(wave + y * .011f + side));
                // Al balancearse, la punta sube un poco: el mechón mantiene su longitud.
                dy -= w * Math.abs(swing) * hang * .08f;
            }
            out[2 * i] = x + dx;
            out[2 * i + 1] = y + dy;
        }
        if (depth != null && body != null && (body.viewYaw != 0 || body.viewPitch != 0)) {
            // Giro ortográfico del relieve alrededor del eje del cuerpo: x' = cx + (x-cx)·cos + z·sin.
            double yaw = Math.toRadians(body.viewYaw), pitch = Math.toRadians(body.viewPitch);
            float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            float midY = height * .5f;
            for (int i = 0, n = vertexCount(); i < n; i++) {
                float z = depth[i];
                out[2 * i] = neckX + (out[2 * i] - neckX) * cy + z * sy;
                out[2 * i + 1] = midY + (out[2 * i + 1] - midY) * cp + z * sp;
            }
        }
        return out;
    }

    /** ¿Trae esta versión del cuerpo su relieve 3D? */
    public boolean hasDepth() { return depth != null; }

    /** Profundidad (px, + hacia quien mira) en un punto de la ilustración; 0 si no hay relieve. */
    public float depthAt(float x, float y) {
        if (depth == null||!Float.isFinite(x)||!Float.isFinite(y)) return 0;
        float fc = Math.max(0, Math.min(cols, x / width * cols)), fr = Math.max(0, Math.min(rows, y / height * rows));
        int c = Math.min(cols - 1, (int) fc), r = Math.min(rows - 1, (int) fr);
        float u = fc - c, v = fr - r;
        int i = r * (cols + 1) + c;
        float top = depth[i] * (1 - u) + depth[i + 1] * u;
        float bottom = depth[i + cols + 1] * (1 - u) + depth[i + cols + 2] * u;
        return top * (1 - v) + bottom * v;
    }

    /**
     * Cuánto se desplaza por el relieve un punto en reposo (ojos, boca): así las capas dibujadas
     * encima siguen a la cara. Devuelve {dx, dy} en px de base.png.
     */
    public float[] parallax(float x, float y, AstralBody.Snapshot body, float[] out) {
        if (out == null || out.length < 2) out = new float[2];
        out[0] = out[1] = 0;
        if (depth == null || body == null || !Float.isFinite(x)||!Float.isFinite(y)||(body.viewYaw == 0 && body.viewPitch == 0)) return out;
        double yaw = Math.toRadians(body.viewYaw), pitch = Math.toRadians(body.viewPitch);
        float z = depthAt(x, y), midY = height * .5f;
        out[0] = (float) ((x - neckX) * (Math.cos(yaw) - 1) + z * Math.sin(yaw));
        out[1] = (float) ((y - midY) * (Math.cos(pitch) - 1) + z * Math.sin(pitch));
        return out;
    }

    /** Peso del pelo en el vértice (para pruebas y diagnóstico). */
    public float hairWeight(int col, int row) { return hair[row * (cols + 1) + col]; }
    public float headWeight(int col, int row) { return head[row * (cols + 1) + col]; }

    private static float[] floats(JsonArray values, int count) {
        if (values == null || values.size() != count) throw new IllegalArgumentException("Pesos de malla incompletos");
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            float v = number(values.get(i));
            if (!Float.isFinite(v) || v < 0 || v > 1) throw new IllegalArgumentException("Peso fuera de rango");
            out[i] = v;
        }
        return out;
    }
}
