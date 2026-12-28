package salve.core.scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** General 2D object laboratory. Pure deterministic geometry/state; no UI, storage, network or executable code. */
public final class ObjectLab {
    public static final int WORLD=1000, MAX_OBJECTS=12, MAX_ASSETS=4, MAX_STROKES=32, MAX_POINTS=256,
            MAX_ACTIONS=16, MAX_RULES=8, MAX_EVENTS=32, MAX_IDS=48, MAX_SPEC_CHARS=4096;
    private static final Pattern ID=Pattern.compile("[A-Z][A-Z0-9_]{0,15}");
    public enum Shape { CIRCLE, RECT, TRIANGLE, PATH }
    public enum Color { BLUE, WHITE, GREEN, RED, YELLOW, GRAY }
    public enum Op { CREATE, MOVE, ROTATE, SCALE, SHOW, HIDE, REMOVE }
    public enum Gesture { TAP, DRAG }
    public enum Origin { USER_GESTURE, USER_COMMAND, MODEL_COMMAND, RULE }
    public enum Outcome { APPLIED, INVALID, STALE, DENIED, MISS, CLOSED }
    public enum AssetSource { USER_DRAWING, MODEL_DRAWING }
    private static boolean id(String s){return s!=null&&ID.matcher(s).matches();}
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Invalid bounded scene");}
    /** Authorized detached vector geometry in local [-1,1] coordinates. No file names or titles. */
    public static final class Asset {
        public final String id;public final AssetSource source;
        private final List<double[]> paths;
        private Asset(String id,AssetSource source,List<double[]> paths){this.id=id;this.source=source;this.paths=paths;}
        public List<double[]> paths(){
            List<double[]> copy=new ArrayList<>();for(double[] p:paths)copy.add(p.clone());
            return Collections.unmodifiableList(copy);
        }
        /** Caller must supply the already-authorized drawing from an explicit selection. Never looks it up. */
        public static Asset importDrawing(String id,AssetSource source,List<float[]> strokes,float width,float height,
                                          BooleanSupplier authorized){
            if(authorized==null||!authorized.getAsBoolean())return null;
            if(!ObjectLab.id(id)||source==null||strokes==null||strokes.isEmpty()||strokes.size()>MAX_STROKES
                    ||!Float.isFinite(width)||!Float.isFinite(height)||width<=0||height<=0)return null;
            List<double[]> paths=new ArrayList<>();int points=0;double divisor=Math.max(width,height)/2.0;
            for(float[] p:strokes){
                if(p==null||p.length<4||p.length%2!=0||p.length/2>MAX_POINTS-points)return null;
                points+=p.length/2;double[] q=new double[p.length];
                for(int i=0;i<p.length;i+=2){
                    float x=p[i],y=p[i+1];
                    if(!Float.isFinite(x)||!Float.isFinite(y)||x<0||x>width||y<0||y>height)return null;
                    q[i]=(x-width/2.0)/divisor;q[i+1]=(y-height/2.0)/divisor;
                }
                paths.add(q);
            }
            return authorized.getAsBoolean()?new Asset(id,source,Collections.unmodifiableList(paths)):null;
        }
    }
    public static final class Node {
        public final String id,assetId;
        public final Shape shape;public final Color color;
        public final int x,y,rotation,scale;
        public final boolean visible;
        public Node(String id,Shape shape,String assetId,Color color,int x,int y,int rotation,int scale,boolean visible){
            require(ObjectLab.id(id)&&shape!=null&&color!=null&&((shape==Shape.PATH&&ObjectLab.id(assetId))||(shape!=Shape.PATH&&assetId==null)));
            require(x>=0&&x<=WORLD&&y>=0&&y<=WORLD&&rotation>=-180&&rotation<=180&&scale>=10&&scale<=250);
            this.id=id;this.shape=shape;this.assetId=assetId;this.color=color;this.x=x;this.y=y;this.rotation=rotation;this.scale=scale;this.visible=visible;
        }
        private Node with(int x,int y,int rotation,int scale,boolean visible){return new Node(id,shape,assetId,color,x,y,rotation,scale,visible);}
        public String describe(){return id+" "+shape+" "+(assetId==null?"-":assetId)+" "+color+" "+x+" "+y+" "+rotation+" "+scale+" "+(visible?"ON":"OFF");}
    }
    public static final class Action {
        public final Op op;public final String id;public final int a,b;public final Node node;
        private Action(Op op,String id,int a,int b,Node node){require(op!=null&&ObjectLab.id(id));this.op=op;this.id=id;this.a=a;this.b=b;this.node=node;}
        public static Action create(Node node){require(node!=null);return new Action(Op.CREATE,node.id,0,0,node);}
        public static Action move(String id,int x,int y){return new Action(Op.MOVE,id,x,y,null);}
        public static Action rotate(String id,int degrees){return new Action(Op.ROTATE,id,degrees,0,null);}
        public static Action scale(String id,int amount){return new Action(Op.SCALE,id,amount,0,null);}
        public static Action simple(Op op,String id){require(op==Op.SHOW||op==Op.HIDE||op==Op.REMOVE);return new Action(op,id,0,0,null);}
    }
    public static final class Rule {
        public final Gesture gesture;public final String target;public final List<Action> actions;
        public Rule(Gesture gesture,String target,List<Action> actions){
            require(gesture!=null&&id(target)&&actions!=null&&actions.size()==1);
            this.gesture=gesture;this.target=target;this.actions=Collections.unmodifiableList(new ArrayList<>(actions));
        }
    }
    public static final class Spec {
        private final Map<String,Asset> assets;
        private final Map<String,Node> initial;
        private final List<Rule> rules;
        public Spec(List<Node> nodes,List<Asset> assets,List<Rule> rules){
            require(nodes!=null&&!nodes.isEmpty()&&nodes.size()<=MAX_OBJECTS&&assets!=null&&assets.size()<=MAX_ASSETS&&rules!=null&&rules.size()<=MAX_RULES);
            Map<String,Asset> mapped=new LinkedHashMap<>();
            for(Asset a:assets)require(a!=null&&mapped.put(a.id,a)==null);
            Map<String,Node> placed=new LinkedHashMap<>();
            for(Node node:nodes){require(node!=null&&fits(node,mapped)&&placed.put(node.id,node)==null);}
            int ruleActions=0;
            for(Rule rule:rules){
                require(rule!=null&&placed.containsKey(rule.target));
                ruleActions+=rule.actions.size();require(ruleActions<=MAX_ACTIONS);
                for(Action action:rule.actions)require(action!=null);
            }
            this.assets=Collections.unmodifiableMap(mapped);this.initial=Collections.unmodifiableMap(placed);this.rules=Collections.unmodifiableList(new ArrayList<>(rules));
        }
        public List<Node> nodes(){return Collections.unmodifiableList(new ArrayList<>(initial.values()));}
        public List<Asset> assets(){return Collections.unmodifiableList(new ArrayList<>(assets.values()));}
        /** Strict bounded transport: no user text, code or paths. Assets are a separate authorized input. */
        public static Spec parse(String raw,List<Asset> assets){
            if(raw==null||raw.length()>MAX_SPEC_CHARS||assets==null)return null;
            try{
                String[] lines=raw.trim().split("\\r?\\n",-1);
                require(lines.length>=2&&lines.length<=1+MAX_OBJECTS+MAX_RULES&&lines[0].equals("LAB1"));
                List<Node> nodes=new ArrayList<>();List<Rule> rules=new ArrayList<>();
                for(int i=1;i<lines.length;i++){
                    String[] fields=lines[i].split(" ",-1);
                    if(fields[0].equals("O"))nodes.add(parseNode(fields,1));
                    else if(fields[0].equals("ON")){
                        require(fields.length>=5);Gesture gesture=Gesture.valueOf(fields[1]);String target=fields[2];
                        String[] actionFields=java.util.Arrays.copyOfRange(fields,3,fields.length);
                        rules.add(new Rule(gesture,target,Collections.singletonList(parseAction(actionFields))));
                    }else require(false);
                }
                return new Spec(nodes,assets,rules);
            }catch(RuntimeException invalid){return null;}
        }
        public String encode(){
            StringBuilder b=new StringBuilder("LAB1");for(Node n:initial.values())b.append("\nO ").append(n.describe());
            for(Rule rule:rules)for(Action action:rule.actions)b.append("\nON ").append(rule.gesture).append(' ').append(rule.target).append(' ').append(encodeAction(action));
            return b.toString();
        }
    }
    private static int integer(String value){require(value.matches("-?[0-9]{1,4}"));return Integer.parseInt(value);}
    private static Node parseNode(String[] f,int at){
        require(f.length==at+9);require(f[at+8].equals("ON")||f[at+8].equals("OFF"));
        return new Node(f[at],Shape.valueOf(f[at+1]),f[at+2].equals("-")?null:f[at+2],Color.valueOf(f[at+3]),
                integer(f[at+4]),integer(f[at+5]),integer(f[at+6]),integer(f[at+7]),f[at+8].equals("ON"));
    }
    public static Action parseAction(String line){
        if(line==null||line.length()>180)return null;
        try{return parseAction(line.split(" ",-1));}catch(RuntimeException invalid){return null;}
    }
    private static Action parseAction(String[] f){
        require(f.length>=2);Op op=Op.valueOf(f[0]);String id=f[1];
        switch(op){
            case CREATE:return Action.create(parseNode(f,1));
            case MOVE:require(f.length==4);return Action.move(id,integer(f[2]),integer(f[3]));
            case ROTATE:require(f.length==3);return Action.rotate(id,integer(f[2]));
            case SCALE:require(f.length==3);return Action.scale(id,integer(f[2]));
            default:require(f.length==2);return Action.simple(op,id);
        }
    }
    private static String encodeAction(Action a){
        switch(a.op){
            case CREATE:return a.op+" "+a.node.describe();
            case MOVE:return a.op+" "+a.id+" "+a.a+" "+a.b;
            case ROTATE:case SCALE:return a.op+" "+a.id+" "+a.a;
            default:return a.op+" "+a.id;
        }
    }
    private static List<double[]> paths(Node n,Map<String,Asset> assets){
        if(n.shape==Shape.PATH){Asset a=assets.get(n.assetId);return a==null?null:a.paths;}
        if(n.shape==Shape.RECT)return Collections.singletonList(new double[]{-1,-1,1,-1,1,1,-1,1,-1,-1});
        if(n.shape==Shape.TRIANGLE)return Collections.singletonList(new double[]{0,-1,1,1,-1,1,0,-1});
        return Collections.emptyList();
    }
    private static boolean fits(Node node,Map<String,Asset> assets){
        if(node.shape==Shape.CIRCLE)return node.x-node.scale>=0&&node.x+node.scale<=WORLD&&node.y-node.scale>=0&&node.y+node.scale<=WORLD;
        List<double[]> paths=paths(node,assets);if(paths==null)return false;
        double angle=Math.toRadians(node.rotation),cos=Math.cos(angle),sin=Math.sin(angle);
        for(double[] p:paths)for(int i=0;i<p.length;i+=2){
            double x=node.x+node.scale*(p[i]*cos-p[i+1]*sin),y=node.y+node.scale*(p[i]*sin+p[i+1]*cos);
            if(x<-.00001||x>WORLD+.00001||y<-.00001||y>WORLD+.00001)return false;
        }
        return true;
    }
    private static boolean hit(Node node,Map<String,Asset> assets,int x,int y){
        if(!node.visible)return false;
        double angle=Math.toRadians(-node.rotation),dx=(x-node.x)/(double)node.scale,dy=(y-node.y)/(double)node.scale;
        double xx=dx*Math.cos(angle)-dy*Math.sin(angle),yy=dx*Math.sin(angle)+dy*Math.cos(angle);
        if(node.shape==Shape.CIRCLE)return xx*xx+yy*yy<=1;
        if(node.shape==Shape.RECT)return Math.abs(xx)<=1&&Math.abs(yy)<=1;
        if(node.shape==Shape.TRIANGLE)return yy>=-1&&yy<=1&&Math.abs(xx)<=(yy+1)/2;
        // A drawn path is only hit along actual strokes, not an imaginary filled bounding box.
        for(double[] p:paths(node,assets))for(int i=2;i<p.length;i+=2){
            double ax=p[i-2],ay=p[i-1],bx=p[i],by=p[i+1],vx=bx-ax,vy=by-ay,d=vx*vx+vy*vy;
            double t=d==0?0:Math.max(0,Math.min(1,((xx-ax)*vx+(yy-ay)*vy)/d));
            double px=xx-ax-t*vx,py=yy-ay-t*vy;
            double tolerance=Math.max(.035,5.0/node.scale);
            if(px*px+py*py<=tolerance*tolerance)return true;
        }
        return false;
    }
    public static final class Snapshot {
        public final long revision;public final List<Node> nodes;
        private Snapshot(long revision,List<Node> nodes){this.revision=revision;this.nodes=nodes;}
    }
    public static final class Effect {
        public final Origin origin;public final Op op;public final String id;
        private Effect(Origin origin,Action action){this.origin=origin;this.op=action.op;this.id=action.id;}
    }
    private static final class TaggedAction {
        final Action action;final Origin origin;
        TaggedAction(Action action,Origin origin){this.action=action;this.origin=origin;}
    }
    public static final class Receipt {
        public final Outcome outcome;public final long revision;public final String target;public final Gesture gesture;
        public final Origin origin;public final List<Effect> effects;
        public final List<Node> before,after;
        private Receipt(Outcome outcome,long revision,String target,Gesture gesture,Origin origin,List<Effect> effects,List<Node> before,List<Node> after){
            this.outcome=outcome;this.revision=revision;this.target=target;this.gesture=gesture;this.origin=origin;
            this.effects=effects;this.before=before;this.after=after;
        }
    }
    public static final class Engine {
        private final Map<String,Asset> assets;
        private Map<String,Node> nodes;
        private java.util.Set<String> usedIds;
        private final List<Rule> rules;
        private final BooleanSupplier authorized;
        private final List<Receipt> history=new ArrayList<>();
        private long revision;private boolean closed;
        public Engine(Spec spec,BooleanSupplier authorized){
            require(spec!=null&&authorized!=null&&authorized.getAsBoolean());
            this.authorized=authorized;assets=new LinkedHashMap<>(spec.assets);nodes=new LinkedHashMap<>(spec.initial);usedIds=new java.util.HashSet<>(nodes.keySet());rules=spec.rules;
        }
        public synchronized long revision(){return revision;}
        /** Capture one immutable revision and its exact object states under the same lock. */
        public synchronized Snapshot state(){
            if(!closed&&!authorized.getAsBoolean())close();return !closed?new Snapshot(revision,immutable(nodes)):null;
        }
        public synchronized List<Node> snapshot(){
            Snapshot state=state();return state==null?Collections.emptyList():state.nodes;
        }
        public synchronized List<Receipt> history(){if(!closed&&!authorized.getAsBoolean())close();return !closed?Collections.unmodifiableList(new ArrayList<>(history)):Collections.emptyList();}
        private static List<Node> immutable(Map<String,Node> nodes){return Collections.unmodifiableList(new ArrayList<>(nodes.values()));}
        private Receipt empty(Outcome outcome,Origin origin){return new Receipt(outcome,revision,null,null,origin,Collections.emptyList(),Collections.emptyList(),Collections.emptyList());}
        private Receipt gate(long expected,Origin origin){
            if(closed)return empty(Outcome.CLOSED,origin);
            if(!authorized.getAsBoolean()){close();return empty(Outcome.DENIED,origin);}
            return expected==revision?null:empty(Outcome.STALE,origin);
        }
        public synchronized Receipt apply(long expected,List<Action> actions){return applyFrom(expected,actions,Origin.USER_COMMAND);}
        /** Live model proposals can request only movement, rotation or scaling in this pilot. */
        public synchronized Receipt applyModel(long expected,List<Action> actions){return applyFrom(expected,actions,Origin.MODEL_COMMAND);}
        private Receipt applyFrom(long expected,List<Action> actions,Origin origin){
            Receipt failure=gate(expected,origin);if(failure!=null)return failure;
            if(actions==null||actions.isEmpty()||actions.size()>MAX_ACTIONS)return empty(Outcome.INVALID,origin);
            List<TaggedAction> tagged=new ArrayList<>();
            for(Action action:actions){
                if(action==null||origin==Origin.MODEL_COMMAND&&action.op!=Op.MOVE&&action.op!=Op.ROTATE&&action.op!=Op.SCALE)
                    return empty(Outcome.INVALID,origin);
                tagged.add(new TaggedAction(action,origin));
            }
            return commit(tagged,null,null,origin);
        }
        public synchronized Receipt touch(long expected,Gesture gesture,int x,int y,int endX,int endY){
            Origin origin=Origin.USER_GESTURE;Receipt failure=gate(expected,origin);if(failure!=null)return failure;
            if(gesture==null||x<0||x>WORLD||y<0||y>WORLD||endX<0||endX>WORLD||endY<0||endY>WORLD)return empty(Outcome.INVALID,origin);
            Node picked=null;for(Node n:nodes.values())if(hit(n,assets,x,y))picked=n;
            if(picked==null)return empty(Outcome.MISS,origin);
            List<TaggedAction> actions=new ArrayList<>();
            if(gesture==Gesture.DRAG)actions.add(new TaggedAction(Action.move(picked.id,picked.x+endX-x,picked.y+endY-y),origin));
            for(Rule rule:rules)if(rule.gesture==gesture&&rule.target.equals(picked.id))for(Action a:rule.actions)actions.add(new TaggedAction(a,Origin.RULE));
            // Event rules are evaluated only for real incoming gestures, never recursively.
            return commit(actions,picked.id,gesture,origin);
        }
        private Receipt commit(List<TaggedAction> actions,String target,Gesture gesture,Origin origin){
            if(actions.size()>MAX_ACTIONS)return empty(Outcome.INVALID,origin);
            Map<String,Node> next=new LinkedHashMap<>(nodes);
            java.util.Set<String> nextIds=new java.util.HashSet<>(usedIds);
            List<Effect> effects=new ArrayList<>();
            try{
                for(TaggedAction tagged:actions){
                    Action a=tagged.action;require(a!=null);
                    effects.add(new Effect(tagged.origin,a));
                    Node n=next.get(a.id);
                    if(a.op==Op.CREATE){require(n==null&&next.size()<MAX_OBJECTS&&nextIds.size()<MAX_IDS&&!nextIds.contains(a.id)&&fits(a.node,assets));next.put(a.id,a.node);nextIds.add(a.id);continue;}
                    require(n!=null);Node update;
                    switch(a.op){
                        case MOVE:update=n.with(a.a,a.b,n.rotation,n.scale,n.visible);break;
                        case ROTATE:update=n.with(n.x,n.y,a.a,n.scale,n.visible);break;
                        case SCALE:update=n.with(n.x,n.y,n.rotation,a.a,n.visible);break;
                        case SHOW:case HIDE:update=n.with(n.x,n.y,n.rotation,n.scale,a.op==Op.SHOW);break;
                        case REMOVE:next.remove(a.id);continue;
                        default:throw new IllegalArgumentException("Invalid action");
                    }
                    require(fits(update,assets));next.put(a.id,update);
                }
            }catch(RuntimeException invalid){return empty(Outcome.INVALID,origin);}
            if(!authorized.getAsBoolean()){close();return empty(Outcome.DENIED,origin);}
            Receipt receipt=new Receipt(Outcome.APPLIED,++revision,target,gesture,origin,Collections.unmodifiableList(effects),immutable(nodes),immutable(next));
            nodes=next;usedIds=nextIds;history.add(receipt);if(history.size()>MAX_EVENTS)history.remove(0);return receipt;
        }
        public synchronized void close(){closed=true;nodes.clear();assets.clear();usedIds.clear();history.clear();}
    }
    private ObjectLab(){}
}
