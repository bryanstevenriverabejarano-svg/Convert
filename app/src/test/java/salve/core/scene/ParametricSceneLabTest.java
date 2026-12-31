package salve.core.scene;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
public class ParametricSceneLabTest {
    static final String SCENE="GEO2\nO R RECT RED 200 200 0 120 60 ON\nO E ELLIPSE BLUE 500 500 0 100 40 ON\nO P REGULAR GREEN 800 800 0 5 35 ON";
    static ParametricSceneLab create(){var x=ParametricSceneLab.parse(SCENE,()->true);assertNotNull(x);return x;}
    @Test public void actualGeometryCorrectAndVaried(){
        var x=create();var l=x.snapshot();assertEquals(120,l.get(0).shape().bounds().width(),1e-7);assertEquals(60,l.get(0).shape().bounds().height(),1e-7);
        assertEquals(100,l.get(1).shape().bounds().width(),1e-7);assertEquals(40,l.get(1).shape().bounds().height(),1e-7);
        assertEquals(5,l.get(2).shape().points().size());
    }
    @Test public void freeConcavePolygon(){
        var x=ParametricSceneLab.parse("GEO2\nO P POLYGON GRAY 400 400 0 - 0,0;80,0;80,20;20,20;20,80;0,80 ON",()->true);
        assertNotNull(x);assertEquals("P",x.pick(410,450));assertNull(x.pick(450,450));
    }
    @Test public void editWorksAndDoesNotAffectOtherShape(){
        var x=create();var r=x.apply(0,"EDIT2\nMOVE R 250 250\nROTATE R 90\nSCALE R 2 0.5\nCOLOR R YELLOW");
        assertEquals(ParametricSceneLab.Status.APPLIED,r.status);assertEquals(1,r.revision);
        var l=x.snapshot();assertEquals(30,l.get(0).shape().bounds().width(),1e-7);assertEquals(240,l.get(0).shape().bounds().height(),1e-7);
        assertEquals(ParametricSceneLab.Color.YELLOW,l.get(0).color);assertEquals(500,l.get(1).x,1e-8);assertEquals(ParametricSceneLab.Color.BLUE,l.get(1).color);
    }
    @Test public void atomicFailureAndStale(){
        var x=create();var r=x.apply(0,"EDIT2\nMOVE R 250 250\nMOVE E 999 999");assertEquals(ParametricSceneLab.Status.INVALID,r.status);assertEquals(200,x.snapshot().get(0).x,1e-8);
        assertEquals(ParametricSceneLab.Status.APPLIED,x.apply(0,"EDIT2\nMOVE R 250 250").status);
        assertEquals(ParametricSceneLab.Status.STALE,x.apply(0,"EDIT2\nMOVE R 300 300").status);assertEquals(250,x.snapshot().get(0).x,1e-8);
    }
    @Test public void topmostAndHiddenSelection(){
        var x=ParametricSceneLab.parse("GEO2\nO A RECT RED 300 300 0 100 60 ON\nO B ELLIPSE BLUE 300 300 0 50 50 ON",()->true);
        assertEquals("B",x.pick(300,300));assertEquals(ParametricSceneLab.Status.APPLIED,x.apply(0,"EDIT2\nVISIBLE B OFF").status);assertEquals("A",x.pick(300,300));
    }
    @Test public void invalidMixedRequestsNeverExecute(){
        var x=create();for(String t:new String[]{"EDIT2\nMOVE R 250 250\nSEND R","EDIT2\nMOVE R NaN 300","EDIT2\nCOLOR R PURPLE","EDIT2\nMOVE R 250 250 extra","EDIT2\nMOVE X 250 250","EDIT2\nSCALE R 0 1"})assertEquals(ParametricSceneLab.Status.INVALID,x.apply(0,t).status);
        assertEquals(200,x.snapshot().get(0).x,1e-8);
    }
    @Test public void malformedShapesRejected(){
        for(String t:new String[]{"GEO2\nO R RECT RED 10 10 0 120 60 ON","GEO2\nO R RECT RED 200 200 0 -1 60 ON","GEO2\nO R REGULAR RED 200 200 0 129 60 ON","GEO2\nO R POLYGON RED 200 200 0 - 0,0;80,80;0,80;80,0 ON",SCENE+"\nO R RECT RED 300 300 0 30 30 ON",SCENE+"\nSEND EXTERNAL"})assertNull(ParametricSceneLab.parse(t,()->true));
    }
    @Test public void revokedSession(){
        AtomicBoolean gate=new AtomicBoolean(true);var x=ParametricSceneLab.parse(SCENE,gate::get);gate.set(false);
        assertEquals(ParametricSceneLab.Status.REVOKED,x.apply(0,"EDIT2\nMOVE R 250 250").status);assertTrue(x.snapshot().isEmpty());assertNull(x.pick(200,200));
    }
    @Test public void revokeBetweenValidationAndCommit(){
        AtomicInteger n=new AtomicInteger();var x=ParametricSceneLab.parse(SCENE,()->n.incrementAndGet()<4);
        assertNotNull(x);assertEquals(ParametricSceneLab.Status.REVOKED,x.apply(0,"EDIT2\nMOVE R 250 250").status);assertTrue(x.snapshot().isEmpty());
    }
    @Test public void randomizedNewDimensionsAndRotation(){
        Random r=new Random(49283);
        for(int i=0;i<200;i++){
            int w=10+r.nextInt(230),h=10+r.nextInt(230),a=r.nextInt(361)-180,n=3+r.nextInt(30);
            String q="GEO2\nO X RECT RED 500 500 "+a+" "+w+" "+h+" ON\nO Y REGULAR BLUE 200 200 0 "+n+" 30 ON";
            var x=ParametricSceneLab.parse(q,()->true);assertNotNull(x);assertEquals(w*h,x.snapshot().get(0).shape().area(),1e-6);assertEquals(n,x.snapshot().get(1).shape().points().size());
            assertEquals(ParametricSceneLab.Status.APPLIED,x.apply(0,"EDIT2\nSCALE X 0.5 0.5").status);assertEquals(w*h*.25,x.snapshot().get(0).shape().area(),1e-6);
        }
    }
}
