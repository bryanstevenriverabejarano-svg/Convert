package salve.sketch;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Literal edit of a unique existing painted boundary, not a new drawing or a memory write. */
public final class OutlineColorRequest {
    private static final String COLOR="(rojo|amarillo|azul|verde|naranja|morado|violeta|rosa|negro|blanco|gris)";
    private static final String SUBJECT="(?:el |la |un |una )?([\\p{L}]+(?: [\\p{L}]+){0,3}?)";
    private static final String FILL="(?: y (?:conserva|manten|deja) (?:el relleno|el interior)(?: de color| de)? "+COLOR+")?";
    private static final String EDIT="(?:cambia|pinta|colorea) (?:solo )?el contorno(?: principal)?";
    private static final Pattern DIRECT=Pattern.compile("^(?:por favor )?"+EDIT+" (?:de |del )"+SUBJECT+" (?:a|de|en) "+COLOR+FILL+"$");
    private static final Pattern PROPOSAL=Pattern.compile("^(?:por favor )?haz tu propuesta con "+SUBJECT+" *: *"+EDIT+" (?:a|de|en) "+COLOR+FILL+"$");
    public final String subject;
    public final int outlineArgb;
    /** Zero means preserve any existing fill; otherwise the supplied color must match. */
    public final int expectedFillArgb;

    private OutlineColorRequest(String subject,int stroke,int fill) {
        this.subject=SketchPaintProgram.clean(subject);outlineArgb=stroke;expectedFillArgb=fill;
    }
    private static String normalize(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).trim().replaceAll("\\s+"," ");
    }
    public static OutlineColorRequest parse(String input) {
        if(input==null||input.length()>280||input.indexOf('?')>=0||input.indexOf('\n')>=0
                ||DrawingRequestText.requestsReferences(input))return null;
        String t=normalize(DrawingRequestText.command(input)).replaceFirst("^(?:salve )?","")
                .replaceFirst("[.!]+$","").trim();
        Matcher m=DIRECT.matcher(t);
        if(!m.matches())m=PROPOSAL.matcher(t);
        if(!m.matches())return null;
        String name=SketchPaintProgram.clean(m.group(1));
        if(name.matches(".*\\b(?:recuerdo|archivo|abre|borra|busca|guarda|envia|instala|descarga)\\b.*"))return null;
        return new OutlineColorRequest(name,SingleContourPaintRequest.color(m.group(2)),
                m.group(3)==null?0:SingleContourPaintRequest.color(m.group(3)));
    }

    /** Exact named, still-live, detached preview, with one filled region. */
    public boolean matches(SketchScene scene) {
        if(scene==null||scene.motifs.size()!=1||!scene.isObservedPreview()
                ||TransientSketchPreview.resolve(scene.key)!=scene||scene.paintRegions.size()!=1)return false;
        String title=SketchPaintProgram.clean(scene.title)
                .replaceFirst(" \\(contorno editado\\)$","").replaceFirst(" \\(coloreado\\)$","");
        return subject.equals(title);
    }

    /** Match the literal fill polygon to exactly one existing closed stroke.
     * Do not infer a boundary from a nearby line, modify the fill, or recreate a motif. */
    public SketchScene preview(SketchScene scene) {
        if(!matches(scene)||!Float.isFinite(scene.width)||!Float.isFinite(scene.height)
                ||scene.width<=0||scene.height<=0||scene.strokes.size()>20)return null;
        SketchPaintProgram.Region region=scene.paintRegions.get(0);
        if(region==null||(expectedFillArgb!=0&&region.argb!=expectedFillArgb))return null;
        float[] polygon=region.points();
        if(polygon.length<6||polygon.length>2046||polygon.length%2!=0)return null;
        int selected=-1;
        for(int i=0;i<scene.strokes.size();i++) {
            float[] stroke=scene.strokes.get(i);
            if(stroke==null||stroke.length!=polygon.length+2)continue;
            int n=stroke.length;
            if(stroke[0]!=stroke[n-2]||stroke[1]!=stroke[n-1])continue;
            boolean same=true;
            for(int j=0;j<polygon.length;j+=2) {
                float x=stroke[j]/scene.width,y=stroke[j+1]/scene.height;
                if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(polygon[j])||!Float.isFinite(polygon[j+1])
                        ||x<-.001f||x>1.001f||y<-.001f||y>1.001f
                        ||Math.abs(Math.max(0,Math.min(1,x))-polygon[j])>1e-6f
                        ||Math.abs(Math.max(0,Math.min(1,y))-polygon[j+1])>1e-6f) {same=false;break;}
            }
            if(same){if(selected>=0)return null;selected=i;}
        }
        if(selected<0)return null;
        return SketchScene.outlinePreview(scene,selected,outlineArgb);
    }
}
