package salve.core.salvente;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class SalventeAudit06DTest{
 private SalventeGenesisEngine engine(SalventeGenesisEngine.Generator g){return new SalventeGenesisEngine(g,SalventeGenesisEngine::newId,()->1);}
 private SalventeProfile profile(){return engine(null).propose(new SalventeGenesisEngine.Request("Aprender matemáticas","Iria"),Collections.emptyList(),0).profile;}
 @Test public void failedWriteLeavesHistoryUnchanged()throws Exception{
  SalventeConversation c=new SalventeConversation(profile(),new SalventeConversation.Memories(){
   public List<SalventeMind.Memory> recent(int max){return Collections.emptyList();}
   public void remember(String text){throw new IllegalStateException("synthetic write failure");}
  },p->"Respuesta de prueba","Persona");
  assertThrows(IllegalStateException.class,()->c.say("Pregunta de prueba"));assertTrue(c.turns().isEmpty());
 }
 @Test public void canceledGenerationCannotWrite()throws Exception{
  CountDownLatch started=new CountDownLatch(1),go=new CountDownLatch(1);java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger();
  SalventeConversation c=new SalventeConversation(profile(),new SalventeConversation.Memories(){
   public List<SalventeMind.Memory> recent(int max){return Collections.emptyList();}
   public void remember(String text){writes.incrementAndGet();}
  },p->{started.countDown();go.await();return "Respuesta de prueba";},"Persona");
  FutureTask<SalventeConversation.Reply> f=new FutureTask<>(()->c.say("Pregunta de prueba"));new Thread(f).start();
  try{assertTrue(started.await(2,TimeUnit.SECONDS));c.close();}finally{go.countDown();}
  assertThrows(ExecutionException.class,()->f.get(2,TimeUnit.SECONDS));assertEquals(0,writes.get());assertTrue(c.turns().isEmpty());
 }
 @Test public void priorDraftCannotBeApprovedDuringRegeneration()throws Exception{
  CountDownLatch started=new CountDownLatch(1),go=new CountDownLatch(1);java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
  List<SalventeProfile> saved=new ArrayList<>();
  SalventeGenesisSession session=new SalventeGenesisSession(engine(p->{if(calls.incrementAndGet()==2){started.countDown();go.await();}return "{}";}),new SalventeGenesisSession.Store(){
   public Collection<String> names(){return Collections.emptyList();}
   public SalventeProfile create(SalventeProfile approved){saved.add(approved);return approved;}
  });
  SalventeProfile first=session.propose("Estudiar matemáticas","Iria").profile;
  FutureTask<SalventeGenesisEngine.Draft> regeneration=new FutureTask<>(session::regenerate);new Thread(regeneration).start();
  try{assertTrue(started.await(2,TimeUnit.SECONDS));assertThrows(IllegalStateException.class,()->session.approve(first));assertTrue(saved.isEmpty());}finally{go.countDown();}
  SalventeProfile latest=regeneration.get(2,TimeUnit.SECONDS).profile;assertThrows(IllegalStateException.class,()->session.approve(first));assertEquals(latest.id,session.approve(latest).id);
 }
}
