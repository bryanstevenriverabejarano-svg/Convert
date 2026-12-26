package salve.core.autonomy;
import org.junit.Test;
import static org.junit.Assert.*;
public class PrecedenceScheduleSolverTest {
    @Test public void parallelPrecedenceAndOneWorker() {
        int[] d={4,3,5,2}, deps={0,1,0,6};
        PrecedenceScheduleSolver.Result r=PrecedenceScheduleSolver.solve(d,deps,2,10000,()->false);
        assertEquals(9,r.makespan); assertTrue(r.optimal);
        assertTrue(PrecedenceScheduleSolver.verify(d,deps,2,r.starts(),r.workers(),9));
        PrecedenceScheduleSolver.Result serial=PrecedenceScheduleSolver.solve(d,deps,1,10000,()->false);
        assertEquals(14,serial.makespan); assertTrue(serial.optimal);
    }
    @Test public void searchesBeyondLoadBoundAndReportsLimitedSearch() {
        int[] d={2,2,2}, deps={0,0,0};
        PrecedenceScheduleSolver.Result r=PrecedenceScheduleSolver.solve(d,deps,2,1000,()->false);
        assertEquals(4,r.makespan); assertEquals(3,r.lowerBound); assertTrue(r.optimal);
        PrecedenceScheduleSolver.Result limited=PrecedenceScheduleSolver.solve(d,deps,2,1,()->false);
        assertEquals(4,limited.makespan); assertFalse(limited.optimal);
    }
    @Test public void independentVerifierRejectsOverlapAndPrecedence() {
        assertFalse(PrecedenceScheduleSolver.verify(new int[]{3,2},new int[]{0,0},1,new int[]{0,1},new int[]{0,0},3));
        assertFalse(PrecedenceScheduleSolver.verify(new int[]{3,2},new int[]{0,1},2,new int[]{0,0},new int[]{0,1},3));
        assertFalse(PrecedenceScheduleSolver.verify(new int[]{3,2},new int[]{0,1},2,new int[]{0,3},new int[]{0,1},6));
    }
    @Test public void refusesCyclesAndOutOfRange() {
        for(int[] deps:new int[][]{{2,1},{0,4},{1,0}}) {
            try { PrecedenceScheduleSolver.solve(new int[]{1,1},deps,2,100,()->false); fail(); }
            catch(IllegalArgumentException expected) {}
        }
    }
    @Test public void variedSmallCasesAgainstIndependentTimeGrid() {
        java.util.Random random=new java.util.Random(8102);
        for(int trial=0;trial<20;trial++){
            int n=4,m=2; int[] d=new int[n],deps=new int[n]; int horizon=0;
            for(int i=0;i<n;i++){d[i]=1+random.nextInt(3);horizon+=d[i];for(int j=0;j<i;j++)if(random.nextBoolean())deps[i]|=1<<j;}
            int expected=horizon;
            for(int target=1;target<=horizon;target++) if(grid(d,deps,m,target,0,new int[n],new int[n])){expected=target;break;}
            PrecedenceScheduleSolver.Result r=PrecedenceScheduleSolver.solve(d,deps,m,100000,()->false);
            assertEquals(expected,r.makespan);assertTrue(r.optimal);
        }
    }
    private boolean grid(int[] d,int[] deps,int m,int target,int i,int[] start,int[] worker){
        if(i==d.length) return PrecedenceScheduleSolver.verify(d,deps,m,start,worker,target);
        for(int t=0;t+d[i]<=target;t++) for(int w=0;w<m;w++){
            start[i]=t;worker[i]=w;
            boolean ok=true;
            for(int j=0;j<i;j++){
                if((deps[i]&(1<<j))!=0 && start[j]+d[j]>t)ok=false;
                if(worker[j]==w && t<start[j]+d[j] && start[j]<t+d[i])ok=false;
            }
            if(ok&&grid(d,deps,m,target,i+1,start,worker))return true;
        }
        return false;
    }
}
