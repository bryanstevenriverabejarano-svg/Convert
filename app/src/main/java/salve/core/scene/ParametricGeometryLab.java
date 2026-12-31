package salve.core.scene;
import java.util.*;
/** Pure isolated geometry representation; shape parameters, not named-case rendering.
 * Simple closed polygons (ellipse approximated by a bounded polygon).
 * No asset loading, execution, persistence or integration. */
public final class ParametricGeometryLab {
    private static final double EPS=1e-8,MAX=1e6;
    public static final int MAX_POINTS=128;
    public static final class Point {
        public final double x,y;
        public Point(double x,double y){finite(x);finite(y);this.x=x;this.y=y;}
    }
    public static final class Bounds {
        public final double left,top,right,bottom;
        Bounds(double a,double b,double c,double d){left=a;top=b;right=c;bottom=d;}
        public double width(){return right-left;}
        public double height(){return bottom-top;}
    }
    private final List<Point> points;
    public ParametricGeometryLab(List<Point> source){
        if(source==null||source.size()<3||source.size()>MAX_POINTS)throw new IllegalArgumentException("point count");
        List<Point> p=new ArrayList<>(source.size());
        for(Point v:source){if(v==null)throw new IllegalArgumentException("point");p.add(new Point(v.x,v.y));}
        for(int i=0;i<p.size();i++){
            Point a=p.get(i),b=p.get((i+1)%p.size());
            if(Math.hypot(a.x-b.x,a.y-b.y)<EPS)throw new IllegalArgumentException("duplicate edge");
            Point c=p.get((i+2)%p.size());
            // Adjacent edges may be collinear only in the same direction.
            if(Math.abs(cross(a,b,c))<EPS&&(b.x-a.x)*(c.x-b.x)+(b.y-a.y)*(c.y-b.y)<0)throw new IllegalArgumentException("backtrack");
            for(int j=i+1;j<p.size();j++){
                if(j==i+1||(i==0&&j==p.size()-1))continue;
                if(intersect(a,b,p.get(j),p.get((j+1)%p.size())))throw new IllegalArgumentException("self intersection");
            }
        }
        points=Collections.unmodifiableList(p);
        if(area()<=EPS)throw new IllegalArgumentException("degenerate");
    }
    private static void finite(double v){if(!Double.isFinite(v)||Math.abs(v)>MAX)throw new IllegalArgumentException("coordinate");}
    private static void positive(double v){finite(v);if(v<=EPS)throw new IllegalArgumentException("dimension");}
    public List<Point> points(){return points;}
    public static ParametricGeometryLab rectangle(double width,double height){
        positive(width);positive(height);double x=width/2,y=height/2;
        return new ParametricGeometryLab(Arrays.asList(new Point(-x,-y),new Point(x,-y),new Point(x,y),new Point(-x,y)));
    }
    public static ParametricGeometryLab ellipse(double rx,double ry,int n){
        positive(rx);positive(ry);if(n<3||n>MAX_POINTS)throw new IllegalArgumentException("segments");
        List<Point> v=new ArrayList<>();for(int i=0;i<n;i++){double a=2*Math.PI*i/n;v.add(new Point(rx*Math.cos(a),ry*Math.sin(a)));}
        return new ParametricGeometryLab(v);
    }
    public static ParametricGeometryLab regular(int n,double radius){return ellipse(radius,radius,n);}
    public ParametricGeometryLab transform(double dx,double dy,double rotation,double sx,double sy){
        finite(dx);finite(dy);finite(rotation);positive(sx);positive(sy);
        double a=Math.toRadians(rotation),cos=Math.cos(a),sin=Math.sin(a);
        List<Point> v=new ArrayList<>();for(Point p:points){double x=p.x*sx,y=p.y*sy;v.add(new Point(dx+x*cos-y*sin,dy+x*sin+y*cos));}
        return new ParametricGeometryLab(v);
    }
    public Bounds bounds(){
        double a=Double.POSITIVE_INFINITY,b=a,c=Double.NEGATIVE_INFINITY,d=c;
        for(Point p:points){a=Math.min(a,p.x);b=Math.min(b,p.y);c=Math.max(c,p.x);d=Math.max(d,p.y);}
        return new Bounds(a,b,c,d);
    }
    public double area(){
        // Translate before shoelace sum to reduce cancellation far from origin.
        Point origin=points.get(0);double total=0;
        for(int i=1;i<points.size()-1;i++){Point a=points.get(i),b=points.get(i+1);total+=(a.x-origin.x)*(b.y-origin.y)-(a.y-origin.y)*(b.x-origin.x);}
        return Math.abs(total)/2;
    }
    private static double cross(Point a,Point b,Point c){return (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x);}
    private static boolean on(Point a,Point b,Point p){
        return Math.abs(cross(a,b,p))<=EPS&&p.x>=Math.min(a.x,b.x)-EPS&&p.x<=Math.max(a.x,b.x)+EPS&&p.y>=Math.min(a.y,b.y)-EPS&&p.y<=Math.max(a.y,b.y)+EPS;
    }
    private static boolean intersect(Point a,Point b,Point c,Point d){
        if(on(a,b,c)||on(a,b,d)||on(c,d,a)||on(c,d,b))return true;
        double x=cross(a,b,c),y=cross(a,b,d),u=cross(c,d,a),v=cross(c,d,b);
        return (x>EPS&&y< -EPS||x< -EPS&&y>EPS)&&(u>EPS&&v< -EPS||u< -EPS&&v>EPS);
    }
    public boolean contains(Point p){
        if(p==null)return false;boolean inside=false;
        for(int i=0,j=points.size()-1;i<points.size();j=i++){
            Point a=points.get(j),b=points.get(i);
            if(on(a,b,p))return true;
            if((a.y>p.y)!=(b.y>p.y)&&p.x<(b.x-a.x)*(p.y-a.y)/(b.y-a.y)+a.x)inside=!inside;
        }
        return inside;
    }
    public boolean overlaps(ParametricGeometryLab b){
        if(b==null)return false;
        Bounds x=bounds(),y=b.bounds();
        if(x.right<y.left-EPS||y.right<x.left-EPS||x.bottom<y.top-EPS||y.bottom<x.top-EPS)return false;
        for(int i=0;i<points.size();i++)for(int j=0;j<b.points.size();j++)
            if(intersect(points.get(i),points.get((i+1)%points.size()),b.points.get(j),b.points.get((j+1)%b.points.size())))return true;
        return contains(b.points.get(0))||b.contains(points.get(0));
    }
}
