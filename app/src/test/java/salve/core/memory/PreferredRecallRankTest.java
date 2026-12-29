package salve.core.memory;
import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class PreferredRecallRankTest {
    private static float[] v(float a,float b) {float[] x=new float[768];x[0]=a;x[1]=b;return x;}
    @Test public void actualCosineRanksAndNormalizes(){
        assertArrayEquals(new int[]{3,2,1},PreferredRecallRank.rank(new int[]{1,2,3},v(8,0),new float[][]{v(-5,0),v(1,1),v(2,0)}));
    }
    @Test public void stableTie(){assertArrayEquals(new int[]{5,2},PreferredRecallRank.rank(new int[]{5,2},v(1,1),new float[][]{v(1,0),v(1,0)}));}
    @Test public void onlyPermutationAllowed(){List<Integer> base=Arrays.asList(1,4,8);assertEquals(Arrays.asList(8,1,4),PreferredRecallRank.accept(base,new int[]{8,1,4}));}
    @Test public void unknownIdFailsClosed(){List<Integer> base=Arrays.asList(1,4,8);assertSame(base,PreferredRecallRank.accept(base,new int[]{8,1,9}));}
    @Test public void missingFailsClosed(){List<Integer> base=Arrays.asList(1,4,8);assertSame(base,PreferredRecallRank.accept(base,new int[]{8,1}));}
    @Test public void duplicateFailsClosed(){List<Integer> base=Arrays.asList(1,4,8);assertSame(base,PreferredRecallRank.accept(base,new int[]{8,1,1}));}
    @Test public void unavailableFallsBack(){List<Integer> base=Arrays.asList(1,4,8);assertSame(base,PreferredRecallRank.accept(base,null));}
    @Test(expected=IllegalArgumentException.class) public void incompatibleE5Space(){PreferredRecallRank.rank(new int[]{1,2},new float[384],new float[][]{v(1,0),v(0,1)});}
    @Test(expected=IllegalArgumentException.class) public void nonFiniteFailsClosed(){PreferredRecallRank.rank(new int[]{1,2},v(1,0),new float[][]{v(Float.NaN,0),v(0,1)});}
    @Test(expected=IllegalArgumentException.class) public void emptyVectorFailsClosed(){PreferredRecallRank.rank(new int[]{1,2},v(0,0),new float[][]{v(1,0),v(0,1)});}
}