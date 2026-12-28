package salve.core.scene;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only public synthetic geometry requests enter the resident isolated text adapter. */
public final class ObjectLabModel {
    private static String normalize(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    private static final Pattern PART=Pattern.compile("([1-4])\\s+(circulo[s]?|rectangulo[s]?|triangulo[s]?)");
    public static boolean requested(String input){
        return input!=null&&normalize(input.trim()).matches("(?s)^laboratorio de objetos\\s*:.*");
    }
    public static Map<ObjectLab.Shape,Integer> request(String input){
        if(!requested(input)||input.length()>180)return null;
        String text=normalize(input.trim());String body=text.substring(text.indexOf(':')+1).trim()
                .replaceFirst("[.!?…]+$","").trim().replaceAll("\\s+y\\s+",",");
        String[] parts=body.split(",",-1);
        if(parts.length<1||parts.length>3)return null;
        Map<ObjectLab.Shape,Integer> counts=new EnumMap<>(ObjectLab.Shape.class);int total=0;
        for(String part:parts){
            Matcher m=PART.matcher(part.trim());if(!m.matches())return null;
            int n=Integer.parseInt(m.group(1));String label=m.group(2);
            ObjectLab.Shape shape=label.startsWith("circulo")?ObjectLab.Shape.CIRCLE:label.startsWith("rectangulo")?ObjectLab.Shape.RECT:ObjectLab.Shape.TRIANGLE;
            if(counts.put(shape,n)!=null)return null;total+=n;
        }
        return total<=8?Collections.unmodifiableMap(counts):null;
    }
    public enum Rejection {
        FORMAT("El formato está incompleto o no coincide con LAB1."),
        COUNT("Los tipos o cantidades de figuras no coinciden con el encargo."),
        ID("Hay identificadores inválidos o repetidos."),
        HIDDEN("Una figura inicial estaba oculta."),
        BOUNDS("Una figura tiene coordenadas, escala o giro fuera de los límites."),
        OVERLAP("Dos figuras iniciales quedan demasiado cerca o superpuestas."),
        RULE_REFERENCE("Una regla se refiere a un objeto inexistente."),
        RULE_ACTION("Una regla de interacción no es válida o intenta mover fuera del lienzo.");
        public final String explanation;
        Rejection(String explanation){this.explanation=explanation;}
    }
    public static final class Attempt {
        public final ObjectLab.Spec spec;public final CoverScene.Status status;
        public final Rejection rejection;public final int proposals;
        private Attempt(ObjectLab.Spec spec,CoverScene.Status status,Rejection rejection,int proposals){
            this.spec=spec;this.status=status;this.rejection=rejection;this.proposals=proposals;
        }
        public static Attempt failure(CoverScene.Status status){return new Attempt(null,status,null,0);}
        public String message(){
            if(status==CoverScene.Status.INVALID_SCENE)return "El modelo respondió, pero la propuesta no se aceptó. "
                    +(rejection==null?"La escena no pasó la validación.":rejection.explanation)
                    +(proposals>1?" Se comprobó también una segunda propuesta.":"");
            if(status==CoverScene.Status.BAD_REQUEST)return "Escribe: Laboratorio de objetos: 1 círculo, 1 rectángulo, 1 triángulo.";
            return CoverScene.Attempt.failure(status).message();
        }
    }

    /** Grid cells are admissible regions, not fixed object coordinates. Multiple positions, scales,
     * rotations, colors and ID suffixes remain available for the model. The gap protects initial selection. */
    private static final class Layout {
        final int count,cols,rows,scaleMax,margin;
        Layout(Map<ObjectLab.Shape,Integer> wanted){
            int n=0;for(int value:wanted.values())n+=value;count=n;
            cols=(int)Math.ceil(Math.sqrt(n));rows=(n+cols-1)/cols;
            int cell=Math.min(ObjectLab.WORLD/cols,ObjectLab.WORLD/rows);
            scaleMax=Math.min(n==1?180:140,((int)Math.floor((cell-90)/(2*Math.sqrt(2))))/10*10);
            margin=(int)Math.ceil(Math.sqrt(2)*scaleMax)+6;
        }
        int first(int cell,int divisions){return ((cell*ObjectLab.WORLD/divisions+margin+9)/10)*10;}
        int last(int cell,int divisions){return (((cell+1)*ObjectLab.WORLD/divisions-margin)/10)*10;}
    }
    private static void choices(StringBuilder b,String rule,int from,int to,int step){
        b.append(rule).append(" ::= ");boolean first=true;
        for(int i=from;i<=to;i+=step){if(!first)b.append(" | ");first=false;b.append('"').append(i).append('"');}
        b.append('\n');
    }
    /** Grammar is a bounded choice space. It cannot manufacture a valid scene or silently repair output. */
    public static String grammar(Map<ObjectLab.Shape,Integer> wanted){
        if(wanted==null||wanted.isEmpty())return "";
        int total=0;for(Map.Entry<ObjectLab.Shape,Integer> entry:wanted.entrySet()){
            if(entry.getKey()==null||entry.getKey()==ObjectLab.Shape.PATH||entry.getValue()==null||entry.getValue()<1||entry.getValue()>4)return "";
            total+=entry.getValue();
        }
        if(total>8)return "";
        Layout layout=new Layout(wanted);
        StringBuilder b=new StringBuilder("root ::= \"LAB1\"");
        int slot=0;
        for(Map.Entry<ObjectLab.Shape,Integer> entry:wanted.entrySet())for(int i=0;i<entry.getValue();i++){
            int col=slot%layout.cols,row=slot/layout.cols;
            b.append(" \"\\nO \" id").append(slot).append(" \" ").append(entry.getKey())
                    .append(" - \" color \" \" cx").append(col).append(" \" \" cy").append(row)
                    .append(" \" \" rot \" \" size \" ON\"");slot++;
        }
        b.append(" rule? rule? rule? \"\\n\"?\n");
        for(int i=0;i<layout.cols;i++)choices(b,"cx"+i,layout.first(i,layout.cols),layout.last(i,layout.cols),10);
        for(int i=0;i<layout.rows;i++)choices(b,"cy"+i,layout.first(i,layout.rows),layout.last(i,layout.rows),10);
        choices(b,"size",30,layout.scaleMax,10);choices(b,"rot",-180,180,15);
        for(int i=0;i<layout.count;i++){
            // Stable technical prefix is unique by slot; the model chooses the descriptive suffix.
            b.append("id").append(i).append(" ::= \"").append((char)('A'+i)).append("\" suffix\n");
        }
        b.append("suffix ::= [A-Z0-9_]? [A-Z0-9_]? [A-Z0-9_]? [A-Z0-9_]? [A-Z0-9_]? [A-Z0-9_]? [A-Z0-9_]?\n");
        if(layout.count==1)b.append("id ::= \"A\" suffix\n");
        else b.append("id ::= [A-").append((char)('A'+layout.count-1)).append("] suffix\n");
        b.append("rule ::= \"\\nON TAP \" id \" MOVE \" id \" \" dest \" \" dest\n");
        // Rule destination admits only coordinates safe even for the largest rotated primitive.
        choices(b,"dest",((layout.margin+9)/10)*10,((ObjectLab.WORLD-layout.margin)/10)*10,20);
        b.append("color ::= \"BLUE\" | \"WHITE\" | \"GREEN\" | \"RED\" | \"YELLOW\" | \"GRAY\"\n");
        return b.toString();
    }
    private static String prompt(Map<ObjectLab.Shape,Integer> wanted){
        StringBuilder count=new StringBuilder();for(Map.Entry<ObjectLab.Shape,Integer> x:wanted.entrySet())count.append(x.getKey()).append('=').append(x.getValue()).append(' ');
        Layout layout=new Layout(wanted);
        return "Crea una escena geométrica pública temporal con exactamente estas figuras: "+count+
            ". Devuelve únicamente LAB1 en la primera línea, seguido de una línea por figura: O ID TIPO - COLOR X Y ROT SCALE ON. " +
            "IDs únicos con prefijos técnicos A, B, C, etcétera en orden; elige un sufijo corto que describa cada figura. " +
            "Elige COLOR BLUE, WHITE, GREEN, RED, YELLOW o GRAY. X/Y elige coordenadas dentro de las regiones admitidas por la gramática; giro de -180 a 180, tamaño de 30 a "+layout.scaleMax+". " +
            "Puedes omitir todas las reglas. Si añades ON TAP ID MOVE ID X Y, usa identificadores EXACTOS de figuras ya creadas, no nombres nuevos. " +
            "No agregues explicación, código, rutas, dibujos externos ni otros objetos.";
    }
    private static final class Validation {
        final ObjectLab.Spec spec;final Rejection failure;
        Validation(ObjectLab.Spec spec,Rejection failure){this.spec=spec;this.failure=failure;}
    }
    private static Validation reject(Rejection reason){return new Validation(null,reason);}
    public static Attempt proposeDiagnostic(String input,BooleanSupplier current,java.util.function.BiFunction<String,String,CoverScene.ModelOutput> resident){
        Map<ObjectLab.Shape,Integer> wanted=request(input);
        if(wanted==null)return Attempt.failure(CoverScene.Status.BAD_REQUEST);
        if(!current.getAsBoolean())return Attempt.failure(CoverScene.Status.CANCELLED);
        String prompt=prompt(wanted),grammar=grammar(wanted);
        if(grammar.length()>4096)return Attempt.failure(CoverScene.Status.ERROR);
        Rejection reason=null;
        for(int n=1;n<=2;n++){
            if(!current.getAsBoolean())return new Attempt(null,CoverScene.Status.CANCELLED,null,n-1);
            // No rejected model text is replayed. Only the finite rejection code/explanation is used.
            boolean noRules=reason==Rejection.RULE_REFERENCE||reason==Rejection.RULE_ACTION;
            String request=reason==null?prompt:prompt+" La propuesta anterior fue rechazada por "+reason.name()
                    +": "+reason.explanation+" Elige una propuesta nueva válida."+ (noRules?" No propongas reglas en esta segunda propuesta.":" Puedes omitir reglas.");
            String constrained=noRules?grammar.replace(" rule? rule? rule?",""):grammar;
            CoverScene.ModelOutput output=resident.apply(request,constrained);
            if(!current.getAsBoolean())return new Attempt(null,CoverScene.Status.CANCELLED,null,n);
            if(output==null)return new Attempt(null,CoverScene.Status.NO_RESPONSE,null,n);
            if(output.status!=CoverScene.Status.READY)return new Attempt(null,output.status,null,n);
            Validation validation=validate(output.textForValidation(),wanted,noRules);
            if(!current.getAsBoolean())return new Attempt(null,CoverScene.Status.CANCELLED,null,n);
            if(validation.spec!=null)return new Attempt(validation.spec,CoverScene.Status.READY,null,n);
            reason=validation.failure;
        }
        return new Attempt(null,CoverScene.Status.INVALID_SCENE,reason,2);
    }
    public static ObjectLab.Spec propose(String input,BooleanSupplier current,Function<String,String> resident){
        return proposeDiagnostic(input,current,(prompt,grammar)->CoverScene.ModelOutput.text(resident.apply(prompt))).spec;
    }
    private static Validation validate(String raw,Map<ObjectLab.Shape,Integer> wanted,boolean noRules){
        if(raw==null||raw.length()>ObjectLab.MAX_SPEC_CHARS)return reject(Rejection.FORMAT);
        String[] lines=raw.trim().split("\\r?\\n",-1);
        if(lines.length<2||lines.length>1+ObjectLab.MAX_OBJECTS+3||!lines[0].equals("LAB1"))return reject(Rejection.FORMAT);
        StringBuilder initial=new StringBuilder("LAB1");
        Map<ObjectLab.Shape,Integer> actual=new EnumMap<>(ObjectLab.Shape.class);
        Set<String> ids=new HashSet<>();List<String[]> rules=new ArrayList<>();
        for(int i=1;i<lines.length;i++){
            String[] f=lines[i].split(" ",-1);
            if(f[0].equals("ON")){
                if(rules.size()>=3||f.length!=7||!f[1].equals("TAP")||!f[3].equals("MOVE"))return reject(Rejection.RULE_ACTION);
                rules.add(f);continue;
            }
            if(!rules.isEmpty()||f.length!=10||!f[0].equals("O")||!f[3].equals("-"))return reject(Rejection.FORMAT);
            if(!f[1].matches("[A-Z][A-Z0-9_]{0,15}")||!ids.add(f[1]))return reject(Rejection.ID);
            ObjectLab.Shape shape;ObjectLab.Color color;
            try{shape=ObjectLab.Shape.valueOf(f[2]);color=ObjectLab.Color.valueOf(f[4]);}
            catch(IllegalArgumentException ex){return reject(Rejection.FORMAT);}
            if(shape==ObjectLab.Shape.PATH)return reject(Rejection.COUNT);
            if(f[9].equals("OFF"))return reject(Rejection.HIDDEN);
            if(!f[9].equals("ON"))return reject(Rejection.FORMAT);
            try{
                if(!f[5].matches("[0-9]{1,4}")||!f[6].matches("[0-9]{1,4}")||!f[7].matches("-?[0-9]{1,4}")||!f[8].matches("[0-9]{1,4}"))
                    return reject(Rejection.FORMAT);
                new ObjectLab.Node(f[1],shape,null,color,Integer.parseInt(f[5]),Integer.parseInt(f[6]),Integer.parseInt(f[7]),Integer.parseInt(f[8]),true);
            }catch(RuntimeException invalid){return reject(Rejection.BOUNDS);}
            actual.put(shape,actual.getOrDefault(shape,0)+1);initial.append('\n').append(lines[i]);
        }
        if(!wanted.equals(actual))return reject(Rejection.COUNT);
        ObjectLab.Spec objects=ObjectLab.Spec.parse(initial.toString(),Collections.emptyList());
        if(objects==null)return reject(Rejection.BOUNDS);
        List<ObjectLab.Node> nodes=objects.nodes();
        for(int i=0;i<nodes.size();i++)for(int j=0;j<i;j++){
            ObjectLab.Node node=nodes.get(i),previous=nodes.get(j);
            double min=(node.shape==ObjectLab.Shape.CIRCLE?node.scale:node.scale*Math.sqrt(2))
                    +(previous.shape==ObjectLab.Shape.CIRCLE?previous.scale:previous.scale*Math.sqrt(2))+10;
            if(Math.hypot(previous.x-node.x,previous.y-node.y)<min)return reject(Rejection.OVERLAP);
        }
        for(String[] f:rules)if(!ids.contains(f[2])||!ids.contains(f[4]))return reject(Rejection.RULE_REFERENCE);
        if(noRules&&!rules.isEmpty())return reject(Rejection.RULE_ACTION);
        ObjectLab.Spec spec=ObjectLab.Spec.parse(raw,Collections.emptyList());
        if(spec==null)return reject(Rejection.RULE_ACTION);
        for(String[] fields:rules){
            ObjectLab.Node target=null;for(ObjectLab.Node node:nodes)if(node.id.equals(fields[2]))target=node;
            if(target==null)return reject(Rejection.RULE_REFERENCE);
            ObjectLab.Engine checked=new ObjectLab.Engine(spec,()->true);
            ObjectLab.Receipt receipt=checked.touch(0,ObjectLab.Gesture.TAP,target.x,target.y,target.x,target.y);
            checked.close();if(receipt.outcome!=ObjectLab.Outcome.APPLIED||!target.id.equals(receipt.target))return reject(Rejection.RULE_ACTION);
        }
        return new Validation(spec,null);
    }
    /** User explicitly selected one authorized vector drawing; this placement is native, not model-generated. */
    public static ObjectLab.Spec importedDrawing(ObjectLab.Asset asset){
        if(asset==null)return null;
        try{return new ObjectLab.Spec(Collections.singletonList(new ObjectLab.Node("DIBUJO",ObjectLab.Shape.PATH,
                asset.id,ObjectLab.Color.WHITE,500,500,0,240,true)),Collections.singletonList(asset),Collections.emptyList());}
        catch(IllegalArgumentException invalid){return null;}
    }
    private ObjectLabModel(){}
}
