package salve.core.vida;
import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.Files;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
public class VidaUiRevocationTest {
    @Test public void revocationDuringFetchDoesNotCommitOrPush() throws Exception {
        java.io.File file=Files.createTempDirectory("vida-ui-revoke").resolve("vida.tsv").toFile();
        AtomicBoolean valid=new AtomicBoolean(true);
        AtomicInteger pushes=new AtomicInteger();
        VidaLog remote=VidaPlanner.setPlanned(new VidaLog(),2,"comida","SINTETICO");
        VidaService service=new VidaService(file,Clock.systemUTC(),new VidaService.Cloud(){
            public String fetch(){valid.set(false);return remote.serialize();}
            public void push(String content){pushes.incrementAndGet();}
        });
        try{service.update(l->VidaPlanner.setPlanned(l,1,"comida","nuevo"),valid::get);fail("revocado");}catch(java.io.InterruptedIOException expected){}
        assertFalse(file.exists());assertEquals(0,pushes.get());
    }
    @Test public void revocationInsideMutationDoesNotPersist() throws Exception {
        java.io.File file=Files.createTempDirectory("vida-ui-mutation").resolve("vida.tsv").toFile();
        VidaService service=new VidaService(file);AtomicBoolean valid=new AtomicBoolean(true);
        service.update(l->VidaPlanner.setPlanned(l,2,"comida","original"));
        try{service.update(l->{valid.set(false);return VidaPlanner.setPlanned(l,2,"comida","cambio");},valid::get);fail("revocado");}catch(java.io.InterruptedIOException expected){}
        assertEquals("original",VidaPlanner.planned(service.readLocal(),2,"comida"));
    }
    @Test public void unauthorizedReadAndWorkoutRejectBeforeCloud() throws Exception {
        java.io.File file=Files.createTempDirectory("vida-ui-guard").resolve("vida.tsv").toFile();
        AtomicInteger fetches=new AtomicInteger();
        VidaService service=new VidaService(file,Clock.systemUTC(),new VidaService.Cloud(){public String fetch(){fetches.incrementAndGet();return null;}public void push(String s){fail("push");}});
        try{service.read(()->false);fail("revocado");}catch(java.io.InterruptedIOException expected){}
        try{service.saveWorkout(java.util.Collections.emptyList(),()->false);fail("revocado");}catch(java.io.InterruptedIOException expected){}
        assertEquals(0,fetches.get());assertFalse(file.exists());
    }
}
