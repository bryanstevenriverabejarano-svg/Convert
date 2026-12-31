package salve.core.evaluation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.Test;
import salve.core.memory.MemoryVectorStore;
import static org.junit.Assert.*;

public class IncrementalMemoryShadowMathTest {
    private static float[] v(int id){Random r=new Random(id*173L+13);float[] out=new float[384];for(int i=0;i<out.length;i++)out[i]=r.nextFloat()*2f-1f;return out;}
    @Test public void quantizedRankingMatchesExistingE5Store(){
        MemoryVectorStore baseline=new MemoryVectorStore();
        List<IncrementalMemoryShadow.Quantized> vectors=new ArrayList<>();
        for(int i=1;i<=2000;i++){float[] p=v(i);baseline.put(i,p);vectors.add(IncrementalMemoryShadow.quantize(p,384));}
        for(int qid:new int[]{1,128,999,2000,3001}){
            float[] q=v(qid),n=IncrementalMemoryShadow.normalize(q,384);
            List<Integer> ids=new ArrayList<>();for(int i=0;i<vectors.size();i++)ids.add(i);
            ids.sort(Comparator.comparingDouble((Integer i)->IncrementalMemoryShadow.score(n,vectors.get(i))).reversed().thenComparingInt(i->i));
            List<MemoryVectorStore.Hit> expected=baseline.candidates(q,8);
            for(int j=0;j<8;j++)assertEquals(expected.get(j).id,ids.get(j)+1);
        }
    }
    @Test public void zeroAndFiniteExtremeVectorsStayDefined(){
        IncrementalMemoryShadow.Quantized zero=IncrementalMemoryShadow.quantize(new float[]{0,0},2);
        assertEquals(0,IncrementalMemoryShadow.score(new float[]{0,1},zero),0);
        float[] n=IncrementalMemoryShadow.normalize(new float[]{Float.MAX_VALUE,Float.MAX_VALUE},2);
        assertTrue(Float.isFinite(n[0]));assertEquals(.70710678,n[0],.000001);
    }
    @Test public void rejectsWrongDimensionAndNonfiniteVector(){
        try{IncrementalMemoryShadow.quantize(new float[]{1},2);fail();}catch(IllegalArgumentException expected){}
        try{IncrementalMemoryShadow.quantize(new float[]{1,Float.NaN},2);fail();}catch(IllegalArgumentException expected){}
    }
}
