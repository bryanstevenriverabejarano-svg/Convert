package salve.sketch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Objective, deliberately limited checks of the actual drawn coordinates, not model labels. */
public final class CompositionGeometryEvidence {
    private enum Form {
        CIRCLE("círculo(s)"), SQUARE("cuadrado(s)"), RECTANGLE("rectángulo(s) no cuadrados"),
        TRIANGLE("triángulo(s)"), DIAGONAL("línea(s) diagonal(es)");
        final String label;
        Form(String label) { this.label = label; }
    }

    private static final Pattern COUNT = Pattern.compile(
            "\\b(un|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|[1-9]) "
            + "(circulos?|cuadrados?|rectangulos?|triangulos?|lineas? diagonales?|linea diagonal)\\b");
    private static final Pattern NEGATED_PREFIX = Pattern.compile(
            ".*\\b(?:sin|evita|no (?:dibujes|pongas|incluyas|uses)) (?:[a-z]+ ){0,2}$");

    private CompositionGeometryEvidence() { }

    public static final class Result {
        public final int checks;
        public final List<String> missing;
        private final int shortfall;
        Result(int checks, List<String> missing, int shortfall) {
            this.checks = checks;
            this.shortfall = shortfall;
            this.missing = Collections.unmodifiableList(new ArrayList<>(missing));
        }
        public int failures() { return shortfall; }
        public String summary() {
            if (checks == 0) return "";
            return missing.isEmpty()
                    ? "Se cumplen los mínimos de " + checks + " recuentos geométricos básicos; no validan toda la composición."
                    : "Comprobación de los trazos: " + String.join("; ", missing) + ".";
        }
    }

    public static Result check(String brief, List<float[]> strokes) {
        Map<Form,Integer> wanted = requested(brief);
        if (wanted.isEmpty()) return new Result(0, Collections.emptyList(), 0);
        Map<Form,Integer> seen = new EnumMap<>(Form.class);
        if (strokes != null) for (float[] stroke: strokes) {
            Form kind = classify(stroke);
            if (kind != null) seen.put(kind, seen.getOrDefault(kind, 0) + 1);
        }
        List<String> missing = new ArrayList<>();
        int shortfall = 0;
        for (Map.Entry<Form,Integer> e : wanted.entrySet()) {
            int n = seen.getOrDefault(e.getKey(), 0);
            if (n < e.getValue()) {
                shortfall += e.getValue()-n;
                missing.add("pediste " + e.getValue() + " " + e.getKey().label + ", tracé " + n);
            }
        }
        return new Result(wanted.size(), missing, shortfall);
    }

    private static Map<Form,Integer> requested(String raw) {
        String t = SketchLibrary.normalize(raw);
        Map<Form,Integer> expected = new EnumMap<>(Form.class);
        Matcher m = COUNT.matcher(t);
        while (m.find()) {
            String prefix = t.substring(Math.max(0, m.start() - 34), m.start());
            if (NEGATED_PREFIX.matcher(prefix).matches()) continue;
            Form kind = form(m.group(2));
            if (kind == null) continue;
            // Do not sum repeated mentions: these are conservative lower-bound counts.
            expected.put(kind, Math.max(expected.getOrDefault(kind, 0), number(m.group(1))));
        }
        return expected;
    }

    private static Form form(String word) {
        if (word.startsWith("circulo")) return Form.CIRCLE;
        if (word.startsWith("cuadrado")) return Form.SQUARE;
        if (word.startsWith("rectangulo")) return Form.RECTANGLE;
        if (word.startsWith("triangulo")) return Form.TRIANGLE;
        if (word.startsWith("linea")) return Form.DIAGONAL;
        return null;
    }

    private static int number(String s) {
        switch (s) {
            case "un": case "una": case "uno": return 1;
            case "dos": return 2; case "tres": return 3; case "cuatro": return 4;
            case "cinco": return 5; case "seis": return 6; case "siete": return 7;
            case "ocho": return 8; case "nueve": return 9;
            default: return Integer.parseInt(s);
        }
    }

    /** Stroke classification after uniform normalization; never infer from the part name. */
    private static Form classify(float[] p) {
        if (p == null || p.length < 4 || p.length % 2 != 0) return null;
        for (float value : p) if (!Float.isFinite(value)) return null;
        if (p.length == 4) {
            double dx = Math.abs(p[2] - p[0]), dy = Math.abs(p[3] - p[1]);
            double length = Math.hypot(dx, dy);
            return length > 0 && dx / length > .05 && dy / length > .05 ? Form.DIAGONAL : null;
        }
        double left = p[0], right = p[0], top = p[1], bottom = p[1];
        for (int i = 2; i < p.length; i += 2) {
            left = Math.min(left,p[i]); right = Math.max(right,p[i]);
            top = Math.min(top,p[i+1]); bottom = Math.max(bottom,p[i+1]);
        }
        double w = right-left, h = bottom-top, scale = Math.max(w,h);
        if (scale <= 0) return null;
        double endpointDx=p[p.length-2]-p[0], endpointDy=p[p.length-1]-p[1], distance=Math.hypot(endpointDx,endpointDy);
        if (distance > scale*.015) {
            if (Math.abs(endpointDx)/distance<=.05 || Math.abs(endpointDy)/distance<=.05) return null;
            // Accept a straight diagonal even when the model uses a multi-point path.
            for(int i=2;i<p.length-2;i+=2)
                if(Math.abs(endpointDx*(p[i+1]-p[1])-endpointDy*(p[i]-p[0]))/distance>distance*.02) return null;
            return Form.DIAGONAL;
        }
        if (p.length >= 32 && Math.abs(w-h) <= scale*.08) {
            double r = (w+h)/4, cx = (left+right)/2, cy=(top+bottom)/2;
            boolean circular = r > 0;
            for (int i=0; i<p.length && circular; i+=2)
                if (Math.abs(Math.hypot(p[i]-cx,p[i+1]-cy)-r)>r*.10) circular=false;
            if (circular) return Form.CIRCLE;
        }
        List<double[]> vertices = new ArrayList<>();
        for (int i=0; i<p.length; i+=2) {
            double[] prev = vertices.isEmpty()?null:vertices.get(vertices.size()-1);
            if (prev==null || Math.hypot(p[i]-prev[0],p[i+1]-prev[1])>scale*.005)
                vertices.add(new double[]{p[i],p[i+1]});
        }
        if (vertices.size()>1) {
            double[] end=vertices.get(vertices.size()-1), start=vertices.get(0);
            if (Math.hypot(end[0]-start[0],end[1]-start[1])<=scale*.015) vertices.remove(vertices.size()-1);
        }
        if (vertices.size()==3) {
            double[] a=vertices.get(0),b=vertices.get(1),c=vertices.get(2);
            double twiceArea=Math.abs((b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]));
            return twiceArea>scale*scale*.02 ? Form.TRIANGLE : null;
        }
        if (vertices.size()!=4) return null;
        double[] lengths=new double[4];
        for (int i=0;i<4;i++) {
            double[] a=vertices.get(i), b=vertices.get((i+1)%4), c=vertices.get((i+2)%4);
            double dx=b[0]-a[0], dy=b[1]-a[1], ex=c[0]-b[0],ey=c[1]-b[1];
            lengths[i]=Math.hypot(dx,dy);
            double next=Math.hypot(ex,ey);
            if(lengths[i]<=scale*.01 || next<=scale*.01 || Math.abs(dx*ex+dy*ey)>.10*lengths[i]*next) return null;
        }
        double max=0,min=Double.MAX_VALUE;
        for(double len:lengths){max=Math.max(max,len);min=Math.min(min,len);}
        if(Math.abs(lengths[0]-lengths[2])>max*.08 || Math.abs(lengths[1]-lengths[3])>max*.08) return null;
        return max-min<=max*.08 ? Form.SQUARE : Form.RECTANGLE;
    }
}
