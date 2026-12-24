package salve.core.vida;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
public class VidaAudit06DTest {
 private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-21T08:00:00Z"),ZoneOffset.UTC);
 private static final LocalDate MON=LocalDate.parse("2026-12-21");
 static final class Cloud implements VidaService.Cloud{
  String remote;boolean down,failPush;
  public String fetch()throws IOException{if(down)throw new IOException("offline");return remote;}
  public void push(String content){if(!failPush)remote=content;}
  public boolean pushVerified(String content){push(content);return !failPush;}
 }
 private File path()throws IOException{return Files.createTempDirectory("vida-06d").resolve("vida.tsv").toFile();}
 @Test public void clearOfflineSurvivesRestartAndOldRemote()throws Exception{
  Cloud cloud=new Cloud();File f=path();VidaService svc=new VidaService(f,CLOCK,cloud);
  svc.respond("cambia la comida del martes por Plato A");String old=cloud.remote;assertEquals(1,VidaLog.parse(old).plan.size());
  cloud.down=true;assertTrue(svc.respond("borra mis datos de vida").contains("pendiente"));assertTrue(new VidaStore(f).load().isEmpty());
  cloud.down=false;VidaService reopened=new VidaService(f,CLOCK,cloud);
  assertTrue(reopened.respond("recupera vida de la nube").contains("verificada"));assertTrue(reopened.read().plan.isEmpty());
  cloud.remote=old;assertTrue(reopened.read().plan.isEmpty());
 }
 @Test public void individualDeletionDominatesOldSnapshot()throws Exception{
  Cloud cloud=new Cloud();File f=path();VidaService svc=new VidaService(f,CLOCK,cloud);
  svc.respond("cambia la comida del martes por Plato A");svc.respond("cambia la cena del martes por Plato B");
  String old=cloud.remote;cloud.down=true;svc.update(l->VidaPlanner.setPlanned(l,2,"comida",""));
  cloud.down=false;cloud.remote=old;VidaLog restored=new VidaService(f,CLOCK,cloud).read();
  assertNull(VidaPlanner.planned(restored,2,"comida"));assertEquals("Plato B",VidaPlanner.planned(restored,2,"cena"));
 }
 @Test public void futureFormatPreserved()throws Exception{
  File f=path();String original="vida\t999\nX\tdata\n";Files.write(f.toPath(),original.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  assertTrue(new VidaService(f,CLOCK).respond("borra mis datos de vida").contains("conservado"));
  assertEquals(original,new String(Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));assertThrows(IOException.class,()->new VidaStore(f).save(new VidaLog()));
  assertThrows(IllegalArgumentException.class,()->VidaLog.parse("vida\t1\nX\tdata\n"));
 }
 @Test public void failedUploadNotConfirmed()throws Exception{
  Cloud cloud=new Cloud();VidaService svc=new VidaService(path(),CLOCK,cloud);svc.respond("cambia la comida del martes por Plato A");cloud.failPush=true;
  String reply=svc.respond("borra mis datos de vida");assertTrue(reply.contains("pendiente"));assertFalse(reply.contains("verificado"));
 }
 @Test public void invalidHevyRejected(){
  HevyCsvImporter.Result r=HevyCsvImporter.parse("exercise_title,start_time,weight_kg,reps\nPrueba,2026-12-20,NaN,-2\nPrueba,2026-12-20,12,8\nPrueba,2026-12-20,Infinity,5");
  assertEquals(1,r.sets.size());assertEquals(2,r.skipped);assertEquals(96,r.sets.get(0).volume(),0);
 }
 @Test public void repeatedExerciseKeysDifferent(){
  GymTracker.LiveExercise ex=new GymTracker.LiveExercise("Prueba");GymTracker.LiveSet set=new GymTracker.LiveSet();set.done=true;set.kg=10d;set.reps=5;ex.sets.add(set);
  List<VidaLog.GymSet> a=GymTracker.toSets(MON.toString(),"stamp","Rutina",Arrays.asList(ex,ex));assertEquals(2,a.size());assertNotEquals(a.get(0).key,a.get(1).key);
 }
 @Test public void chatAndReminderUseMovedOccurrence(){
  VidaLog.Block original=new VidaLog.Block("Actividad prueba",1,"10:00",60);
  VidaLog log=new VidaLog().withBlocks(Collections.singletonList(original));VidaLog changed=VidaPlanner.moveOccurrence(log,original,MON,MON.plusDays(1),"11:00");
  assertFalse(new VidaConversation(CLOCK).handle("que tengo hoy",changed).reply.contains("Actividad prueba"));
  assertEquals(MON.plusDays(1).atTime(10,50),VidaCoach.nextReminder(changed,MON.atTime(8,0),null,10).at);
  assertEquals(1,VidaPlanner.blocksOn(changed,MON.plusWeeks(1)).size());
 }
 @Test public void correctionWithdrawsDerivedCheckNotManual(){
  VidaLog h=new VidaLog().withHabits(Collections.singletonList(new VidaLog.Habit("sueno","Dormir",7)));
  VidaLog full=VidaPlanner.logSleep(h,MON,"23:00","07:00");assertTrue(VidaPlanner.checked(full,"sueno",MON));
  assertFalse(VidaPlanner.checked(VidaPlanner.logSleep(full,MON,"03:00","07:00"),"sueno",MON));
  assertTrue(VidaPlanner.checked(VidaPlanner.logSleep(VidaPlanner.toggle(full,"sueno",MON),MON,"03:00","07:00"),"sueno",MON));
 }
 @Test public void shoppingAggregatesConfirmedIngredients(){
  VidaLog log=new VidaLog().withPlan(Arrays.asList(new VidaLog.PlannedMeal(1,"comida","Plato A"),new VidaLog.PlannedMeal(2,"comida","Plato B"),new VidaLog.PlannedMeal(3,"comida","Plato C")));
  List<String> list=VidaShopping.calculate(log,"Plato A | arroz | 100 | g\nPlato B | arroz | 0.2 | kg","arroz | 50 | g");
  assertTrue(list.get(0).contains("250 g"));assertEquals("Plato C (cantidades sin confirmar)",list.get(1));
 }
}
