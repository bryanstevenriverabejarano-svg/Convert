package salve.data.db;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class CompactArchiveOwnerAuditTest {
 private static RecuerdoDao source(List<RecuerdoEntity> rows,AtomicInteger calls,Runnable after){
     return (RecuerdoDao)Proxy.newProxyInstance(RecuerdoDao.class.getClassLoader(),new Class[]{RecuerdoDao.class},
             (proxy,method,args)->{
                 if(!method.getName().equals("pageForCloud")&&!method.getName().equals("recientes"))throw new AssertionError(method.getName());
                 calls.incrementAndGet();if(after!=null)after.run();return rows;
             });
 }
 private static List<RecuerdoEntity> fake(){
     List<RecuerdoEntity> rows=new ArrayList<>();
     for(int i=1;i<=30;i++){RecuerdoEntity r=new RecuerdoEntity();r.id=i;r.timestamp=1000+i;r.frase=i%2==0?"Biblioteca café libro":"Árbol ciencia azul";r.etiquetas=i%3==0?"[\"manifiesto\"]":"[\"memoria_manual\"]";r.binario="00100-"+i;r.intensidad=3;r.emocion="curiosidad";rows.add(r);}return rows;
 }
 @Test public void actualAndroidShadowOnlyReadsSyntheticSource()throws Exception{
     AtomicInteger calls=new AtomicInteger();
     CompactArchiveOwnerAudit.Result result=CompactArchiveOwnerAudit.run(source(fake(),calls,null),()->7L);
     assertEquals(2,calls.get());assertEquals(30,result.sampled);assertEquals(30,result.exact);assertTrue(result.allMatched());assertTrue(result.baselineBytes>0);assertTrue(result.tierBytes>0);
 }
 @Test public void deniedProofNeverReads()throws Exception{
     AtomicInteger calls=new AtomicInteger();
     try{CompactArchiveOwnerAudit.run(source(fake(),calls,null),()->0L);fail();}catch(IOException expected){}
     assertEquals(0,calls.get());
 }
 @Test public void revokedProofStopsBeforeSecondRead()throws Exception{
     AtomicInteger calls=new AtomicInteger();AtomicLong stamp=new AtomicLong(7);
     try{CompactArchiveOwnerAudit.run(source(fake(),calls,()->stamp.set(8)),stamp::get);fail();}catch(IOException expected){}
     assertEquals(1,calls.get());
 }
}
