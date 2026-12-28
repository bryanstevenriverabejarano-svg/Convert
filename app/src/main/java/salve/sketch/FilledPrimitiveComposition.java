package salve.sketch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Typed, bounded contract for user-specified filled geometric figures.
 * The model authors contours; the renderer applies only literal requested colors.
 * This is not an art generator or a repair of missing/duplicate shapes. */
public final class FilledPrimitiveComposition {
    private static final Pattern HEAD = Pattern.compile(
            "^(?:dibuja|dibujame|traza|ilustra|crea|haz) una composicion (?:geometrica (?:nueva|original)|original geometrica|original)"
            + "(?: sin (?:usar|utilizar) (?:el |tu )?repertorio)?\\s*:\\s*(.+)$");
    private static final Pattern ITEM = Pattern.compile(
            "^(?:un|una|uno|1) (triangulo|circulo|rectangulo|cuadrado) "
            + "(rojo|amarillo|azul|verde|naranja|morado|violeta|rosa|negro|blanco|gris)"
            + " ((?:arriba|abajo|a la izquierda|a la derecha)(?: (?:arriba|abajo|a la izquierda|a la derecha))?)$");
    private static final Pattern FILL = Pattern.compile(
            "^(?:colorea|rellena|pinta) (?:el )?interior de (?:cada|las) figura(?:s)?"
            + "(?: y muestra (?:el )?dibujo en el chat)?$");
    private static final Pattern NO_SAVE = Pattern.compile("^(?:no (?:lo )?guardes|sin guardar) en (?:tus |los )?recuerdos$");

    private static final class Item {
        final CompositionGeometryEvidence.Form form;
        final String word, position;
        final int argb, horizontal, vertical;
        Item(CompositionGeometryEvidence.Form form, String word, String position, int argb) {
            this.form=form; this.word=word; this.position=position; this.argb=argb;
            horizontal=position.contains("izquierda")?-1:position.contains("derecha")?1:0;
            vertical=position.contains("arriba")?-1:position.contains("abajo")?1:0;
        }
    }

    private final Map<CompositionGeometryEvidence.Form,Item> items;
    private FilledPrimitiveComposition(Map<CompositionGeometryEvidence.Form,Item> items) {
        this.items=Collections.unmodifiableMap(items);
    }

    /** Only explicit complete commands, unique primitive categories, literal colors. */
    public static FilledPrimitiveComposition parse(String input) {
        if(input==null||input.length()>400||DrawingRequestText.requestsReferences(input))return null;
        String t=DrawingRequestText.command(input);
        // Keep punctuation until splitting; reject unknown trailing instructions.
        String[] parts=t.trim().split("[.!?;]");
        if(parts.length<2||parts.length>4)return null;
        String heading=normalize(parts[0]);
        Matcher h=HEAD.matcher(heading);
        if(!h.matches())return null;
        boolean fill=false;
        for(int i=1;i<parts.length;i++){
            String clause=normalize(parts[i]);
            if(FILL.matcher(clause).matches()&&!fill)fill=true;
            else if(!NO_SAVE.matcher(clause).matches()&&!clause.equals("muestra el dibujo en el chat"))return null;
        }
        if(!fill)return null;
        String list=h.group(1).replaceAll(",\\s*(?:y\\s+)?"," y ");
        // normalize() intentionally keeps comma/colon separators until here.
        Map<CompositionGeometryEvidence.Form,Item> items=new EnumMap<>(CompositionGeometryEvidence.Form.class);
        for(String element:list.split("\\s+y\\s+")){
            Matcher m=ITEM.matcher(element.trim());
            if(!m.matches())return null;
            String pos=m.group(3);
            if((pos.contains("arriba")&&pos.contains("abajo"))||(pos.contains("izquierda")&&pos.contains("derecha")))return null;
            CompositionGeometryEvidence.Form form=CompositionGeometryEvidence.form(m.group(1));
            if(form==null||items.containsKey(form))return null;
            items.put(form,new Item(form,m.group(1),pos,color(m.group(2))));
        }
        if(items.size()<2||items.size()>4)return null;
        // Every pair needs at least one opposed explicit axis; no ambiguous overlap layout.
        for(Item a:items.values())for(Item b:items.values())if(a!=b
                &&a.horizontal*b.horizontal!=-1&&a.vertical*b.vertical!=-1)return null;
        return new FilledPrimitiveComposition(items);
    }

    private static String normalize(String s) {
        return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT).trim().replaceAll("\\s+"," ");
    }

    private static int color(String word) {
        switch(word) {
            case "rojo": return 0xFFFF0000;
            case "amarillo": return 0xFFFFFF00;
            case "azul": return 0xFF0000FF;
            case "verde": return 0xFF008000;
            case "naranja": return 0xFFFFA500;
            case "morado": case "violeta": return 0xFF800080;
            case "rosa": return 0xFFFFC0CB;
            case "negro": return 0xFF000000;
            case "blanco": return 0xFFFFFFFF;
            case "gris": return 0xFF808080;
            default: throw new IllegalArgumentException("color no reconocido");
        }
    }

    String geometryList() {
        List<String> list=new ArrayList<>();
        for(Item item:items.values())list.add("un "+item.word+" "+item.position);
        return String.join(" y ",list);
    }

    /** Reject every extra, missing or rejected stroke; don't merge duplicate outlines. */
    ShapeProgram.Result fit(ShapeProgram.Result raw) {
        if(raw==null||raw.rejected!=0||raw.shapes!=items.size()||raw.strokes.size()!=items.size()||!raw.parts.isEmpty())return null;
        Map<CompositionGeometryEvidence.Form,float[]> seen=new EnumMap<>(CompositionGeometryEvidence.Form.class);
        for(float[] stroke:raw.strokes){
            CompositionGeometryEvidence.Form form=CompositionGeometryEvidence.classify(stroke);
            if(!items.containsKey(form)||seen.put(form,stroke)!=null)return null;
        }
        if(CompositionGeometryEvidence.check(geometryList(),raw.strokes).failures()!=0)return null;
        List<float[]> cloned=new ArrayList<>();
        for(float[] stroke:raw.strokes)cloned.add(stroke.clone());
        ShapeProgram.Result result=new ShapeProgram.Result(cloned,raw.shapes,0,raw.aspect);
        result.closedGeometry=true;
        return result;
    }

    /** Exact same sampled boundary as the model's validated contour; coordinates are
     * only transformed to the existing renderer's normalized scene space. */
    SketchPaintProgram.Result paint(SketchScene scene) {
        if(scene==null||scene.strokes.size()!=items.size()||scene.width<=0||scene.height<=0)return null;
        List<SketchPaintProgram.Region> regions=new ArrayList<>();
        java.util.Set<CompositionGeometryEvidence.Form> seen=new java.util.HashSet<>();
        for(float[] stroke:scene.strokes){
            CompositionGeometryEvidence.Form form=CompositionGeometryEvidence.classify(stroke);
            Item item=items.get(form);
            if(item==null||!seen.add(form)||stroke.length<8||stroke.length>122)return null;
            int n=stroke.length-2; // closing endpoint repeated by primitive grammar
            float[] region=new float[n];
            for(int i=0;i<n;i+=2){
                float x=stroke[i]/scene.width,y=stroke[i+1]/scene.height;
                if(!Float.isFinite(x)||!Float.isFinite(y)||x<-.00001f||x>1.00001f||y<-.00001f||y>1.00001f)return null;
                region[i]=Math.max(0,Math.min(1,x));region[i+1]=Math.max(0,Math.min(1,y));
            }
            regions.add(new SketchPaintProgram.Region(item.argb,region));
        }
        return new SketchPaintProgram.Result(regions,0);
    }
}
