package salve.core.scene;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A single natural-language turn in the currently visible laboratory; no arbitrary user text reaches the model. */
public final class ObjectLabActionModel {
    public enum Direction { ANY, LEFT, RIGHT, UP, DOWN }
    public enum Sense { GROW, SHRINK }
    public enum Admission { READY, BAD_REQUEST, AMBIGUOUS, NOT_FOUND, NO_ROOM, CLOSED }
    private static final Pattern VERB=Pattern.compile("^(mueve(?:lo|la|s)?|mover(?:lo|la)?|muevas|desplaza(?:lo|la|r|s)?|desplaces|traslada(?:lo|la|r|s)?|traslades|gira(?:lo|la|r|s)?|girarlo|girarla|gires|rota(?:lo|la|r|s)?|rotes|agranda(?:lo|la|r|s)?|agrandes|aumenta(?:lo|la|r|s)?|aumentes|amplia(?:lo|la|r|s)?|amplies|reduce(?:lo|la|s)?|reducir|reduzcas|encoge(?:lo|la|s)?|encoger|encojas|haz(?:lo|la)? mas grande|haz(?:lo|la)? mas pequeno)(?:\\s+|$)");
    private static final Pattern ANGLE=Pattern.compile("(?:^|\\s)(-?[0-9]{1,3})\\s*(?:grados|°)$");
    private static final Pattern DIRECTION=Pattern.compile("(?:^|\\s)(?:(?:a|hacia)\\s+(?:la\\s+)?)?(izquierda|derecha|arriba|abajo)$");
    private static String normalize(String s){
        String n=Normalizer.normalize(s.trim(),Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        n=n.replaceFirst("^[¡¿]+","").replaceFirst("^(?:oye\\s+)?salve[,:]?\\s+","").replaceFirst("^por favor[,:]?\\s+","")
                .replaceFirst("^(?:puedes|podrias|quiero que|intenta|me ayudas a)\\s+","");
        return n.replaceFirst("[.!?…]+$","").replaceFirst("(?:,?\\s+)por favor$","").replaceFirst("[.!?…]+$","").trim();
    }
    public static boolean requested(String input){
        return input!=null&&VERB.matcher(normalize(input)).find();
    }
    private static final class Intent {
        final ObjectLab.Op op;final ObjectLab.Shape shape;final String id;
        final Direction direction;final Sense sense;final Integer degrees;
        Intent(ObjectLab.Op op,ObjectLab.Shape shape,String id,Direction direction,Sense sense,Integer degrees){
            this.op=op;this.shape=shape;this.id=id;this.direction=direction;this.sense=sense;this.degrees=degrees;
        }
    }
    private static Direction direction(String word){
        switch(word){case "izquierda":return Direction.LEFT;case "derecha":return Direction.RIGHT;
            case "arriba":return Direction.UP;default:return Direction.DOWN;}
    }
    private static Intent parse(String input){
        if(input==null||input.length()>160)return null;
        String text=normalize(input);Matcher verb=VERB.matcher(text);if(!verb.find())return null;
        String word=verb.group(1),rest=text.substring(verb.end()).trim();
        ObjectLab.Op op;Sense sense=null;
        if(word.startsWith("muev")||word.startsWith("mover")||word.startsWith("desplaz")||word.equals("desplaces")||word.startsWith("traslad"))op=ObjectLab.Op.MOVE;
        else if(word.startsWith("gir")||word.startsWith("rot"))op=ObjectLab.Op.ROTATE;
        else {op=ObjectLab.Op.SCALE;sense=word.startsWith("reduc")||word.equals("reduzcas")||word.startsWith("encog")||word.equals("encojas")||word.endsWith("pequeno")?Sense.SHRINK:Sense.GROW;}
        Integer degrees=null;Direction direction=Direction.ANY;
        // Handle either common order: "45 grados a la derecha" or "a la derecha 45 grados".
        for(int pass=0;pass<2;pass++){
            if(degrees==null&&op==ObjectLab.Op.ROTATE){
                Matcher a=ANGLE.matcher(rest);
                if(a.find()){degrees=Integer.parseInt(a.group(1));rest=rest.substring(0,a.start()).trim();}
            }
            if(direction==Direction.ANY&&op!=ObjectLab.Op.SCALE){
                Matcher d=DIRECTION.matcher(rest);
                if(d.find()){direction=direction(d.group(1));rest=rest.substring(0,d.start()).trim();}
            }
        }
        if(op==ObjectLab.Op.ROTATE&&(direction==Direction.UP||direction==Direction.DOWN
                ||degrees!=null&&(degrees==0||Math.abs(degrees)>180||degrees<0&&direction!=Direction.ANY)))return null;
        rest=rest.replaceFirst("^(?:el|la|un|una)\\s+","").trim();
        ObjectLab.Shape shape=null;String id=null;
        if(rest.isEmpty()||rest.equals("lo")||rest.equals("eso")||rest.equals("figura")||rest.equals("esa figura")||rest.equals("esta figura")){}
        else if(rest.equals("circulo")||rest.equals("bola"))shape=ObjectLab.Shape.CIRCLE;
        else if(rest.equals("rectangulo")||rest.equals("cuadrado")||rest.equals("caja"))shape=ObjectLab.Shape.RECT;
        else if(rest.equals("triangulo"))shape=ObjectLab.Shape.TRIANGLE;
        else if(rest.equals("dibujo")||rest.equals("trazos"))shape=ObjectLab.Shape.PATH;
        else{
            rest=rest.replaceFirst("^objeto\\s+","").replaceFirst("^identificador\\s+","");
            if(!rest.matches("[a-z][a-z0-9_]{0,15}"))return null;
            id=rest.toUpperCase(Locale.ROOT);
        }
        return new Intent(op,shape,id,direction,sense,degrees);
    }
    public static final class Preparation {
        public final Admission status;public final Prepared prepared;
        private Preparation(Admission status,Prepared prepared){this.status=status;this.prepared=prepared;}
        public String message(){
            switch(status){
                case AMBIGUOUS:return "Hay más de una figura posible. Toca la que quieres mover o nombra su identificador.";
                case NOT_FOUND:return "No encuentro esa figura visible en este laboratorio.";
                case NO_ROOM:return "No hay un movimiento seguro disponible en esa dirección o tamaño. Mueve la figura hacia el centro.";
                case CLOSED:return "El laboratorio ya no está disponible.";
                case BAD_REQUEST:return "Pídeme un movimiento sencillo: «gira», «mueve el círculo a la derecha», «agranda el dibujo» o «reduce el triángulo».";
                default:return "";
            }
        }
    }
    public static final class Prepared {
        public final long revision;public final String targetId;
        private final Intent intent;private final ObjectLab.Node target;private final List<ObjectLab.Node> nodes;
        private final Set<Integer> first,second;
        private Prepared(ObjectLab.Snapshot snapshot,Intent intent,ObjectLab.Node target,Set<Integer> first,Set<Integer> second){
            this.revision=snapshot.revision;this.targetId=target.id;this.intent=intent;this.target=target;
            this.nodes=snapshot.nodes;this.first=Collections.unmodifiableSet(first);this.second=Collections.unmodifiableSet(second);
        }
        public String grammar(){
            StringBuilder b=new StringBuilder("root ::= \"ACT1 ").append(intent.op).append(' ').append(targetId).append(" \" first");
            if(intent.op==ObjectLab.Op.MOVE)b.append(" \" \" second");
            b.append(" \"\\n\"?\n");choices(b,"first",first);
            if(intent.op==ObjectLab.Op.MOVE)choices(b,"second",second);return b.toString();
        }
        private void choices(StringBuilder b,String name,Set<Integer> values){
            b.append(name).append(" ::= ");boolean start=true;
            for(int value:values){if(!start)b.append(" | ");start=false;b.append('"').append(value).append('"');}
            b.append('\n');
        }
        private String prompt(){
            StringBuilder state=new StringBuilder();
            for(ObjectLab.Node node:nodes){
                if(!node.visible)continue;
                // Never include a path, asset identifier, actual drawing strokes or personal text.
                state.append(node.id).append(' ').append(node.shape).append(" X=").append(node.x).append(" Y=").append(node.y)
                    .append(" ROT=").append(node.rotation).append(" SCALE=").append(node.scale).append("; ");
            }
            return "Ejercicio temporal en el laboratorio de objetos. Estado geométrico vigente: "+state+
                " El usuario te pide "+intent.op+" para el identificador "+targetId+
                (intent.direction==Direction.ANY?"":", dirección "+intent.direction)+
                (intent.sense==null?"":", tamaño "+intent.sense)+
                (intent.degrees==null?"":", giro relativo de "+intent.degrees+" grados")+
                ". Elige un valor permitido que cambie el objeto según ese encargo. Devuelve únicamente ACT1 "+intent.op+
                " "+targetId+(intent.op==ObjectLab.Op.MOVE?" X Y":" VALOR")+
                ". No expliques, no propongas herramientas ni acciones externas, y no cambies otros objetos.";
        }
        private ObjectLab.Action validate(String raw){
            if(raw==null||raw.length()>180||!raw.trim().startsWith("ACT1 "))return null;
            ObjectLab.Action a=ObjectLab.parseAction(raw.trim().substring(5));
            if(a==null||a.op!=intent.op||!targetId.equals(a.id)||!first.contains(a.a))return null;
            if(a.op==ObjectLab.Op.MOVE&&(!second.contains(a.b)||a.a==target.x&&a.b==target.y))return null;
            return a;
        }
    }
    public static Preparation prepare(String text,ObjectLab.Snapshot state,String lastTouched){
        Intent intent=parse(text);return intent==null?new Preparation(Admission.BAD_REQUEST,null):prepare(intent,state,lastTouched,null);
    }
    /** Replan the same exact target after a stale receipt; never select a newly touched different object. */
    public static Preparation reprepare(Prepared prior,ObjectLab.Snapshot state){
        return prior==null?new Preparation(Admission.BAD_REQUEST,null):prepare(prior.intent,state,null,prior.targetId);
    }
    private static Preparation prepare(Intent intent,ObjectLab.Snapshot state,String lastTouched,String lockedTarget){
        if(state==null)return new Preparation(Admission.CLOSED,null);
        List<ObjectLab.Node> candidates=new ArrayList<>();String exact=lockedTarget==null?intent.id:lockedTarget;
        for(ObjectLab.Node node:state.nodes)if(node.visible&&(exact!=null?exact.equals(node.id):intent.shape==null||intent.shape==node.shape))candidates.add(node);
        if(candidates.isEmpty())return new Preparation(Admission.NOT_FOUND,null);
        ObjectLab.Node chosen=null;
        if(candidates.size()==1)chosen=candidates.get(0);
        else if(lastTouched!=null)for(ObjectLab.Node n:candidates)if(n.id.equals(lastTouched)){chosen=n;break;}
        if(chosen==null)return new Preparation(Admission.AMBIGUOUS,null);
        Set<Integer> first=new LinkedHashSet<>(),second=new LinkedHashSet<>();
        if(intent.op==ObjectLab.Op.MOVE){
            int margin=(int)Math.ceil(chosen.scale*(chosen.shape==ObjectLab.Shape.CIRCLE?1:Math.sqrt(2)));
            for(int n=((margin+9)/10)*10;n<=ObjectLab.WORLD-margin;n+=10){
                if(intent.direction==Direction.ANY||intent.direction==Direction.LEFT&&n<chosen.x||intent.direction==Direction.RIGHT&&n>chosen.x)first.add(n);
                if(intent.direction==Direction.ANY||intent.direction==Direction.UP&&n<chosen.y||intent.direction==Direction.DOWN&&n>chosen.y)second.add(n);
            }
            if(intent.direction==Direction.LEFT||intent.direction==Direction.RIGHT)second.add(chosen.y);
            if(intent.direction==Direction.UP||intent.direction==Direction.DOWN)first.add(chosen.x);
        }else if(intent.op==ObjectLab.Op.ROTATE){
            if(intent.degrees!=null){
                int delta=intent.direction==Direction.LEFT?-intent.degrees:intent.degrees;
                first.add(normalizeDegrees(chosen.rotation+delta));
            }else{
                for(int delta=15;delta<=180;delta+=15){
                    if(intent.direction!=Direction.LEFT)first.add(normalizeDegrees(chosen.rotation+delta));
                    if(intent.direction!=Direction.RIGHT)first.add(normalizeDegrees(chosen.rotation-delta));
                }
            }
            first.remove(chosen.rotation);
        }else{
            int available=Math.min(Math.min(chosen.x,ObjectLab.WORLD-chosen.x),Math.min(chosen.y,ObjectLab.WORLD-chosen.y));
            int maximum=Math.min(250,(int)Math.floor(available/(chosen.shape==ObjectLab.Shape.CIRCLE?1:Math.sqrt(2))));
            for(int n=10;n<=250;n+=10){
                if(intent.sense==Sense.GROW&&n>chosen.scale&&n<=maximum||intent.sense==Sense.SHRINK&&n<chosen.scale)first.add(n);
            }
        }
        if(first.isEmpty()||intent.op==ObjectLab.Op.MOVE&&second.isEmpty())return new Preparation(Admission.NO_ROOM,null);
        Prepared prepared=new Prepared(state,intent,chosen,first,second);
        return prepared.grammar().length()>4096?new Preparation(Admission.NO_ROOM,null):new Preparation(Admission.READY,prepared);
    }
    private static int normalizeDegrees(int angle){while(angle>180)angle-=360;while(angle<-180)angle+=360;return angle;}
    public static final class Proposal {
        public final CoverScene.Status status;public final ObjectLab.Action action;
        private Proposal(CoverScene.Status status,ObjectLab.Action action){this.status=status;this.action=action;}
        public static Proposal failure(CoverScene.Status status){return new Proposal(status,null);}
        public String message(){
            return status==CoverScene.Status.INVALID_SCENE?"Salve propuso un movimiento fuera del encargo; no se aplicó."
                    :CoverScene.Attempt.failure(status).message();
        }
    }
    public static Proposal propose(Prepared prepared,BooleanSupplier current,BiFunction<String,String,CoverScene.ModelOutput> resident){
        if(prepared==null)return Proposal.failure(CoverScene.Status.BAD_REQUEST);
        if(!current.getAsBoolean())return Proposal.failure(CoverScene.Status.CANCELLED);
        CoverScene.ModelOutput output=resident.apply(prepared.prompt(),prepared.grammar());
        if(!current.getAsBoolean())return Proposal.failure(CoverScene.Status.CANCELLED);
        if(output==null)return Proposal.failure(CoverScene.Status.NO_RESPONSE);
        if(output.status!=CoverScene.Status.READY)return Proposal.failure(output.status);
        ObjectLab.Action action=prepared.validate(output.textForValidation());
        if(!current.getAsBoolean())return Proposal.failure(CoverScene.Status.CANCELLED);
        return action==null?Proposal.failure(CoverScene.Status.INVALID_SCENE):new Proposal(CoverScene.Status.READY,action);
    }
    private ObjectLabActionModel(){}
}
