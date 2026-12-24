package salve.core.reading;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.conversation.ChatMessage;
import salve.core.mind.SelfModelJournal;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.file.Files;
import java.io.File;
import java.io.IOException;

public class ReadingAudit06CTest {
 static final class Store implements SelfModelJournal.Store {
     String raw; boolean fail; int writes;
     @Override public String read(){return raw;}
     @Override public void write(String next)throws IOException{writes++;if(fail)throw new IOException("synthetic");raw=next;}
 }
 @Test public void writeFailureDoesNotPublishOrLosePreviousWorks() {
     Store store=new Store();StoryShelf shelf=new StoryShelf(store,()->1L);
     StoryShelf.Story first=shelf.addTold("Primera","Texto","a.txt"); assertNotNull(first);
     store.fail=true;
     assertNull(shelf.addTold("Otra","Resumen","b.txt"));assertFalse(shelf.rename(first,"Cambio"));
     assertEquals("Primera",shelf.all().get(0).title);
     assertEquals("Primera",new StoryShelf(store,()->2L).all().get(0).title);
 }
 @Test public void corruptionIsNotEmptyAndNeverOverwritten() {
     Store store=new Store();store.raw="{mal";
     StoryShelf shelf=new StoryShelf(store,()->1L);
     assertFalse(shelf.available());assertNull(shelf.addTold("Uno","texto","a.txt"));
     assertEquals(0,store.writes);assertEquals("{mal",store.raw);
 }
 @Test public void cancelAndDuplicateTitlesPreserveWorkIdentity() {
     Store store=new Store();StoryShelf shelf=new StoryShelf(store,()->1L);
     assertNull(shelf.addTold("A","Texto","a.txt",()->false));
     assertEquals(0,store.writes);
     StoryShelf.Story one=shelf.addTold("Igual","Uno","a.txt");
     StoryShelf.Story two=shelf.addTold("igual","Dos","b.txt");
     assertNotEquals(one.id,two.id);assertEquals(2,shelf.all().size());
     assertTrue(shelf.ambiguous("igual"));assertNull(shelf.find("igual"));
     assertEquals("a.txt",shelf.byId(one.id).file);
     one.title="Alterado fuera del catálogo";assertEquals("Igual",shelf.byId(one.id).title);
     assertFalse(shelf.rename(one,"igual"));
     assertNull(shelf.find("gua")); // no subcadena
 }
 @Test public void archiveRejectsOversizeAndRevokedWritesAndNeverCollides()throws Exception{
     File root=Files.createTempDirectory("salve-reading-test").toFile();
     try{
         assertNull(DocumentArchive.write(root,"abc",()->false));
         assertNull(DocumentArchive.write(root,"a".repeat(DocumentReading.MAX_DOCUMENT_BYTES+1),()->true));
         String a=DocumentArchive.write(root,"texto",()->true),b=DocumentArchive.write(root,"texto",()->true);
         assertNotNull(a);assertNotNull(b);assertNotEquals(a,b);assertEquals("texto",DocumentArchive.read(root,a));
         assertNull(DocumentArchive.read(root,"../a.txt"));
     }finally{for(File f:root.listFiles())f.delete();root.delete();}
 }
 @Test public void emptyAndMalformedAnalysisCannotBecomeKnowledge() {
     DocumentReading.Plan plan=DocumentReading.plan("Un texto de prueba");
     for(String input:Arrays.asList("{}","{\"resumen\":true}","{\"resumen\":\" \"}","no es JSON","prefijo {\"resumen\":\"aparente\"}")){
         DocumentReading.Analysis a=DocumentReading.parse(DocumentReading.Mode.LEARN,input,"Documento");a.attachCoverage(plan,plan.positions);
         assertFalse(a.canArchiveKnowledge());
         assertFalse(a.spoken(false,false).contains("Lo he guardado en mis recuerdos"));
     }
 }
 @Test public void sampleRetainsOriginalPositionsAndSourceInsteadOfClaimingAllRead(){
     StringBuilder b=new StringBuilder();for(int i=0;i<60;i++)b.append("Parte "+i+" "+("a".repeat(700))+".\n\n");
     DocumentReading.Plan plan=DocumentReading.plan(b.toString());
     assertTrue(plan.sampled());assertEquals(Integer.valueOf(1),plan.positions.get(0));
     assertEquals(Integer.valueOf(plan.total),plan.positions.get(plan.positions.size()-1));
     DocumentReading.Analysis a=DocumentReading.parse(DocumentReading.Mode.LEARN,"{\"resumen\":\"Resumen\"}","Documento");
     a.attachCoverage(plan,plan.positions);assertEquals(DocumentReading.Status.PARTIAL,a.status());
     assertFalse(a.canArchiveKnowledge());assertTrue(a.coverage().contains(plan.sourceSha256));
     assertTrue(a.memoryText("hoy").contains("extracto literal normalizado"));
 }
 @Test public void opinionOnlyCannotArchiveEvenWhenCallerPassesSaveFlag(){
     DocumentReading.Plan plan=DocumentReading.plan("Texto de prueba");
     DocumentReading.Analysis a=DocumentReading.parse(DocumentReading.Mode.OPINION,"{\"resumen\":\"Resumen\",\"opinion\":\"Hipótesis\"}","Documento");
     a.attachCoverage(plan,plan.positions);
     assertFalse(a.canArchiveKnowledge());assertTrue(a.spoken(true,false).contains("No lo he guardado"));
     assertNull(new StoryShelf(new Store(),()->1L).add(a,"doc.txt"));
 }
 @Test public void typedStoryIgnoresTechnicalExplanationAndNegatedRequests() {
     String technical="Explicación técnica ".repeat(45);
     List<ChatMessage> chat=Arrays.asList(new ChatMessage(ChatMessage.Role.USER,"Explica mi historia clínica",1),
             new ChatMessage(ChatMessage.Role.ASSISTANT,technical,2));
     assertNull(ToldStory.last(chat));
     assertNull(ToldStory.completed("Explica mi historia clínica",technical,chat,1));
     assertNull(ToldStory.completed("No me cuentes un cuento",technical,chat,1));
     assertNull(ToldStory.completed("Cuéntame un cuento",technical,chat,-1));
     ToldStory.Generated generated=ToldStory.completed("Cuéntame un cuento de un dragón",ToldStoryTest.STORY,chat,4);
     assertNotNull(generated);assertEquals(4L,generated.generation);
 }
}
