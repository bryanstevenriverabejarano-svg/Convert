package salve.sketch;

/**
 * Prepara una foto para calcarla como lo haría una persona: sólo el sujeto, sin fondo, y sin la
 * textura que confunde al calco (escamas, pelo, sombras). A partir de la máscara de «qué píxeles son
 * el sujeto» (la da la segmentación del móvil), el fondo pasa a blanco y el interior se suaviza y se
 * aclara: así el contorno sale limpio y sólo sobreviven los rasgos marcados (ojos, boca, patas).
 *
 * <p>Geometría pura sobre píxeles ARGB, sin Android: se prueba sin el móvil.</p>
 */
public final class SubjectMask {
    private SubjectMask() { }

    /** Con menos o más que esto, la máscara no separa un sujeto (foto vacía o todo es «sujeto»). */
    public static final float MIN_COVERAGE = .03f, MAX_COVERAGE = .92f;
    private static final float THRESHOLD=.5f;
    private static final int MAX_SIDE=4096,MAX_PIXELS=8_000_000;
    private static int checkedSize(int w,int h){long n=(long)w*h;if(w<=0||h<=0||w>MAX_SIDE||h>MAX_SIDE||n>MAX_PIXELS)throw new IllegalArgumentException("Dimensiones de máscara inválidas");return (int)n;}
    private static boolean validMask(float[] mask,int size){if(mask==null||mask.length!=size||size<=0||size>MAX_PIXELS)return false;for(int i=0;i<mask.length;i++){if((i&4095)==0&&Thread.currentThread().isInterrupted())throw new IllegalStateException("Máscara cancelada");float v=mask[i];if(!Float.isFinite(v)||v<0||v>1)return false;}return true;}
    private static void interrupted(){if(Thread.currentThread().isInterrupted())throw new IllegalStateException("Máscara cancelada");}

    /** Fracción de la imagen que es sujeto. */
    public static float coverage(float[] mask) {
        if(mask==null||!validMask(mask,mask.length))return 0;
        int n = 0;
        for (float v : mask) if (v >= THRESHOLD) n++;
        return n / (float) mask.length;
    }

    /** ¿Sirve esta máscara para recortar? (ni vacía ni la imagen entera). */
    public static boolean usable(float[] mask, int width, int height) {
        int size;try{size=checkedSize(width,height);}catch(IllegalArgumentException invalid){return false;}
        if(!validMask(mask,size))return false;
        float c=coverage(mask);
        return c >= MIN_COVERAGE && c <= MAX_COVERAGE;
    }

    /**
     * La foto lista para calcar: fondo blanco; dentro del sujeto, gris suavizado y aclarado (pero
     * siempre bastante más oscuro que el fondo, para que el contorno no se pierda aunque el sujeto
     * sea blanco). Devuelve píxeles ARGB nuevos en escala de grises.
     */
    public static int[] cutout(int[] argb, float[] mask, int width, int height) {
        int n=checkedSize(width,height);
        if(width>ImageTracer.MAX_SIDE||height>ImageTracer.MAX_SIDE||argb==null||argb.length!=n||!usable(mask,width,height))throw new IllegalArgumentException("Tamaños o máscara no válidos");
        float[] lum = new float[n];
        for(int i=0;i<n;i++){if((i&4095)==0)interrupted();
            int c = argb[i];
            float a = ((c >>> 24) & 255) / 255f;
            float y = .299f * ((c >> 16) & 255) + .587f * ((c >> 8) & 255) + .114f * (c & 255);
            // No background pixels may influence even a blurred subject edge.
            lum[i]=mask[i]>=THRESHOLD?y*a+255f*(1-a):255f;
        }
        // Suaviza la textura: dos pasadas de caja ≈ desenfoque gaussiano, radio según el tamaño.
        int r = Math.max(2, Math.round(Math.max(width, height) / 80f));
        float[] soft = boxBlur(boxBlur(lum, width, height, r), width, height, r);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            if((i&4095)==0)interrupted();
            int g;
            if (mask[i] >= THRESHOLD) {
                // Aclarado (la textura se queda en matices suaves) pero nunca casi blanco: el contorno se ve.
                float v = 255f - (255f - soft[i]) * .6f;
                g = Math.round(Math.max(0, Math.min(205, v)));
            } else g = 255;
            out[i] = 0xFF000000 | (g << 16) | (g << 8) | g;
        }
        return out;
    }

    /** Caja de recorte del sujeto en fracciones {x1,y1,x2,y2} (con un margen), o null si no hay sujeto. */
    public static float[] bounds(float[] mask, int width, int height) {
        int size;try{size=checkedSize(width,height);}catch(IllegalArgumentException invalid){return null;}
        if(!validMask(mask,size))return null;
        int minX=width,minY=height,maxX=-1,maxY=-1;
        for(int y=0;y<height;y++){if((y&31)==0)interrupted();for(int x=0;x<width;x++){
            if (mask[y * width + x] < THRESHOLD) continue;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        }
        }
        if (maxX < 0) return null;
        float mx = (maxX - minX) * .06f + 2, my = (maxY - minY) * .06f + 2;
        return new float[]{Math.max(0, (minX - mx) / width), Math.max(0, (minY - my) / height),
                Math.min(1, (maxX + mx + 1) / width), Math.min(1, (maxY + my + 1) / height)};
    }

    /**
     * La máscara recortada a una caja (fracciones) y remuestreada a otro tamaño (vecino más cercano),
     * para usarla sobre la foto ya recortada y reducida.
     */
    public static float[] cropResize(float[] mask, int width, int height, float[] box, int newWidth, int newHeight) {
        int size=checkedSize(width,height),target=checkedSize(newWidth,newHeight);
        if(newWidth>ImageTracer.MAX_SIDE||newHeight>ImageTracer.MAX_SIDE||!validMask(mask,size))throw new IllegalArgumentException("Máscara o destino fuera de límites");
        if(box!=null){if(box.length!=4)throw new IllegalArgumentException("Caja inválida");for(float v:box)if(!Float.isFinite(v)||v<0||v>1)throw new IllegalArgumentException("Caja inválida");if(box[2]<=box[0]||box[3]<=box[1])throw new IllegalArgumentException("Caja invertida o vacía");}
        float x0=box==null?0:box[0]*width,y0=box==null?0:box[1]*height;
        float bw = box == null ? width : (box[2] - box[0]) * width, bh = box == null ? height : (box[3] - box[1]) * height;
        float[] out=new float[target];
        for (int y = 0; y < newHeight; y++) { interrupted(); for (int x = 0; x < newWidth; x++) {
            int sx = Math.min(width - 1, Math.max(0, (int) (x0 + (x + .5f) * bw / newWidth)));
            int sy = Math.min(height - 1, Math.max(0, (int) (y0 + (y + .5f) * bh / newHeight)));
            out[y * newWidth + x] = mask[sy * width + sx];
        }}
        return out;
    }

    static float[] boxBlur(float[] src, int w, int h, int r) {
        int n=checkedSize(w,h);if(w>ImageTracer.MAX_SIDE||h>ImageTracer.MAX_SIDE||src==null||src.length!=n||r<0||r>MAX_SIDE)throw new IllegalArgumentException("Desenfoque fuera de límites");
        float[] tmp=new float[n],out=new float[n];
        for(int y=0;y<h;y++){interrupted();float sum = 0; int count = 0;
            for (int x = -r; x <= r; x++) if (x >= 0 && x < w) { sum += src[y * w + x]; count++; }
            for (int x = 0; x < w; x++) {
                tmp[y * w + x] = sum / count;
                int drop = x - r, add = x + r + 1;
                if (drop >= 0) { sum -= src[y * w + drop]; count--; }
                if (add < w) { sum += src[y * w + add]; count++; }
            }
        }
        for(int x=0;x<w;x++){interrupted();float sum = 0; int count = 0;
            for (int y = -r; y <= r; y++) if (y >= 0 && y < h) { sum += tmp[y * w + x]; count++; }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = sum / count;
                int drop = y - r, add = y + r + 1;
                if (drop >= 0) { sum -= tmp[drop * w + x]; count--; }
                if (add < h) { sum += tmp[add * w + x]; count++; }
            }
        }
        return out;
    }
}
