package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
public class AdaptiveArchiveCacheLabTest {
    private static AdaptiveArchiveCacheLab cache(AtomicBoolean g){return new AdaptiveArchiveCacheLab(8192,16,30,.5,g::get);}
    @Test public void exactCopyAndHit()throws Exception{
        AtomicBoolean g=new AtomicBoolean(true);AtomicInteger loads=new AtomicInteger();var c=cache(g);byte[] original={1,2};
        byte[] result=c.get(1,1,(i,r)->{loads.incrementAndGet();return original;});result[0]=99;original[0]=77;
        assertArrayEquals(new byte[]{1,2},c.get(1,1,(i,r)->{throw new AssertionError();}));assertEquals(1,loads.get());
    }
    @Test public void revisionChanges()throws Exception{
        var c=cache(new AtomicBoolean(true));
        assertArrayEquals(new byte[]{1},c.get(1,1,(i,r)->new byte[]{1}));
        assertArrayEquals(new byte[]{2},c.get(1,2,(i,r)->new byte[]{2}));
        assertArrayEquals(new byte[]{2},c.get(1,2,(i,r)->{throw new AssertionError();}));
    }
    @Test public void revokeBeforeRead()throws Exception{
        AtomicBoolean g=new AtomicBoolean(true);var c=cache(g);c.get(1,1,(i,r)->new byte[]{5});g.set(false);
        try{c.get(1,1,(i,r)->{throw new AssertionError();});fail();}catch(SecurityException expected){}
        assertEquals(0,c.hotEntries());assertEquals(0,c.historyEntries());
        g.set(true);try{c.get(2,1,(i,r)->new byte[]{4});fail();}catch(SecurityException expected){}
    }
    @Test public void revokeDuringRead()throws Exception{
        AtomicBoolean g=new AtomicBoolean(true);var c=cache(g);
        try{c.get(1,1,(i,r)->{g.set(false);return new byte[]{3};});fail();}catch(SecurityException expected){}
        assertEquals(0,c.hotEntries());
    }
    @Test public void missingAndFailedReadNeverCached()throws Exception{
        var c=cache(new AtomicBoolean(true));assertNull(c.get(1,1,(i,r)->null));
        try{c.get(1,1,(i,r)->{throw new java.io.IOException();});fail();}catch(java.io.IOException expected){}
        assertEquals(0,c.hotEntries());assertEquals(0,c.historyEntries());assertArrayEquals(new byte[]{2},c.get(1,1,(i,r)->new byte[]{2}));
    }
    @Test public void oversizedReturnedButNotCached()throws Exception{
        var c=cache(new AtomicBoolean(true));assertEquals(20000,c.get(1,1,(i,r)->new byte[20000]).length);assertEquals(0,c.hotEntries());
    }
    @Test public void randomBudgetAndExact()throws Exception{
        var c=cache(new AtomicBoolean(true));Random r=new Random(9381);
        for(int t=0;t<10000;t++){long id=1+r.nextInt(50),rev=r.nextInt(4);
            byte[] expected=new byte[(int)(id*17+10)];Arrays.fill(expected,(byte)(id+rev));
            assertArrayEquals(expected,c.get(id,rev,(i,v)->expected));
            assertTrue(c.chargedBytes()<=8192);assertTrue(c.historyEntries()<=16);
            assertTrue(c.queueEntries()<=3*c.hotEntries()+32);
        }
    }
    @Test public void repeatedHitQueueBound()throws Exception{
        var c=cache(new AtomicBoolean(true));for(int i=0;i<5000;i++)c.get(1,1,(k,r)->new byte[96]);assertTrue(c.queueEntries()<=35);
    }
    @Test public void explicitClose()throws Exception{
        var c=cache(new AtomicBoolean(true));c.get(1,1,(i,r)->new byte[]{1});c.close();
        assertEquals(0,c.hotEntries());try{c.get(1,1,(i,r)->new byte[]{1});fail();}catch(SecurityException expected){}
    }
    @Test public void throwingGate()throws Exception{
        var c=new AdaptiveArchiveCacheLab(8192,16,30,.5,()->{throw new IllegalStateException();});
        try{c.get(1,1,(i,r)->{throw new AssertionError();});fail();}catch(SecurityException expected){}
    }
}
