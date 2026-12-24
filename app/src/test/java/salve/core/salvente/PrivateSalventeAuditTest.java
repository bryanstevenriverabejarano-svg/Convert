package salve.core.salvente;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
public class PrivateSalventeAuditTest {
 static final class Store implements SalventeGenesisSession.Store {
  final List<SalventeProfile> saved=new ArrayList<>();
  Runnable onNames=()->{};
  public Collection<String> names(){onNames.run();return Collections.emptyList();}
  public SalventeProfile create(SalventeProfile approved){saved.add(approved);return approved;}
 }
 static SalventeGenesisSession session(Store store){
  return new SalventeGenesisSession(new SalventeGenesisEngine(null,SalventeGenesisEngine::newId,()->1L),store);
 }
 @Test public void exactDisplayedDraftRejectsRenamed(){
  Store store=new Store();SalventeGenesisSession s=session(store);
  SalventeProfile shown=s.propose("apoyo estudio","Nira").profile;
  assertTrue(s.rename("Mira").ok());
  try{s.approve(shown,()->true);fail();}catch(IllegalStateException expected){}
  assertTrue(store.saved.isEmpty());
 }
 @Test public void revokedDuringValidationDoesNotWrite(){
  Store store=new Store();SalventeGenesisSession s=session(store);
  SalventeProfile shown=s.propose("apoyo estudio","Nira").profile;
  AtomicBoolean allowed=new AtomicBoolean(true);store.onNames=()->allowed.set(false);
  try{s.approve(shown,allowed::get);fail();}catch(IllegalStateException expected){}
  assertTrue(store.saved.isEmpty());
 }
 @Test public void refreshedConversationDoesNotRecallForgottenRam(){
  Store store=new Store();SalventeProfile p=session(store).propose("apoyo estudio","Nira").profile;
  List<SalventeMind.Memory> rows=new ArrayList<>();List<String> prompts=new ArrayList<>();
  SalventeConversation.Memories memory=new SalventeConversation.Memories(){
   public List<SalventeMind.Memory> recent(int max){return new ArrayList<>(rows);}
   public void remember(String t){rows.add(new SalventeMind.Memory(1,t));}
  };
  SalventeGenesisEngine.Generator gen=prompt->{prompts.add(prompt);return "Entiendo tu mensaje.";};
  SalventeConversation old=new SalventeConversation(p,memory,gen,"Prueba");
  try{
   old.say("TOKEN_SINTETICO_472_a");old.close();rows.clear();
   SalventeConversation fresh=new SalventeConversation(p,memory,gen,"Prueba");fresh.say("hola otra vez");
   assertFalse(prompts.get(prompts.size()-1).contains("TOKEN_SINTETICO_472_a"));
   try{old.say("Viejo");fail();}catch(IllegalStateException expected){}
  }catch(Exception e){throw new AssertionError(e);}
 }
 @Test public void revokedAfterRecallNeverInvokesModel()throws Exception{
  Store store=new Store();SalventeProfile p=session(store).propose("apoyo estudio","Nira").profile;
  AtomicBoolean active=new AtomicBoolean(true);AtomicBoolean invoked=new AtomicBoolean(false);
  SalventeConversation c=new SalventeConversation(p,new SalventeConversation.Memories(){
   public boolean active(){return active.get();}
   public List<SalventeMind.Memory> recent(int max){active.set(false);return Collections.emptyList();}
   public void remember(String t){fail("No persistir");}
  },prompt->{invoked.set(true);return "respuesta";},"Prueba");
  try{c.say("hola");fail();}catch(IllegalStateException expected){}
  assertFalse(invoked.get());
 }
}
