package salve.core.evaluation;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicInteger;

public class MultimodalHoldoutTest {
    private static float[] v(int i){float[] v=new float[768];v[i]=1;return v;}
    @Test public void onlyExactCommand(){assertTrue(MultimodalHoldout.isCommand("Comparar recuerdos multimodales independientes"));assertFalse(MultimodalHoldout.isCommand("Quiero comparar recuerdos multimodales independientes"));}
    @Test public void fixtureManifestIsRestricted(){for(int i=0;i<12;i++){assertTrue(MultimodalHoldout.filename(i).matches("(image|audio)0[1-6]\\.(png|wav)"));assertEquals(i>=6,MultimodalHoldout.audio(i));assertEquals(64,MultimodalHoldout.sha(i).length());assertTrue(MultimodalHoldout.bytes(i)>0&&MultimodalHoldout.bytes(i)<524288);}}
    @Test public void provesEachDirectionAcrossAllTwelvePlusNegatives()throws Exception{
        AtomicInteger t=new AtomicInteger(),m=new AtomicInteger();MultimodalHoldout.Result r=MultimodalHoldout.run(new MultimodalHoldout.Encoder(){
            public float[] text(String s){int n=t.getAndIncrement();return v(n<24?n%12:12);}
            public float[] media(int id){m.incrementAndGet();return v(id);}
        },()->false);
        assertEquals(6,r.imageToText);assertEquals(6,r.audioToText);assertEquals(6,r.textToImage);assertEquals(6,r.textToAudio);
        assertEquals(28,t.get());assertEquals(12,m.get());assertEquals(28,r.rows.size());assertTrue(r.rows.get(24).startsWith("sin candidato verdadero"));
    }
    @Test public void tiedVectorsNeverCountAsCorrect()throws Exception{
        MultimodalHoldout.Result r=MultimodalHoldout.run(new MultimodalHoldout.Encoder(){public float[] text(String s){return v(0);}public float[] media(int id){return v(0);}},()->false);
        assertEquals(0,r.imageToText+r.audioToText+r.textToImage+r.textToAudio);
    }
    @Test(expected=InterruptedException.class) public void cancelledBeforeInputs()throws Exception{
        MultimodalHoldout.run(new MultimodalHoldout.Encoder(){public float[] text(String s){throw new AssertionError();}public float[] media(int id){throw new AssertionError();}},()->true);
    }
    @Test(expected=IllegalArgumentException.class) public void wrongSpaceFailsClosed()throws Exception{
        MultimodalHoldout.run(new MultimodalHoldout.Encoder(){public float[] text(String s){return new float[384];}public float[] media(int id){return v(id);}},()->false);
    }
}
