package salve.sketch;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Model-authored flat fills for an existing drawing, independent of its Fourier strokes. */
public final class SketchPaintProgram {
    private SketchPaintProgram() {}
    public static final int MAX_REGIONS = 12;
    private static final Pattern LINE = Pattern.compile("^\\s*(fill|relleno|rect)\\s+#([0-9A-Fa-f]{6})\\s+([0-9\\s]+)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern INTENT = Pattern.compile("^\\s*(?:por favor[, ]+)?(?:pinta|pintame|colorea|coloreame)\\s+(?:(?:el|ese|este|mi|tu)\\s+)?(?:ultimo\\s+)?(?:dibujo|boceto)(?:\\s+anterior)?(?:\\s+de\\s+([^.!?]+))?(?:[.!?].*)?$");

    public static String requestedSubject(String input) {
        String n = Normalizer.normalize(input == null ? "" : input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
        Matcher m = INTENT.matcher(n);
        if (!m.matches()) return null;
        return m.group(1) == null ? "" : clean(m.group(1));
    }
    public static String clean(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).trim().replaceFirst("^(?:la|el|una|un) ", "");
    }
    public static final class Region {
        public final int argb;
        private final float[] xy;
        Region(int argb, float[] xy) { this.argb = argb; this.xy = xy.clone(); }
        public float[] points() { return xy.clone(); }
    }
    public static final class Result {
        public final List<Region> regions;
        public final int rejected;
        Result(List<Region> regions, int rejected) {
            this.regions = Collections.unmodifiableList(new ArrayList<>(regions)); this.rejected = rejected;
        }
        public boolean usable() { return !regions.isEmpty() && rejected == 0; }
    }
    public static String prompt(String title, boolean reference) {
        return "Colorea el dibujo existente, no lo redibujes. "
                + (reference ? "Imagen izquierda: referencia real. Imagen DERECHA: dibujo que vas a pintar. Usa coordenadas SOLO de la imagen derecha. Elige colores de las zonas que realmente ves en la referencia. "
                : "Solo ves el dibujo; propone colores plausibles, no afirmes que vienen de una foto. ")
                + "Las coordenadas son enteros 0 a 100 del lienzo, x de izquierda a derecha, y de arriba abajo. "
                + "Elige pocas regiones sencillas que respeten los contornos: primero fondo y superficies grandes visibles, despues detalles. "
                + "Usa rect #RRGGBB x y ancho alto para zonas rectangulares, o fill #RRGGBB x1 y1 x2 y2 x3 y3 ... hasta 12 vertices para formas libres. Ejemplo de sintaxis: rect #4499CC 10 10 30 20. "
                + "Cierra las regiones sin cruzar lados; no repitas el primer punto; maximo 12 regiones. "
                + "No dibujes ni inventes objetos. Responde solo lineas rect o fill. Dibujo: «" + title.replaceAll("[\\r\\n«»]", " ") + "»";
    }
    public static Result parse(String raw) {
        List<Region> out = new ArrayList<>(); int rejected = 0;
        if (raw == null || raw.length() > 12000) return new Result(out, 1);
        for (String line : raw.split("\\r?\\n")) {
            if (line.trim().isEmpty() || line.trim().matches("```[A-Za-z]*")) continue;
            Matcher m = LINE.matcher(line);
            if (!m.matches() || out.size() >= MAX_REGIONS) { rejected++; continue; }
            String[] values = m.group(3).trim().split("\\s+");
            boolean rect=m.group(1).equalsIgnoreCase("rect");
            if (rect ? values.length != 4 : (values.length < 6 || values.length > 24 || values.length % 2 != 0)) { rejected++; continue; }
            float[] xy = new float[values.length]; boolean valid = true;
            try {
                for (int i = 0; i < values.length; i++) {
                    int n = Integer.parseInt(values[i]);
                    if (n < 0 || n > 100) { valid = false; break; }
                    xy[i] = n / 100f;
                }
            } catch (NumberFormatException ex) { valid = false; }
            if (rect && valid) {
                float x=xy[0],y=xy[1],w=xy[2],h=xy[3];
                if(w<=0||h<=0||x+w>1.00001f||y+h>1.00001f){rejected++;continue;}
                xy=new float[]{x,y,x+w,y,x+w,y+h,x,y+h};
            }
            if (!valid || !polygon(xy)) { rejected++; continue; }
            out.add(new Region(0xFF000000 | Integer.parseInt(m.group(2),16), xy));
        }
        return new Result(out,rejected);
    }
    private static boolean polygon(float[] p) {
        int n=p.length/2; double area=0;
        for(int i=0;i<n;i++) {
            int j=(i+1)%n; float dx=p[2*i]-p[2*j],dy=p[2*i+1]-p[2*j+1];
            if(dx*dx+dy*dy<1e-8) return false;
            area+=(double)p[2*i]*p[2*j+1]-(double)p[2*j]*p[2*i+1];
        }
        if(Math.abs(area)/2<0.002 || Math.abs(area)/2>0.98) return false;
        for(int i=0;i<n;i++) for(int j=i+1;j<n;j++){
            if(j==i+1 || (i==0&&j==n-1)) continue;
            int k=(i+1)%n,l=(j+1)%n;
            if(intersects(p,i,k,j,l)) return false;
        }
        return true;
    }
    private static double cross(float[] p,int a,int b,int c){
        return (p[2*b]-p[2*a])*(p[2*c+1]-p[2*a+1])-(p[2*b+1]-p[2*a+1])*(p[2*c]-p[2*a]);
    }
    private static boolean intersects(float[] p,int a,int b,int c,int d){
        double x=cross(p,a,b,c),y=cross(p,a,b,d),z=cross(p,c,d,a),w=cross(p,c,d,b);
        return (x*y<0&&z*w<0)||on(p,a,b,c,x)||on(p,a,b,d,y)||on(p,c,d,a,z)||on(p,c,d,b,w);
    }
    private static boolean on(float[] p,int a,int b,int c,double cross) {
        return Math.abs(cross)<1e-7 && p[2*c]>=Math.min(p[2*a],p[2*b])-1e-7 && p[2*c]<=Math.max(p[2*a],p[2*b])+1e-7
                && p[2*c+1]>=Math.min(p[2*a+1],p[2*b+1])-1e-7 && p[2*c+1]<=Math.max(p[2*a+1],p[2*b+1])+1e-7;
    }
}
