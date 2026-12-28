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
    enum Form {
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
        private final String measurements;
        Result(int checks, List<String> missing, int shortfall) { this(checks,missing,shortfall, ""); }
        Result(int checks, List<String> missing, int shortfall, String measurements) {
            this.checks = checks;
            this.shortfall = shortfall;
            this.measurements = measurements;
            this.missing = Collections.unmodifiableList(new ArrayList<>(missing));
        }
        public int failures() { return shortfall; }
        /** Coordinates and size measured on the normalized 0..1000 trace canvas. */
        public String measurements() { return measurements; }
        public String summary() {
            if (checks == 0) return "";
            return missing.isEmpty()
                    ? "Se cumplen los requisitos comprobados de " + checks + " controles geométricos básicos; no validan toda la composición."
                    : "Comprobación de los trazos: " + String.join("; ", missing) + ".";
        }
    }

    public static Result check(String brief, List<float[]> strokes) {
        Map<Form,Constraint> wanted = requested(brief);
        if (wanted.isEmpty()) return new Result(0, Collections.emptyList(), 0);
        Map<Form,List<Box>> seen = new EnumMap<>(Form.class);
        if (strokes != null) for (float[] stroke: strokes) {
            Form kind = classify(stroke);
            if (kind != null) seen.computeIfAbsent(kind, k -> new ArrayList<>()).add(new Box(stroke));
        }
        List<String> missing = new ArrayList<>();
        int faults = 0, checks = wanted.size();
        for (Map.Entry<Form,Constraint> e : wanted.entrySet()) {
            List<Box> boxes = seen.getOrDefault(e.getKey(), Collections.emptyList());
            Constraint c = e.getValue();
            int n = boxes.size();
            if (n < c.count || (c.exact && n > c.count)) {
                faults += Math.abs(c.count-n);
                missing.add("pediste " + c.count + " " + e.getKey().label + ", tracé " + n);
            }
            if (c.separate && e.getKey() == Form.CIRCLE && c.count >= 2 && n >= 2) {
                checks++;
                boolean separated=true;
                for (int i=0;i<n;i++) for (int j=i+1;j<n;j++)
                    if (!boxes.get(i).circlesSeparate(boxes.get(j))) separated=false;
                if (!separated) { faults++; missing.add("los círculos deben quedar separados, hay círculos que se tocan o se superponen"); }
            }
        }
        // Opposed explicit positions define relative ordering, independent of global normalization.
        for (Map.Entry<Form,Constraint> a : wanted.entrySet()) for (Map.Entry<Form,Constraint> b : wanted.entrySet()) {
            if (a.getKey() == b.getKey() || a.getValue().vertical != -1 || b.getValue().vertical != 1) continue;
            List<Box> top=seen.getOrDefault(a.getKey(), Collections.emptyList());
            List<Box> bottom=seen.getOrDefault(b.getKey(), Collections.emptyList());
            if (top.isEmpty() || bottom.isEmpty()) continue;
            checks++;
            boolean ordered=true;
            for (Box x:top) for (Box y:bottom)
                if (x.bottom > y.top + Math.min(x.height(),y.height())*.03) ordered=false;
            if (!ordered) { faults++; missing.add(a.getKey().label+" deben quedar arriba de "+b.getKey().label+" sin invadir su espacio"); }
        }

        // Horizontal order likewise requires disjoint bounding boxes.
        boolean cornerCenter=hasCornerCenter(wanted);
        boolean threeColumns=hasThreeColumns(wanted)||cornerCenter;
        for (Map.Entry<Form,Constraint> a : wanted.entrySet()) for (Map.Entry<Form,Constraint> b : wanted.entrySet()) {
            if (a.getKey()==b.getKey() || !leftOf(a.getValue().horizontal,b.getValue().horizontal)
                    || (!threeColumns&&(a.getValue().horizontal==2||b.getValue().horizontal==2))) continue;
            List<Box> left=seen.getOrDefault(a.getKey(), Collections.emptyList());
            List<Box> right=seen.getOrDefault(b.getKey(), Collections.emptyList());
            if(left.isEmpty()||right.isEmpty()) continue;
            checks++;
            boolean ordered=true;
            for(Box x:left) for(Box y:right)
                if(x.right>y.left+Math.min(x.width(),y.width())*.03)ordered=false;
            if(!ordered){faults++;missing.add(a.getKey().label+" deben quedar a la izquierda de "+b.getKey().label+" sin invadir su espacio");}
        }

        // The middle item must also lie in the central third of the outer
        // horizontal span. Activate only for the explicit three-figure list.
        Map<Form,Constraint> three = wanted;
        if(threeColumns){
            Box left=null,middle=null,right=null;
            for(Map.Entry<Form,Constraint> e:three.entrySet()){
                List<Box> boxes=seen.getOrDefault(e.getKey(),Collections.emptyList());
                if(boxes.size()!=1)continue;
                if(e.getValue().horizontal==-1)left=boxes.get(0);
                if(e.getValue().horizontal==2)middle=boxes.get(0);
                if(e.getValue().horizontal==1)right=boxes.get(0);
            }
            if(left!=null&&middle!=null&&right!=null){
                checks++;
                double width=right.right-left.left;
                double midpoint=(middle.left+middle.right)/2;
                if(width<=0||midpoint<left.left+width/3||midpoint>left.left+width*2/3){
                    faults++;missing.add("la figura central debe quedar en el tercio central de la composición");
                }
            }
        }

        if(cornerCenter){
            Box upper=null,centerBox=null,lower=null; Constraint centerConstraint=null;
            for(Map.Entry<Form,Constraint> e:wanted.entrySet()){
                List<Box> boxes=seen.getOrDefault(e.getKey(),Collections.emptyList());
                if(boxes.size()!=1)continue;
                if(e.getValue().horizontal==2){centerBox=boxes.get(0);centerConstraint=e.getValue();}
                else if(e.getValue().vertical==-1)upper=boxes.get(0);
                else lower=boxes.get(0);
            }
            if(upper!=null&&centerBox!=null&&lower!=null){
                checks+=2;
                if(upper.bottom>centerBox.top||centerBox.bottom>lower.top){
                    faults++;missing.add("la figura central debe quedar entre las dos filas sin solaparse");
                }
                double height=lower.bottom-upper.top,cy=(centerBox.top+centerBox.bottom)/2;
                if(height<=0||cy<upper.top+height/3||cy>upper.top+height*2/3){
                    faults++;missing.add("la figura central debe quedar en el tercio central vertical");
                }
                if(centerConstraint!=null&&centerConstraint.size==-1){
                    checks++;
                    if(centerBox.area()*1.05>=Math.min(upper.area(),lower.area())){
                        faults++;missing.add("la caja de la figura central pequeña debe ser menor que las otras dos");
                    }
                }
            }
        }

        // An explicitly large vs small object has a relative size criterion. A lone
        // adjective "large" has no objective reference, so only measure its box.
        for (Map.Entry<Form,Constraint> a : wanted.entrySet()) for (Map.Entry<Form,Constraint> b : wanted.entrySet()) {
            if (a.getKey()==b.getKey() || a.getValue().size!=1 || b.getValue().size!=-1) continue;
            List<Box> large=seen.getOrDefault(a.getKey(),Collections.emptyList());
            List<Box> small=seen.getOrDefault(b.getKey(),Collections.emptyList());
            if(large.isEmpty()||small.isEmpty()) continue;
            checks++;
            boolean ordered=true;
            for(Box x:large) for(Box y:small) if(x.area()<=y.area()*1.05) ordered=false;
            if(!ordered){ faults++; missing.add(a.getKey().label+" deben tener una caja mayor que "+b.getKey().label); }
        }
        StringBuilder measures=new StringBuilder();
        int measured=0;
        for(Map.Entry<Form,List<Box>> e:seen.entrySet()) {
            for(int i=0;i<e.getValue().size()&&measured<12;i++){
                Box b=e.getValue().get(i);
                if(measured++>0)measures.append("\n");
                measures.append(e.getKey().label).append(" ").append(i+1)
                    .append(": caja [").append(Math.round(b.left)).append(", ").append(Math.round(b.top))
                    .append(", ").append(Math.round(b.right)).append(", ").append(Math.round(b.bottom))
                    .append("]; ancho ").append(Math.round(b.width())).append(", alto ").append(Math.round(b.height()))
                    .append(", área de caja ").append(Math.round(b.area()));
            }
        }
        return new Result(checks, missing, faults, measures.toString());

    }


    /**
     * A layout tool, not a shape generator. Only if the complete two-row geometric brief
     * has exact counts and every existing stroke corresponds to a requested closed primitive.
     * Move/scale the model's real strokes uniformly into separate boxes, keeping relative sizes.
     * No invented shape, no change to drawings with connections or unclassified detail.
     */
    /** Narrow, closed list only; a colon introducing the complete list prevents
     * treating an arbitrary narrative containing shape names as an exhaustive recipe. */
    private static final Pattern CLOSED_LIST=Pattern.compile(
            "^(?:un|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|[1-9]) (?:circulos?|cuadrados?|rectangulos?|triangulos?)"
            +"(?: (?:arriba|abajo|a la izquierda|en el centro|a la derecha|grandes?|pequen[oa]s?|separad[oa]s?)){1,3}"
            +"(?: y (?:un|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|[1-9]) (?:circulos?|cuadrados?|rectangulos?|triangulos?)"
            +"(?: (?:arriba|abajo|a la izquierda|en el centro|a la derecha|grandes?|pequen[oa]s?|separad[oa]s?)){1,3})+$");
    /** Narrow plain-language exercise header with an explicit shape count; never a
     * request to save or to search references. A malformed list still stays local. */
    private static final Pattern BASIC_EXERCISE=Pattern.compile("^(?:(?:ejercicio (?:ficticio )?de dibujo)\\s*:\\s*)?(?:dibuja|dibujame|traza|ilustra)\\s+(dos|tres|cuatro|cinco|seis|siete|ocho|[2-8])\\s+figuras(?:\\s+separadas)?(?:\\s+sin guardar en recuerdos)?\\s*[:,]\\s*(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static String plainExercise(String raw){
        if(raw==null||raw.length()>400)return "";
        String candidate=DrawingRequestText.command(raw);
        Matcher m=BASIC_EXERCISE.matcher(candidate);
        if(!m.matches())return "";
        // Only a list of counted primitive types is in scope. Extra prose is
        // handled as ambiguous, never as the name of a web object.
        String body=m.group(2).trim();
        if(requested(body).size()<2)return "";
        if(DrawingRequestText.requestsReferences(candidate))return "";
        return "Dibuja una composicion original con "+m.group(1)+" figuras separadas: "+body;
    }
    public static boolean explicitPrimitiveExercise(String raw){return !plainExercise(raw).isEmpty();}
    public static boolean isClosedList(String brief) { return !closedList(brief).isEmpty(); }
    static String closedList(String brief) {
        FilledPrimitiveComposition filled=FilledPrimitiveComposition.parse(brief);
        if(filled!=null)return filled.geometryList();
        if(brief==null)return "";
        String plain=plainExercise(brief);
        if(!plain.isEmpty())brief=plain;
        String[] parts=brief.split(":",2);
        if(parts.length!=2)return "";
        String heading=SketchLibrary.normalize(parts[0]);
        if(!heading.matches("^(?:dibuja|dibujame|crea|haz|ilustra) una composicion original(?: de prueba| (?:de|con) (?:dos|tres|cuatro|cinco|seis|siete|ocho|[2-8]) figuras separadas)?(?: usando tu (?:propia )?imaginacion)?(?: y sin buscar en internet)?$"))
            return "";
        String[] clauses=parts[1].trim().split("[.!?;]");
        if(clauses.length>2)return "";
        if(clauses.length==2&&!SketchLibrary.normalize(clauses[1]).matches("^(?:llamala|llamalo|titula) [a-z0-9 ]+$"))return "";
        String list=SketchLibrary.normalize(clauses[0].replaceAll(",\\s*(?:y\\s+)?", " y "));
        if(!CLOSED_LIST.matcher(list).matches())return "";
        Map<Form,Constraint> wanted=requested(list);
        int n=0;boolean up=false,down=false,left=false,right=false,center=false;
        boolean diagonal=hasCornerCenter(wanted);
        for(Constraint c:wanted.values()){
            if(!c.exact||(!diagonal&&((c.vertical==0)==(c.horizontal==0))))return "";
            n+=c.count;up|=c.vertical==-1;down|=c.vertical==1;
            left|=c.horizontal==-1;right|=c.horizontal==1;center|=c.horizontal==2;
        }
        // If a heading states an exact total, require it to match the actual list.
        Matcher total=Pattern.compile(" (?:de|con) (dos|tres|cuatro|cinco|seis|siete|ocho|[2-8]) figuras").matcher(heading);
        if(total.find()&&number(total.group(1))!=n)return "";
        if(diagonal)return n==3?list:"";
        if(center) return left&&right&&!up&&!down&&wanted.size()==3&&n==3?list:"";
        return n<=8&&((up&&down&&!left&&!right)||(left&&right&&!up&&!down))?list:"";
    }

    /** Exact syntax and requested primitive categories, never coordinates. The model
     * chooses every number or can return none; validation still measures the strokes. */
    public static String closedPrimitiveGrammar(String brief) {
        String list=closedList(brief);
        if(list.isEmpty())return "";
        StringBuilder root=new StringBuilder("root ::= \"none\" | ");
        int n=0;
        for(Map.Entry<Form,Constraint> e:requested(list).entrySet()){
            String rule;
            switch(e.getKey()){
                case CIRCLE: rule="circle";break;
                case TRIANGLE: rule="triangle";break;
                case SQUARE: case RECTANGLE: rule="rect";break;
                default:return "";
            }
            for(int i=0;i<e.getValue().count;i++){
                if(n++>0)root.append(" \"\\n\" ");
                root.append(rule);
            }
        }
        if(n==0||n>8)return "";
        root.append(" \"\\n\"?\n")
            .append("circle ::= \"circle \" point \" \" positive\n")
            .append("triangle ::= \"poly \" point \" \" point \" \" point\n")
            .append("rect ::= \"rect \" point \" \" positive \" \" positive\n")
            .append("point ::= coord \" \" coord\n")
            .append("coord ::= \"0\" | positive\n")
            .append("positive ::= \"100\" | [1-9] [0-9]?\n");
        return root.toString();
    }

    /** Explain the required grammar order; the model authors all coordinates. */
    static String closedPrimitiveOrder(String brief) {
        String list=closedList(brief);
        List<String> order=new ArrayList<>();
        if(!list.isEmpty())for(Map.Entry<Form,Constraint> e:requested(list).entrySet())
            for(int i=0;i<e.getValue().count;i++)order.add(e.getKey().label);
        return String.join(", ",order);
    }

    /** Give the model per-line grammar meaning and relative regions, not any
     * shape coordinates. Shapes may be repositioned only after independent checks. */
    static String closedPrimitiveGuide(String brief) {
        String list=closedList(brief);
        if(list.isEmpty())return "";
        StringBuilder out=new StringBuilder(); int line=0;
        boolean thirds=requested(list).values().stream().anyMatch(c->c.horizontal==2);
        boolean corners=hasCornerCenter(requested(list));
        for(Map.Entry<Form,Constraint> e:requested(list).entrySet()){
            Constraint c=e.getValue();
            String zone=thirds?(c.horizontal==-1?"tercio izquierdo (x < 33)":c.horizontal==2?"tercio central (33 < x < 67)":"tercio derecho (x > 67)")
                    :c.horizontal==-1?"mitad izquierda (x < 50)":c.horizontal==1?"mitad derecha (x > 50)"
                    :c.vertical==-1?"mitad superior (y < 50)":"mitad inferior (y > 50)";
            if(FilledPrimitiveComposition.parse(brief)!=null && c.horizontal!=0 && c.vertical!=0)
                zone += c.vertical==-1?"; mitad superior (y < 50)":"; mitad inferior (y > 50)";
            if(corners)zone += c.vertical==-1?"; tercio superior (y < 33)":c.vertical==1?"; tercio inferior (y > 67)":"; tercio central vertical (33 < y < 67)";
            String format;
            switch(e.getKey()){
                case CIRCLE:format="circle cx cy radio; centro y radio positivo, el contorno debe caber";break;
                case TRIANGLE:format="poly x1 y1 x2 y2 x3 y3; tres vértices distintos no alineados";break;
                case SQUARE:format="rect x y ancho alto; ancho = alto, positivo";break;
                case RECTANGLE:format="rect x y ancho alto; ancho y alto positivos y diferentes";break;
                default:return "";
            }
            for(int i=0;i<c.count;i++){
                out.append(++line).append(". ").append(format).append("; ").append(zone);
                if(c.separate)out.append("; sin tocar las otras figuras");
                if(c.size>0)out.append("; de mayor tamaño relativo");
                if(c.size<0)out.append("; de menor tamaño relativo");
                out.append('\n');
            }
        }
        return out.toString();
    }

    /** Retain only uniquely identifiable requested forms for an exhaustive list.
     * Other recognized primitives may be discarded, never unclassified details
     * or duplicate candidates for a requested type. No original array is mutated. */
    /** A structural rejection receipt, with no raw model text or requested labels. */
    public static String closedListDiagnostic(String brief, ShapeProgram.Result raw) {
        String list=closedList(brief);
        if(list.isEmpty())return "";
        if(raw==null)return "lista sin programa";
        if(raw.strokes.size()>8)return "demasiados trazos";
        if(raw.rejected>raw.shapes)return "más trazos rechazados que válidos";
        Map<Form,Constraint> wanted=requested(list);
        Map<Form,Integer> seen=new EnumMap<>(Form.class);
        int extras=0,unclassified=0;
        for(float[] stroke:raw.strokes){
            Form form=classify(stroke);
            if(form==null)unclassified++;
            else if(!wanted.containsKey(form))extras++;
            else seen.put(form,seen.getOrDefault(form,0)+1);
        }
        int missing=0,duplicate=0;
        for(Map.Entry<Form,Constraint> e:wanted.entrySet()){
            int difference=seen.getOrDefault(e.getKey(),0)-e.getValue().count;
            missing+=Math.max(0,-difference);duplicate+=Math.max(0,difference);
        }
        return "lista: faltantes="+missing+"; duplicados="+duplicate+"; extras reconocidos="+extras+"; no clasificables="+unclassified;
    }
    public static ShapeProgram.Result fitClosedList(String brief, ShapeProgram.Result raw){
        FilledPrimitiveComposition filled=FilledPrimitiveComposition.parse(brief);
        if(filled!=null)return filled.fit(raw);
        String list=closedList(brief);
        if(list.isEmpty()||raw==null||raw.strokes.size()>8||raw.rejected>raw.shapes)return null;
        Map<Form,Constraint> wanted=requested(list);
        Map<Form,Integer> seen=new EnumMap<>(Form.class);
        List<float[]> selected=new ArrayList<>();
        for(float[] stroke:raw.strokes){
            Form form=classify(stroke);
            if(form==null)return null;
            Constraint c=wanted.get(form);
            if(c==null)continue;
            int n=seen.getOrDefault(form,0)+1;
            if(n>c.count)return null;
            seen.put(form,n);selected.add(stroke.clone());
        }
        for(Map.Entry<Form,Constraint> e:wanted.entrySet())
            if(seen.getOrDefault(e.getKey(),0)!=e.getValue().count)return null;
        ShapeProgram.Result candidate=ShapeProgram.normalize(selected,selected.size(),raw.rejected);
        candidate.closedGeometry=true; // scoped to this candidate; no global minimum change
        if(hasCornerCenter(wanted)){
            ShapeProgram.Result resized=resizeExplicitSmallCenter(candidate,wanted);
            if(resized!=null)candidate=resized;
        }
        ShapeProgram.Result corrected=hasCornerCenter(wanted)?repairCornerCenter(list,candidate,wanted):repairRows(list,candidate);
        if(corrected!=null)candidate=corrected;
        if(check(list,candidate.strokes).failures()!=0)return null;
        candidate.closedGeometry=true;
        return candidate;
    }

    /**
     * An explicit "small" center in a closed three-figure corner layout is a
     * measured relative-size constraint. Shrink only that existing contour
     * around its own center, uniformly, at most 50% in linear dimensions.
     * The original arrays and the other strokes are not modified; the normal
     * layout verifier still has final authority.
     */
    private static ShapeProgram.Result resizeExplicitSmallCenter(ShapeProgram.Result raw, Map<Form,Constraint> wanted) {
        int center=-1; double otherArea=Double.POSITIVE_INFINITY; Box middle=null;
        for(int i=0;i<raw.strokes.size();i++){
            Constraint c=wanted.get(classify(raw.strokes.get(i)));if(c==null)return null;
            Box b=new Box(raw.strokes.get(i));if(b.area()<=0)return null;
            if(c.horizontal==2){
                if(c.size!=-1)return null;
                center=i;middle=b;
            }else otherArea=Math.min(otherArea,b.area());
        }
        if(center<0||middle==null||!Double.isFinite(otherArea)||middle.area()*1.05<otherArea)return null;
        // A 10% area margin beyond the verifier's 5% terminal threshold;
        // don't transform an obviously unrelated large object into a tiny one.
        double factor=Math.sqrt(otherArea/(middle.area()*1.10));
        if(!Double.isFinite(factor)||factor<.5||factor>=1)return null;
        double cx=(middle.left+middle.right)/2,cy=(middle.top+middle.bottom)/2;
        List<float[]> moved=new ArrayList<>();
        for(int i=0;i<raw.strokes.size();i++){
            float[] stroke=raw.strokes.get(i).clone();
            if(i==center)for(int j=0;j<stroke.length;j+=2){
                stroke[j]=(float)(cx+(stroke[j]-cx)*factor);
                stroke[j+1]=(float)(cy+(stroke[j+1]-cy)*factor);
            }
            moved.add(stroke);
        }
        ShapeProgram.Result result=ShapeProgram.normalize(moved,raw.shapes,raw.rejected);
        result.closedGeometry=true;result.centerRescale=factor;
        return result;
    }

    private static ShapeProgram.Result repairCornerCenter(String list, ShapeProgram.Result raw, Map<Form,Constraint> wanted){
        if(check(list,raw.strokes).failures()==0)return null;
        List<Box> boxes=new ArrayList<>();double scale=Double.POSITIVE_INFINITY;
        for(float[] stroke:raw.strokes){
            Box b=new Box(stroke);
            if(b.width()<=0||b.height()<=0)return null;
            boxes.add(b);scale=Math.min(scale,Math.min(270/b.width(),270/b.height()));
        }
        if(!Double.isFinite(scale)||scale<=0)return null;
        List<float[]> moved=new ArrayList<>();
        for(int i=0;i<raw.strokes.size();i++){
            Constraint c=wanted.get(classify(raw.strokes.get(i)));if(c==null)return null;
            Box b=boxes.get(i);
            double x=c.horizontal==-1?1000.0/6:c.horizontal==1?5000.0/6:500;
            double y=c.vertical==-1?1000.0/6:c.vertical==1?5000.0/6:500;
            double w=b.width()*scale,h=b.height()*scale;
            List<float[]> fit=PartPlan.fitInto(Collections.singletonList(raw.strokes.get(i)),
                    new float[]{(float)(x-w/2),(float)(y-h/2),(float)(x+w/2),(float)(y+h/2)},false);
            if(fit.size()!=1)return null;moved.add(fit.get(0));
        }
        ShapeProgram.Result result=ShapeProgram.normalize(moved,raw.shapes,raw.rejected);
        result.closedGeometry=true;
        result.centerRescale=raw.centerRescale;
        return check(list,result.strokes).failures()==0?result:null;
    }

    public static ShapeProgram.Result repairRows(String brief, ShapeProgram.Result raw) {
        if(raw==null||!raw.isUsable()||raw.strokes.size()>8||check(brief,raw.strokes).failures()==0) return null;
        String t=SketchLibrary.normalize(brief);
        boolean horizontal=!closedList("Dibuja una composicion original: "+brief).isEmpty() && requested(brief).values().stream().allMatch(c->c.horizontal!=0&&c.vertical==0);
        if((!horizontal&&t.matches(".*\\b(?:izquierda|derecha)\\b.*"))||t.matches(".*\\b(?:conect\\w*|superpon\\w*|dentro|entre|detras|delante|encima de|debajo de|tocando)\\b.*"))
            return null;
        Map<Form,Constraint> wanted=requested(brief);
        Map<Form,Integer> seen=new EnumMap<>(Form.class);
        List<Integer> top=new ArrayList<>(),middle=new ArrayList<>(),bottom=new ArrayList<>();
        int count=0;
        for(Map.Entry<Form,Constraint> e:wanted.entrySet()){
            Constraint c=e.getValue();
            if(!c.exact||(horizontal?c.horizontal:c.vertical)==0||(!horizontal&&c.horizontal!=0)||e.getKey()==Form.DIAGONAL) return null;
            count+=c.count;
        }
        if(wanted.size()<2||count!=raw.strokes.size())return null;
        List<Box> original=new ArrayList<>();
        for(int i=0;i<raw.strokes.size();i++){
            float[] stroke=raw.strokes.get(i);
            Form kind=classify(stroke);
            Constraint c=wanted.get(kind);
            if(c==null)return null;
            seen.put(kind,seen.getOrDefault(kind,0)+1);
            original.add(new Box(stroke));
            int position=horizontal?c.horizontal:c.vertical;
            (position==-1?top:position==2?middle:bottom).add(i);
        }
        for(Map.Entry<Form,Constraint> e:wanted.entrySet())
            if(seen.getOrDefault(e.getKey(),0)!=e.getValue().count)return null;
        if(top.isEmpty()||bottom.isEmpty())return null;
        List<List<Integer>> rows=middle.isEmpty()?java.util.Arrays.asList(top,bottom):java.util.Arrays.asList(top,middle,bottom);
        double cross=rows.size()==3?280:400;
        // Keep all inter-object size ratios. Slots are derived from number of actual strokes.
        double scale=Double.POSITIVE_INFINITY;
        for(List<Integer> row:rows) {
            double cell=960.0/row.size();
            row.sort(java.util.Comparator.comparingDouble(i->horizontal?(original.get(i).top+original.get(i).bottom)/2:(original.get(i).left+original.get(i).right)/2));
            for(int i:row){
                Box b=original.get(i);
                double w=b.right-b.left, h=b.height();
                if(w<=0||h<=0)return null;
                scale=Math.min(scale,horizontal?Math.min((cell-36)/h,cross/w):Math.min((cell-36)/w,cross/h));
            }
        }
        if(!Double.isFinite(scale)||scale<=0)return null;
        List<float[]> moved=new ArrayList<>(Collections.nCopies(raw.strokes.size(),null));
        for(int r=0;r<rows.size();r++){
            List<Integer> row=rows.get(r);
            double cell=960.0/row.size(), cy=rows.size()==3?(r+0.5)*1000.0/3:(r==0?240:760);
            for(int j=0;j<row.size();j++){
                int i=row.get(j); Box b=original.get(i);
                double cx=20+cell*(j+.5), w=(b.right-b.left)*scale, h=b.height()*scale;
                double x=horizontal?cy:cx,y=horizontal?cx:cy;
                float[] target={(float)(x-w/2),(float)(y-h/2),(float)(x+w/2),(float)(y+h/2)};
                List<float[]> fitted=PartPlan.fitInto(Collections.singletonList(raw.strokes.get(i)),target,false);
                if(fitted.size()!=1)return null;
                moved.set(i,fitted.get(0));
            }
        }
        ShapeProgram.Result corrected=ShapeProgram.normalize(moved,raw.shapes,raw.rejected);
        corrected.closedGeometry=raw.closedGeometry;
        corrected.parts.addAll(raw.parts);
        corrected.summary=raw.summary;
        // Never select the layout just because the renderer could place it.
        return check(brief,corrected.strokes).failures()==0?corrected:null;
    }

    private static final class Box {
        double left, right, top, bottom;
        Box(float[] p) {
            left=right=p[0]; top=bottom=p[1];
            for(int i=2;i<p.length;i+=2) {
                left=Math.min(left,p[i]); right=Math.max(right,p[i]);
                top=Math.min(top,p[i+1]); bottom=Math.max(bottom,p[i+1]);
            }
        }
        double width(){return right-left;}
        double height(){return bottom-top;}
        double area(){return width()*height();}
        double radius(){return (right-left+bottom-top)/4;}
        boolean circlesSeparate(Box b) {
            double d=Math.hypot((left+right-b.left-b.right)/2, (top+bottom-b.top-b.bottom)/2);
            return d>radius()+b.radius();
        }
    }

    private static final class Constraint {
        int count, vertical, horizontal, size;
        boolean exact, separate;
        Constraint(int count, boolean exact, int vertical, boolean separate, int size) {
            this.count=count; this.exact=exact; this.vertical=vertical; this.separate=separate; this.size=size;
        }
    }

    private static final Pattern MINIMUM=Pattern.compile(".*\\b(?:al menos|como minimo|minimo|por lo menos)\\s*$");
    private static final Pattern AMBIGUOUS=Pattern.compile(".*\\b(?:mas de|hasta|entre|menos de|aproximadamente|unos|unas)\\s*$");
    private static final Pattern ABOVE=Pattern.compile("\\barriba\\b");
    private static final Pattern BELOW=Pattern.compile("\\babajo\\b");
    private static final Pattern LEFT=Pattern.compile("\\ba la izquierda\\b");
    private static final Pattern RIGHT=Pattern.compile("\\ba la derecha\\b");
    private static final Pattern CENTER=Pattern.compile("\\ben el centro\\b");
    private static boolean leftOf(int a,int b){return a==-1&&(b==1||b==2)||a==2&&b==1;}
    private static boolean hasCornerCenter(Map<Form,Constraint> wanted){
        if(wanted.size()!=3||wanted.values().stream().anyMatch(c->!c.exact||c.count!=1))return false;
        Constraint center=null,left=null,right=null;
        for(Constraint c:wanted.values()){
            if(c.horizontal==2)center=c;else if(c.horizontal==-1)left=c;else if(c.horizontal==1)right=c;
        }
        return center!=null&&center.vertical==0&&left!=null&&right!=null&&left.vertical!=0&&right.vertical==-left.vertical;
    }
    private static boolean hasThreeColumns(Map<Form,Constraint> wanted){
        return wanted.size()==3&&wanted.values().stream().allMatch(c->c.exact&&c.count==1&&c.vertical==0&&c.horizontal!=0)
                && wanted.values().stream().anyMatch(c->c.horizontal==-1)
                && wanted.values().stream().anyMatch(c->c.horizontal==1)
                && wanted.values().stream().anyMatch(c->c.horizontal==2);
    }
    private static final Pattern SEPARATE=Pattern.compile("\\bseparad[oa]s?\\b");
    private static final Pattern LARGE=Pattern.compile("\\bgrandes?\\b");
    private static final Pattern SMALL=Pattern.compile("\\bpequen[oa]s?\\b");

    private static Map<Form,Constraint> requested(String raw) {
        String t = SketchLibrary.normalize(raw);
        Map<Form,Constraint> expected = new EnumMap<>(Form.class);
        Matcher m = COUNT.matcher(t);
        while (m.find()) {
            String prefix = t.substring(Math.max(0, m.start() - 34), m.start());
            if (NEGATED_PREFIX.matcher(prefix).matches() || AMBIGUOUS.matcher(prefix).matches()) continue;
            Form kind = form(m.group(2));
            if (kind == null) continue;
            // Accept simple immediate modifiers; avoid attaching another clause's position.
            String tail=t.substring(m.end()).trim();
            String suffix=tail.split("\\b(?:y|o|con|que|pero|sin|no)\\b",2)[0].trim();
            Matcher next=COUNT.matcher(suffix);
            if (next.find()) suffix=suffix.substring(0,next.start());
            if (suffix.length()>38) suffix=suffix.substring(0,38);
            boolean up=ABOVE.matcher(suffix).find(), down=BELOW.matcher(suffix).find();
            boolean sep=SEPARATE.matcher(suffix).find();
            boolean left=LEFT.matcher(suffix).find(),right=RIGHT.matcher(suffix).find(),center=CENTER.matcher(suffix).find();
            int horizontal=(left?1:0)+(right?1:0)+(center?1:0)!=1?0:left?-1:right?1:2;
            boolean big=LARGE.matcher(suffix).find(),little=SMALL.matcher(suffix).find();
            int size=big==little?0:big?1:-1;
            boolean exact=!MINIMUM.matcher(prefix).matches()
                    && !tail.matches("^(?:o mas|como minimo|al menos|por lo menos).*");
            Constraint previous=expected.get(kind);
            int count=number(m.group(1)), vertical=up==down?0:up?-1:1;
            // Repeated mentions are ambiguous (not additive) and are only lower bounds.
            if (previous!=null) {
                count=Math.max(previous.count,count);
                exact=false; vertical=0; horizontal=0; sep=false; size=0;
            }
            Constraint constraint=new Constraint(count,exact,vertical,sep,size);
            constraint.horizontal=horizontal;
            expected.put(kind,constraint);
        }
        return expected;
    }

    static Form form(String word) {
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
    static Form classify(float[] p) {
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
