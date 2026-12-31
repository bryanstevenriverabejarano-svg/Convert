package salve.core.scene;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Experimental typed scene protocol. GEO2 is independent of existing LAB1.
 * Immutable parametric shapes with revisions, bounded model commands and no
 * code evaluation, files, URLs, external effects or rendering side effects. */
public final class ParametricSceneLab implements AutoCloseable {
    static final Pattern ID=Pattern.compile("[A-Z][A-Z0-9_]{0,15}");
    static final Pattern NUM=Pattern.compile("-?(?:0|[1-9][0-9]{0,3})(?:\\.[0-9]{1,3})?");
    public static final int WORLD=1000,MAX_OBJECTS=12;
    public enum Color { RED,BLUE,GREEN,WHITE,YELLOW,GRAY }
    public enum Kind { RECT,ELLIPSE,REGULAR,POLYGON }
    public enum Status { APPLIED,INVALID,STALE,REVOKED }
    public static final class Node {
        public final String id;public final Kind kind;public final Color color;
        public final double x,y,rotation,sx,sy;public final boolean visible;
        final ParametricGeometryLab local;
        Node(String id,Kind kind,Color color,ParametricGeometryLab local,double x,double y,double rotation,double sx,double sy,boolean visible){
            if(!ID.matcher(id).matches()||kind==null||color==null||local==null||x<0||x>WORLD||y<0||y>WORLD||rotation< -180||rotation>180||sx<=0||sy<=0||sx>10||sy>10)throw new IllegalArgumentException("node");
            this.id=id;this.kind=kind;this.color=color;this.local=local;this.x=x;this.y=y;this.rotation=rotation;this.sx=sx;this.sy=sy;this.visible=visible;
            ParametricGeometryLab.Bounds b=shape().bounds();
            if(b.left< -1e-8||b.top< -1e-8||b.right>WORLD+1e-8||b.bottom>WORLD+1e-8)throw new IllegalArgumentException("bounds");
        }
        public ParametricGeometryLab shape(){return local.transform(x,y,rotation,sx,sy);}
        Node transform(double x,double y,double rotation,double sx,double sy,boolean visible){return new Node(id,kind,color,local,x,y,rotation,sx,sy,visible);}
        Node recolor(Color c){return new Node(id,kind,c,local,x,y,rotation,sx,sy,visible);}
    }
    public static final class Receipt {
        public final Status status;public final long revision;
        Receipt(Status status,long revision){this.status=status;this.revision=revision;}
    }
    private final BooleanSupplier session;
    private LinkedHashMap<String,Node> nodes;
    private long revision=0;private boolean closed;
    private ParametricSceneLab(LinkedHashMap<String,Node> nodes,BooleanSupplier session){this.nodes=nodes;this.session=session;}
    private static double number(String s){
        if(!NUM.matcher(s).matches())throw new IllegalArgumentException("number");
        double n=Double.parseDouble(s);if(!Double.isFinite(n))throw new IllegalArgumentException("nonfinite");return n;
    }
    private static int integer(String s){double n=number(s);if(n!=(int)n)throw new IllegalArgumentException("integer");return (int)n;}
    private static boolean visibility(String s){if("ON".equals(s))return true;if("OFF".equals(s))return false;throw new IllegalArgumentException("visibility");}
    private static boolean access(BooleanSupplier s){try{return s!=null&&s.getAsBoolean();}catch(RuntimeException e){return false;}}
    private static Node parseNode(String line){
        String[] f=line.split(" ",-1);if(f.length!=10||!"O".equals(f[0]))throw new IllegalArgumentException("shape fields");
        String id=f[1];Kind kind=Kind.valueOf(f[2]);Color color=Color.valueOf(f[3]);
        double x=number(f[4]),y=number(f[5]),rot=number(f[6]);boolean visible=visibility(f[9]);
        ParametricGeometryLab shape;
        switch(kind){
            case RECT:shape=ParametricGeometryLab.rectangle(number(f[7]),number(f[8]));break;
            case ELLIPSE:shape=ParametricGeometryLab.ellipse(number(f[7])/2,number(f[8])/2,48);break;
            case REGULAR:shape=ParametricGeometryLab.regular(integer(f[7]),number(f[8]));break;
            default:
                if(!"-".equals(f[7]))throw new IllegalArgumentException("polygon syntax");
                String[] pairs=f[8].split(";",-1);if(pairs.length<3||pairs.length>64)throw new IllegalArgumentException("polygon count");
                List<ParametricGeometryLab.Point> p=new ArrayList<>();
                for(String pair:pairs){String[] xy=pair.split(",",-1);if(xy.length!=2)throw new IllegalArgumentException("point");p.add(new ParametricGeometryLab.Point(number(xy[0]),number(xy[1])));}
                shape=new ParametricGeometryLab(p);
        }
        return new Node(id,kind,color,shape,x,y,rot,1,1,visible);
    }
    public static ParametricSceneLab parse(String text,BooleanSupplier session){
        if(text==null||text.length()>12000||!access(session))return null;
        String[] lines=text.trim().split("\\r?\\n",-1);
        if(lines.length<2||lines.length>MAX_OBJECTS+1||!"GEO2".equals(lines[0]))return null;
        LinkedHashMap<String,Node> map=new LinkedHashMap<>();
        try{
            for(int i=1;i<lines.length;i++){Node node=parseNode(lines[i]);if(map.put(node.id,node)!=null)return null;}
            if(!access(session))return null;
            return new ParametricSceneLab(map,session);
        }catch(RuntimeException invalid){return null;}
    }
    private boolean allowed(){if(closed)return false;if(!access(session)){close();return false;}return true;}
    public synchronized List<Node> snapshot(){
        if(!allowed())return Collections.emptyList();return Collections.unmodifiableList(new ArrayList<>(nodes.values()));
    }
    /** Deterministic topmost selection by explicit list order; no guessing a hidden target. */
    public synchronized String pick(double x,double y){
        if(!allowed())return null;
        try{List<Node> list=new ArrayList<>(nodes.values());ParametricGeometryLab.Point p=new ParametricGeometryLab.Point(x,y);
            for(int i=list.size()-1;i>=0;i--){Node n=list.get(i);if(n.visible&&n.shape().contains(p))return n.id;}
            return null;
        }catch(RuntimeException invalid){return null;}
    }
    /** Atomic typed edit batch at expected revision. Refuse mixed syntax and unknown verbs. */
    public synchronized Receipt apply(long expected,String command){
        if(!allowed())return new Receipt(Status.REVOKED,revision);
        if(expected!=revision)return new Receipt(Status.STALE,revision);
        if(command==null||command.length()>1000||revision==Long.MAX_VALUE)return new Receipt(Status.INVALID,revision);
        String[] lines=command.trim().split("\\r?\\n",-1);
        if(lines.length<2||lines.length>9||!"EDIT2".equals(lines[0]))return new Receipt(Status.INVALID,revision);
        LinkedHashMap<String,Node> next=new LinkedHashMap<>(nodes);
        try{
            for(int i=1;i<lines.length;i++){
                String[] f=lines[i].split(" ",-1);if(f.length<2)throw new IllegalArgumentException("command");
                Node n=next.get(f[1]);if(n==null)throw new IllegalArgumentException("id");
                switch(f[0]){
                    case "MOVE":if(f.length!=4)throw new IllegalArgumentException("arity");n=n.transform(number(f[2]),number(f[3]),n.rotation,n.sx,n.sy,n.visible);break;
                    case "ROTATE":if(f.length!=3)throw new IllegalArgumentException("arity");n=n.transform(n.x,n.y,number(f[2]),n.sx,n.sy,n.visible);break;
                    case "SCALE":if(f.length!=4)throw new IllegalArgumentException("arity");n=n.transform(n.x,n.y,n.rotation,number(f[2]),number(f[3]),n.visible);break;
                    case "COLOR":if(f.length!=3)throw new IllegalArgumentException("arity");n=n.recolor(Color.valueOf(f[2]));break;
                    case "VISIBLE":if(f.length!=3)throw new IllegalArgumentException("arity");n=n.transform(n.x,n.y,n.rotation,n.sx,n.sy,visibility(f[2]));break;
                    default:throw new IllegalArgumentException("verb");
                }
                next.put(n.id,n);
            }
            if(!allowed())return new Receipt(Status.REVOKED,revision);
            nodes=next;revision++;return new Receipt(Status.APPLIED,revision);
        }catch(RuntimeException invalid){return new Receipt(Status.INVALID,revision);}
    }
    @Override public synchronized void close(){closed=true;nodes.clear();}
}
