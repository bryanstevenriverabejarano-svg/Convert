package salve.presentation.ui;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.scene.ObjectLab;
import salve.core.scene.ObjectLabModel;
import salve.core.scene.CoverScene;
@RunWith(AndroidJUnit4.class)
public class ObjectLabCanvasDeviceTest {
    static final String REQUEST="Crea una escena con un círculo rojo y un cuadrado azul.";
    static final String GOOD="LAB1\nO BALL CIRCLE - RED 250 250 0 70 ON\nO BOX RECT - BLUE 700 700 0 80 ON";
    static final int RED=0xFFFF775C,BLUE=0xFF48BDF1;
    private static Context context(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
    private static ObjectLab.Spec spec(){
        ObjectLabModel.Attempt r=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(GOOD));
        assertEquals(CoverScene.Status.READY,r.status);assertNotNull(r.spec);return r.spec;
    }
    private static View surface(ObjectLabCard card){
        View view=card.getChildAt(2);
        view.measure(View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));
        view.layout(0,0,1000,1000);return view;
    }
    private static int pixel(View v,int x,int y){
        Bitmap b=Bitmap.createBitmap(1000,1000,Bitmap.Config.ARGB_8888);
        try{v.draw(new Canvas(b));return b.getPixel(x,y);}finally{b.recycle();}
    }
    private static void event(View v,int action,int x,int y,long down){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        try{assertTrue(v.dispatchTouchEvent(e));}finally{e.recycle();}
    }
    @Test public void actualAndroidCanvasRendersRequestedPalette(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            ObjectLabCard c=new ObjectLabCard(context(),spec(),()->true,false,null,()->{});
            try{View v=surface(c);assertEquals(RED,pixel(v,250,280));assertEquals(BLUE,pixel(v,700,745));
                assertNotEquals(RED,pixel(v,100,150));assertNotEquals(BLUE,pixel(v,800,745));
            }finally{c.close();}
        });
    }
    @Test public void actualGestureMovesShapeWithoutRecoloringOther(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            ObjectLabCard c=new ObjectLabCard(context(),spec(),()->true,false,null,()->{});
            try{View v=surface(c);long t=SystemClock.uptimeMillis();event(v,MotionEvent.ACTION_DOWN,250,250,t);
                event(v,MotionEvent.ACTION_MOVE,400,400,t);event(v,MotionEvent.ACTION_UP,400,400,t);
                assertEquals(RED,pixel(v,400,435));assertNotEquals(RED,pixel(v,250,280));assertEquals(BLUE,pixel(v,700,745));
            }finally{c.close();}
        });
    }
    @Test public void wrongColorRejectedAndCorrectedBeforeCanvas(){
        AtomicInteger n=new AtomicInteger();
        ObjectLabModel.Attempt bad=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(GOOD.replace("CIRCLE - RED","CIRCLE - GREEN")));
        assertNull(bad.spec);assertEquals(ObjectLabModel.Rejection.COLOR,bad.rejection);
        ObjectLabModel.Attempt fixed=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(n.getAndIncrement()==0?GOOD.replace("CIRCLE - RED","CIRCLE - GREEN"):GOOD));
        assertEquals(CoverScene.Status.READY,fixed.status);assertEquals(2,fixed.proposals);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            ObjectLabCard c=new ObjectLabCard(context(),fixed.spec,()->true,false,null,()->{});
            try{assertEquals(RED,pixel(surface(c),250,280));}finally{c.close();}
        });
    }
    @Test public void revokedSessionStopsCanvasAndGesture(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            AtomicBoolean current=new AtomicBoolean(true);
            ObjectLabCard c=new ObjectLabCard(context(),spec(),current::get,false,null,()->{});
            View v=surface(c);assertEquals(RED,pixel(v,250,280));current.set(false);
            assertEquals(0,pixel(v,250,280));
            MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),MotionEvent.ACTION_DOWN,250,250,0);
            try{assertFalse(v.dispatchTouchEvent(e));}finally{e.recycle();}
            assertEquals(0,c.getChildCount());
        });
    }

    @Test public void actualCompositionHonorsThreeDifferentRequestedColors(){
        String request="Quisiera una escena con tres círculos, uno rojo, otro verde y otro blanco.";
        String fixture="LAB1\nO ONE CIRCLE - RED 200 500 0 60 ON\nO TWO CIRCLE - GREEN 500 500 0 60 ON\nO THREE CIRCLE - WHITE 800 500 0 60 ON";
        assertTrue(ObjectLabModel.requested(request));
        ObjectLabModel.Attempt attempt=ObjectLabModel.proposeDiagnostic(request,()->true,(p,g)->CoverScene.ModelOutput.text(fixture));
        assertEquals(CoverScene.Status.READY,attempt.status);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            ObjectLabCard c=new ObjectLabCard(context(),attempt.spec,()->true,false,null,()->{});
            try{View v=surface(c);assertEquals(RED,pixel(v,200,535));assertEquals(0xFF75D99D,pixel(v,500,535));assertEquals(0xFFEAF2FA,pixel(v,800,535));}
            finally{c.close();}
        });
    }
    @Test public void ambiguousOrMixedRequestNeverCallsModel(){
        String[] denied={"Quisiera una escena con tres círculos, uno rojo, otro verde y consulta recuerdos",
                "Crea una escena con dos círculos, uno rojo y un cuadrado azul y otro verde"};
        for(String q:denied){
            assertFalse(ObjectLabModel.requested(q));
            ObjectLabModel.Attempt a=ObjectLabModel.proposeDiagnostic(q,()->true,(p,g)->{fail("invalid request must not execute");return null;});
            assertNull(a.spec);assertEquals(CoverScene.Status.BAD_REQUEST,a.status);
        }
    }
}
