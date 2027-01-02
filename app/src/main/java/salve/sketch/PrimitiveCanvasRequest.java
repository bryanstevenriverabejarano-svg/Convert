package salve.sketch;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A bounded literal geometric capability: one newly drawn primitive, literal colors.
 * It does not interpret arbitrary art, edit previous work, download references, or learn a motif. */
public final class PrimitiveCanvasRequest {
    private static final String COLOR="(rojo|amarillo|azul|verde|naranja|morado|violeta|rosa|negro|blanco|gris)";
    private static final Pattern COMMAND=Pattern.compile("^(?:por favor )?(?:dibuja|dibujame|traza|trazame|ilustra|ilustrame|pinta|pintame|crea|haz) (?:un|una) (triangulo|circulo|cuadrado|rectangulo) (?:de color |de )?"+COLOR+" (?:sobre|con|en) (?:un )?fondo (?:de color |de )?"+COLOR+"(?:,? por favor)?[.!]?$" );
    final String shape, foregroundWord, backgroundWord;
    public final int foreground, background;
    private PrimitiveCanvasRequest(String shape,String fg,String bg){
        this.shape=shape; foregroundWord=fg; backgroundWord=bg;
        foreground=SingleContourPaintRequest.color(fg);background=SingleContourPaintRequest.color(bg);
    }
    public static PrimitiveCanvasRequest parse(String input){
        if(input==null||input.length()>220||DrawingRequestText.requestsReferences(input))return null;
        String s=Normalizer.normalize(DrawingRequestText.command(input),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim().replaceAll("\\s+"," ");
        Matcher m=COMMAND.matcher(s);
        if(!m.matches())return null;
        return new PrimitiveCanvasRequest(m.group(1),m.group(2),m.group(3));
    }
    public boolean contrasting(){return foreground!=background;}
    public String label(){return (shape.equals("triangulo")?"triángulo":shape.equals("circulo")?"círculo":shape)+" "+foregroundWord+" sobre fondo "+backgroundWord;}
    /** Closed, normalized geometric path. All four shapes share one contract and renderer. */
    float[] boundary(){
        switch(shape){
            case "triangulo":return new float[]{.5f,.2f,.82f,.75f,.18f,.75f,.5f,.2f};
            case "cuadrado":return new float[]{.22f,.22f,.78f,.22f,.78f,.78f,.22f,.78f,.22f,.22f};
            case "rectangulo":return new float[]{.14f,.31f,.86f,.31f,.86f,.69f,.14f,.69f,.14f,.31f};
            case "circulo":float[] xy=new float[98];for(int i=0;i<48;i++){double a=2*Math.PI*i/48;xy[2*i]=(float)(.5+.32*Math.cos(a));xy[2*i+1]=(float)(.5+.32*Math.sin(a));}xy[96]=xy[0];xy[97]=xy[1];return xy;
            default:throw new IllegalStateException("Unsupported primitive");
        }
    }
    public SketchScene preview(){
        if(!contrasting())return null;
        float[] normalized=boundary(),stroke=normalized.clone();
        for(int i=0;i<stroke.length;i++)stroke[i]*=1000f;
        List<SketchPaintProgram.Region> regions=new ArrayList<>();
        regions.add(new SketchPaintProgram.Region(background,new float[]{0,0,1,0,1,1,0,1}));
        regions.add(new SketchPaintProgram.Region(foreground,Arrays.copyOf(normalized,normalized.length-2)));
        return SketchScene.literalPrimitivePreview(label(),stroke,regions,foreground);
    }
}
