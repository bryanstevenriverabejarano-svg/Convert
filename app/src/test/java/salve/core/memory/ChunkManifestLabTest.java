package salve.core.memory;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
public class ChunkManifestLabTest {
    static byte[] bytes(int n,int seed){byte[] b=new byte[n];new Random(seed).nextBytes(b);return b;}
    @Test public void exactIndependentEpisodes()throws Exception{
        var store=new ChunkManifestLab(()->true);byte[] raw=bytes(18000,33);
        var a=store.add(1,100,2,raw);int unique=store.chunkCount();var b=store.add(2,200,7,raw);
        assertEquals(2,store.episodeCount());assertEquals(unique,store.chunkCount());assertEquals(100,a.at);assertEquals(7,b.sourceRevision);
        assertArrayEquals(raw,store.read(1));assertArrayEquals(raw,store.read(2));
    }
    @Test public void changedVersionSharesChunksAndPreservesBoth()throws Exception{
        var store=new ChunkManifestLab(()->true);byte[] a=bytes(65536,77),b=new byte[a.length+24];
        System.arraycopy(a,0,b,0,1200);System.arraycopy(bytes(24,18),0,b,1200,24);System.arraycopy(a,1200,b,1224,a.length-1200);
        var old=store.add(1,100,1,a);var latest=store.add(2,200,2,b);
        Set<String> x=new HashSet<>();for(var r:old.manifest().refs())x.add(r.key());
        int overlap=0;for(var r:latest.manifest().refs())if(x.contains(r.key()))overlap++;
        assertTrue(overlap>old.manifest().refs().size()/2);assertArrayEquals(a,store.read(1));assertArrayEquals(b,store.read(2));
    }
    @Test public void explicitReferenceRemovalKeepsOtherEpisode()throws Exception{
        var store=new ChunkManifestLab(()->true);byte[] a=bytes(10000,11);store.add(1,1,1,a);store.add(2,2,2,a);int n=store.chunkCount();
        assertFalse(store.removeFixtureEpisode(1,1,false));assertFalse(store.removeFixtureEpisode(1,7,true));
        assertTrue(store.removeFixtureEpisode(1,1,true));assertEquals(n,store.chunkCount());assertArrayEquals(a,store.read(2));
        assertTrue(store.removeFixtureEpisode(2,2,true));assertEquals(0,store.chunkCount());
    }
    @Test public void corruptedOrMissingChunkNoPartialOutput()throws Exception{
        var store=new ChunkManifestLab(()->true);var e=store.add(1,1,1,bytes(2048,5));
        assertThrows(java.io.IOException.class,()->ChunkManifestLab.materialize(e.manifest(),k->null));
        assertThrows(java.io.IOException.class,()->ChunkManifestLab.materialize(e.manifest(),k->new ChunkManifestLab.Payload(new byte[]{1,2,3},10)));
    }
    @Test public void noMutationOfCallerBytes()throws Exception{
        var store=new ChunkManifestLab(()->true);byte[] a=bytes(6000,5),copy=a.clone();store.add(1,1,1,a);a[0]^=1;byte[] got=store.read(1);got[1]^=1;assertArrayEquals(copy,store.read(1));
    }
    @Test public void ownerRevocationClearsOnlyDerivedLabStore()throws Exception{
        AtomicBoolean gate=new AtomicBoolean(true);var store=new ChunkManifestLab(gate::get);byte[] a=bytes(5000,11);store.add(1,1,1,a);gate.set(false);
        assertThrows(SecurityException.class,()->store.read(1));assertEquals(0,store.chunkCount());assertEquals(5000,a.length);
        gate.set(true);assertThrows(SecurityException.class,()->store.add(2,2,2,a));
    }
    @Test public void revokedBeforeCommitDoesNotPublish()throws Exception{
        AtomicInteger n=new AtomicInteger();var store=new ChunkManifestLab(()->n.incrementAndGet()<2);assertThrows(SecurityException.class,()->store.add(1,1,1,bytes(5000,12)));
        assertEquals(0,store.episodeCount());assertEquals(0,store.chunkCount());
    }
    @Test public void boundsAndDuplicateId()throws Exception{
        var store=new ChunkManifestLab(()->true);assertThrows(IllegalArgumentException.class,()->store.add(1,1,1,new byte[0]));assertThrows(IllegalArgumentException.class,()->store.add(1,1,1,new byte[ChunkManifestLab.MAX_BYTES+1]));
        store.add(1,1,1,bytes(100,2));assertThrows(IllegalArgumentException.class,()->store.add(1,1,2,bytes(100,3)));assertEquals(1,store.episodeCount());
    }
    @Test public void randomizedExactAndBoundedChunks()throws Exception{
        var store=new ChunkManifestLab(()->true);Random r=new Random(49283);
        for(int j=1;j<=120;j++){byte[] b=new byte[1+r.nextInt(24000)];r.nextBytes(b);var e=store.add(j,j,1,b);int total=0;for(var ref:e.manifest().refs()){assertTrue(ref.length<=4096);total+=ref.length;}assertEquals(b.length,total);assertArrayEquals(b,store.read(j));}
    }
    @Test public void globalBudgetFailureLeavesExistingEpisode()throws Exception{
        var store=new ChunkManifestLab(()->true,4096);byte[] a=bytes(2000,22);store.add(1,1,1,a);
        assertThrows(IllegalStateException.class,()->store.add(2,2,2,bytes(4000,23)));
        assertEquals(1,store.episodeCount());assertArrayEquals(a,store.read(1));
    }
}
