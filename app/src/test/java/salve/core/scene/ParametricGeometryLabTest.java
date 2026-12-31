package salve.core.scene;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class ParametricGeometryLabTest {
    static ParametricGeometryLab.Point p(double x,double y){return new ParametricGeometryLab.Point(x,y);}
    static ParametricGeometryLab r(double w,double h){return ParametricGeometryLab.rectangle(w,h);}
    @Test public void actualRectangleAndSquareDiffer(){
        assertEquals(120,r(120,60).bounds().width(),1e-8);assertEquals(60,r(120,60).bounds().height(),1e-8);
        assertEquals(7200,r(120,60).area(),1e-8);assertEquals(3600,r(60,60).area(),1e-8);
    }
    @Test public void rotationAndScale(){
        var x=r(120,60).transform(400,200,90,2,.5);assertEquals(30,x.bounds().width(),1e-7);assertEquals(240,x.bounds().height(),1e-7);
        assertEquals(7200,x.area(),1e-7);assertTrue(x.contains(p(400,200)));
    }
    @Test public void polygonGeneralization(){
        for(int n=3;n<=128;n++){double a=n*49*Math.sin(2*Math.PI/n)/2;assertEquals(a,ParametricGeometryLab.regular(n,7).area(),1e-7);}
    }
    @Test public void ellipseApproximation(){
        var e=ParametricGeometryLab.ellipse(70,20,128);assertEquals(140,e.bounds().width(),1e-7);assertEquals(40,e.bounds().height(),1e-7);
        assertTrue(Math.abs(e.area()-Math.PI*70*20)/(Math.PI*70*20)<.001);
    }
    @Test public void concaveContainment(){
        var c=new ParametricGeometryLab(Arrays.asList(p(0,0),p(5,0),p(5,1),p(1,1),p(1,5),p(0,5)));
        assertTrue(c.contains(p(.5,4)));assertFalse(c.contains(p(3,3)));assertTrue(c.contains(p(1,2)));
        assertFalse(c.overlaps(r(.2,.2).transform(3,3,0,1,1)));
    }
    @Test public void edgeAndNestedOverlap(){
        assertTrue(r(4,4).overlaps(r(1,1)));assertTrue(r(4,4).overlaps(r(4,4).transform(4,0,0,1,1)));
        assertFalse(r(4,4).overlaps(r(4,4).transform(4.01,0,0,1,1)));
    }
    @Test public void crossingWithoutContainedVertices(){
        assertTrue(r(8,1).overlaps(r(8,1).transform(0,0,90,1,1)));
    }
    @Test public void rejectsSelfIntersection(){
        assertThrows(IllegalArgumentException.class,()->new ParametricGeometryLab(Arrays.asList(p(0,0),p(2,2),p(0,2),p(2,0))));
    }
    @Test public void rejectsBadDimensions(){
        assertThrows(IllegalArgumentException.class,()->r(0,2));assertThrows(IllegalArgumentException.class,()->r(Double.NaN,2));
        assertThrows(IllegalArgumentException.class,()->ParametricGeometryLab.regular(129,1));
        assertThrows(IllegalArgumentException.class,()->new ParametricGeometryLab(Arrays.asList(p(0,0),p(2,0),p(1,0),p(1,2))));
    }
    @Test public void immutable(){
        List<ParametricGeometryLab.Point> list=new ArrayList<>(Arrays.asList(p(0,0),p(2,0),p(2,2)));
        var x=new ParametricGeometryLab(list);list.clear();assertEquals(2,x.area(),1e-8);assertThrows(UnsupportedOperationException.class,()->x.points().clear());
    }
    @Test public void randomizedAreaAndOverlapSymmetry(){
        Random rng=new Random(1228);for(int i=0;i<300;i++){
            double w=1+rng.nextDouble()*100,h=1+rng.nextDouble()*100,sx=.1+rng.nextDouble()*3,sy=.1+rng.nextDouble()*3;
            var a=r(w,h).transform(100,300,rng.nextDouble()*360,sx,sy);
            assertEquals(w*h*sx*sy,a.area(),1e-6);var b=r(30,40).transform(rng.nextDouble()*500,rng.nextDouble()*500,45,1,1);
            assertEquals(a.overlaps(b),b.overlaps(a));assertTrue(a.contains(p(100,300)));
        }
    }
}
