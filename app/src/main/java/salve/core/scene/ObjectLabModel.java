package salve.core.scene;

import java.text.Normalizer;
import java.util.ArrayList;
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
        String text=normalize(input.trim());String[] parts=text.substring(text.indexOf(':')+1).trim().split(",",-1);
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
    public static final class Attempt {
        public final ObjectLab.Spec spec;public final CoverScene.Status status;
        private Attempt(ObjectLab.Spec spec,CoverScene.Status status){this.spec=spec;this.status=status;}
        public static Attempt failure(CoverScene.Status status){return new Attempt(null,status);}
        public String message(){
            if(status==CoverScene.Status.INVALID_SCENE)return "El modelo respondió, pero las figuras, posiciones o reglas no pasaron la validación.";
            if(status==CoverScene.Status.BAD_REQUEST)return "Escribe: Laboratorio de objetos: 1 círculo, 1 rectángulo, 1 triángulo.";
            return CoverScene.Attempt.failure(status).message();
        }
    }
    /** Grammar specifies only requested shape kinds/counts and valid field syntax; model chooses IDs and geometry. */
    public static String grammar(Map<ObjectLab.Shape,Integer> wanted){
        if(wanted==null)return "";
        StringBuilder b=new StringBuilder("root ::= \"LAB1\"");
        for(Map.Entry<ObjectLab.Shape,Integer> entry:wanted.entrySet())for(int i=0;i<entry.getValue();i++)
            b.append(" \"\\nO \" id \" ").append(entry.getKey()).append(" - \" color \" \" num \" \" num \" \" signed \" \" num \" ON\"");
        b.append(" rule? rule? rule? \"\\n\"?\n");
        b.append("rule ::= \"\\nON TAP \" id \" MOVE \" id \" \" num \" \" num\n");
        b.append("color ::= \"BLUE\" | \"WHITE\" | \"GREEN\" | \"RED\" | \"YELLOW\" | \"GRAY\"\n");
        b.append("num ::= [0-9] [0-9]? [0-9]? [0-9]?\n").append("signed ::= \"-\"? num\n");
        b.append("id ::= [A-Z]");for(int i=1;i<16;i++)b.append(" [A-Z0-9_]?");return b.append('\n').toString();
    }
    public static Attempt proposeDiagnostic(String input,BooleanSupplier current,java.util.function.BiFunction<String,String,CoverScene.ModelOutput> resident){
        Map<ObjectLab.Shape,Integer> wanted=request(input);
        if(wanted==null)return Attempt.failure(CoverScene.Status.BAD_REQUEST);
        if(!current.getAsBoolean())return Attempt.failure(CoverScene.Status.CANCELLED);
        StringBuilder count=new StringBuilder();for(Map.Entry<ObjectLab.Shape,Integer> x:wanted.entrySet())count.append(x.getKey()).append('=').append(x.getValue()).append(' ');
        String prompt="Crea una escena geométrica pública temporal con exactamente estas figuras: "+count+
            ". Devuelve únicamente LAB1 en la primera línea, seguido de una línea por figura: O ID TIPO - COLOR X Y ROT SCALE ON. " +
            "IDs únicos A-Z, números y guión bajo, hasta 16 caracteres; TIPO CIRCLE, RECT o TRIANGLE; COLOR BLUE, WHITE, GREEN, RED, YELLOW o GRAY. " +
            "X/Y enteros 0..1000, ROT -180..180, SCALE 10..250. Coloca todas las figuras visibles, separadas dentro del lienzo. " +
            "Puedes añadir hasta 3 líneas ON TAP ID MOVE ID X Y con movimientos válidos sin recursión. Ejemplo de una línea: O BOLA CIRCLE - BLUE 250 250 0 70 ON. " +
            "No agregues explicación, código, rutas, dibujos externos ni otros objetos.";
        CoverScene.ModelOutput output=resident.apply(prompt,grammar(wanted));
        if(!current.getAsBoolean())return Attempt.failure(CoverScene.Status.CANCELLED);
        if(output==null)return Attempt.failure(CoverScene.Status.NO_RESPONSE);
        if(output.status!=CoverScene.Status.READY)return Attempt.failure(output.status);
        ObjectLab.Spec spec=validate(output.textForValidation(),wanted);
        if(!current.getAsBoolean())return Attempt.failure(CoverScene.Status.CANCELLED);
        return spec==null?Attempt.failure(CoverScene.Status.INVALID_SCENE):new Attempt(spec,CoverScene.Status.READY);
    }
    public static ObjectLab.Spec propose(String input,BooleanSupplier current,Function<String,String> resident){
        return proposeDiagnostic(input,current,(prompt,grammar)->CoverScene.ModelOutput.text(resident.apply(prompt))).spec;
    }
    private static ObjectLab.Spec validate(String raw,Map<ObjectLab.Shape,Integer> wanted){
        ObjectLab.Spec spec=ObjectLab.Spec.parse(raw,Collections.emptyList());if(spec==null)return null;
        Map<ObjectLab.Shape,Integer> actual=new EnumMap<>(ObjectLab.Shape.class);
        // Reject hidden/mismatched shapes, overlaps and malformed event contracts.
        for(ObjectLab.Node node:spec.nodes()){
            if(!node.visible)return null;
            actual.put(node.shape,actual.getOrDefault(node.shape,0)+1);
            // Conservatively require a gap between enclosing radii for initial shapes.
            for(ObjectLab.Node previous:spec.nodes()){
                if(previous.id.equals(node.id))continue;
                double min=(node.shape==ObjectLab.Shape.CIRCLE?node.scale:node.scale*Math.sqrt(2))
                        +(previous.shape==ObjectLab.Shape.CIRCLE?previous.scale:previous.scale*Math.sqrt(2))+10;
                if(Math.hypot(previous.x-node.x,previous.y-node.y)<min)return null;
            }
        }
        if(!wanted.equals(actual))return null;
        // Model rules are limited to one bounded move per target. Validate each
        // independently against its actual initial target; don't execute any on the user's lab.
        int rules=0;
        for(String line:spec.encode().split("\\n")){
            if(!line.startsWith("ON "))continue;
            String[] fields=line.split(" ");
            if(++rules>3||fields.length!=7||!fields[1].equals("TAP")||!fields[3].equals("MOVE"))return null;
            ObjectLab.Node target=null;for(ObjectLab.Node n:spec.nodes())if(n.id.equals(fields[2]))target=n;
            if(target==null)return null;
            ObjectLab.Engine checked=new ObjectLab.Engine(spec,()->true);
            ObjectLab.Receipt receipt=checked.touch(0,ObjectLab.Gesture.TAP,target.x,target.y,target.x,target.y);
            checked.close();if(receipt.outcome!=ObjectLab.Outcome.APPLIED||!target.id.equals(receipt.target))return null;
        }
        return spec;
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
