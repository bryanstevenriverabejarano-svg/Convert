package salve.sketch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A color-only request for the exact last displayed named object. No repertoire lookup,
 * no visual model, no new contour, no write. Only an unambiguous principal closed boundary. */
public final class SingleContourPaintRequest {
    private static final String COLOR="(rojo|amarillo|azul|verde|naranja|morado|violeta|rosa|negro|blanco|gris)";
    private static final String SUBJECT="(?:el |la |los |las |un |una )?([\\p{L}]+(?: [\\p{L}]+){0,3}?)";
    private static final String RECENT="(?: que acabas de dibujar)?";
    private static final Pattern BEFORE=Pattern.compile("^(?:pinta|colorea|rellena) de "+COLOR+" (?:el interior de )?"+SUBJECT+RECENT+"$");
    private static final Pattern AFTER=Pattern.compile("^(?:pinta|colorea|rellena) (?:el interior de )?"+SUBJECT+RECENT+" de "+COLOR+"$");
    private static final Pattern SAFE_SUFFIX=Pattern.compile(
            "^(?:muestra(?:me)? el (?:resultado|dibujo(?: pintado)?) en el chat|no (?:lo )?guardes en (?:tus |los )?recuerdos|sin guardar en recuerdos)$");
    public final String subject;
    public final int argb;
    private SingleContourPaintRequest(String subject,int argb){this.subject=subject;this.argb=argb;}

    public static SingleContourPaintRequest parse(String input){
        if(input==null||input.length()>280||DrawingRequestText.requestsReferences(input))return null;
        String t=DrawingRequestText.command(input);
        String[] parts=t.split("[.!?;]");
        if(parts.length<1||parts.length>3)return null;
        for(int i=1;i<parts.length;i++)if(!SAFE_SUFFIX.matcher(normalize(parts[i])).matches())return null;
        Matcher before=BEFORE.matcher(normalize(parts[0])),after=AFTER.matcher(normalize(parts[0]));
        String subject,color;
        if(before.matches()){color=before.group(1);subject=before.group(2);}
        else if(after.matches()){subject=after.group(1);color=after.group(2);}
        else return null;
        // Generic "dibujo" belongs to the existing paint workflow, not an object match.
        if(subject.equals("dibujo")||subject.equals("boceto")||subject.contains("recuerdo"))return null;
        return new SingleContourPaintRequest(SketchPaintProgram.clean(subject),color(color));
    }

    private static String normalize(String s){return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim().replaceAll("\\s+"," ");}

    static int color(String word){
        switch(word){
            case "rojo":return 0xFFFF0000;case "amarillo":return 0xFFFFFF00;case "azul":return 0xFF0000FF;
            case "verde":return 0xFF008000;case "naranja":return 0xFFFFA500;
            case "morado":case "violeta":return 0xFF800080;case "rosa":return 0xFFFFC0CB;
            case "negro":return 0xFF000000;case "blanco":return 0xFFFFFFFF;case "gris":return 0xFF808080;
            default: throw new IllegalArgumentException("color no reconocido");
        }
    }

    public boolean matches(SketchScene scene){
        return scene!=null && scene.motifs.size()==1 && subject.equals(scene.isObservedPreview()?SketchScene.editSubject(scene.title):SketchPaintProgram.clean(scene.title))
                && (!scene.isObservedPreview()||TransientSketchPreview.resolve(scene.key)==scene);
    }

    /** Fill the principal non-self-intersecting closed contour only. For multiple
     * comparably sized closed regions, uncertainty wins; no manual choice is invented. */
    public SketchScene preview(SketchScene scene){
        if(!matches(scene)||!Float.isFinite(scene.width)||!Float.isFinite(scene.height)||scene.width<=0||scene.height<=0||scene.paintRegions.size()>1
                ||scene.strokes.size()>20)return null;
        float[] best=null;
        double max=0,second=0;
        for(float[] stroke:scene.strokes){
            if(stroke==null||stroke.length<8||stroke.length%2!=0)continue;
            int n=stroke.length;
            // Do not close a broken contour or guess missing geometry.
            if(stroke[0]!=stroke[n-2]||stroke[1]!=stroke[n-1])continue;
            if(n>2048)return null;
            float[] region=new float[n-2];
            for(int i=0;i<region.length;i+=2){
                float x=stroke[i]/scene.width,y=stroke[i+1]/scene.height;
                if(!Float.isFinite(x)||!Float.isFinite(y)||x<-.001f||x>1.001f||y<-.001f||y>1.001f)return null;
                region[i]=Math.max(0,Math.min(1,x));region[i+1]=Math.max(0,Math.min(1,y));
            }
            double a=area(region);
            if(a<.002)continue;
            if(!simple(region))return null; // a meaningful invalid closed contour cannot be ignored
            if(a>max){second=max;max=a;best=region;}else second=Math.max(second,a);
        }
        if(best==null||max<.03||second*4>=max)return null;
        // A recolor is allowed only if the existing fill is exactly the validated principal polygon.
        if(!scene.paintRegions.isEmpty()){
            if(!scene.isObservedPreview()||TransientSketchPreview.resolve(scene.key)!=scene)return null;
            SketchPaintProgram.Region existing=scene.paintRegions.get(0);
            if(existing==null)return null;
            float[] previous=existing.points();
            if(previous.length!=best.length)return null;
            for(int i=0;i<best.length;i++)if(!Float.isFinite(previous[i])||Math.abs(previous[i]-best[i])>1e-6f)return null;
        }
        return SketchScene.paintedPreview(scene,new SketchPaintProgram.Result(
                Collections.singletonList(new SketchPaintProgram.Region(argb,best)),0));
    }

    private static double area(float[] p){
        double a=0;
        for(int i=0;i<p.length;i+=2){int j=(i+2)%p.length;a+=(double)p[i]*p[j+1]-(double)p[j]*p[i+1];}
        return Math.abs(a)/2;
    }
    private static double cross(float[] p,int i,int j,int k){
        return ((double)p[j]-p[i])*((double)p[k+1]-p[i+1])-((double)p[j+1]-p[i+1])*((double)p[k]-p[i]);
    }
    private static boolean intersects(float[] p,int a,int b,int c,int d){
        if(Math.max(p[a],p[b])<Math.min(p[c],p[d])||Math.max(p[c],p[d])<Math.min(p[a],p[b])
                ||Math.max(p[a+1],p[b+1])<Math.min(p[c+1],p[d+1])||Math.max(p[c+1],p[d+1])<Math.min(p[a+1],p[b+1]))return false;
        double ab1=cross(p,a,b,c),ab2=cross(p,a,b,d),cd1=cross(p,c,d,a),cd2=cross(p,c,d,b);
        return (ab1==0||ab2==0||Math.signum(ab1)!=Math.signum(ab2))
                &&(cd1==0||cd2==0||Math.signum(cd1)!=Math.signum(cd2));
    }
    private static boolean simple(float[] p){
        for(int i=0;i<p.length;i+=2){
            int j=(i+2)%p.length;
            if(p[i]==p[j]&&p[i+1]==p[j+1])return false;
            for(int k=i+4;k<p.length;k+=2){
                int l=(k+2)%p.length;
                if(l==i)continue;
                if(intersects(p,i,j,k,l))return false;
            }
        }
        return true;
    }
}
