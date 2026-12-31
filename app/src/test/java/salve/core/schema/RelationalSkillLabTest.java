package salve.core.schema;
import org.junit.Test;
import static org.junit.Assert.*;
import static salve.core.schema.RelationalSkillLab.*;
import java.util.*;
public class RelationalSkillLabTest {
 static Edge e(String id,String a,String r,String b){return new Edge(id,a,r,b);}
 static Example demo(String n){return new Example(Arrays.asList(e("1",n+"a","supports",n+"b"),e("2",n+"c","contains",n+"b"),e("3",n+"a","supports",n+"d"),e("4",n+"d","noise",n+"e")),n+"a",n+"c");}
 static Rule rule(){return learn(Arrays.asList(demo("x"),demo("y"),demo("z"))).get();}
 @Test public void learnedDirectionTransfersToRenamedEntities(){
  Rule rule=rule();assertEquals(Arrays.asList("forward:supports","reverse:contains"),rule.describe());
  Example x=demo("new");Proposal p=apply(rule,x.edges,x.start).get();
  assertEquals(x.target,p.target);assertEquals(Arrays.asList("1","2"),p.evidenceEdgeIds);assertFalse(p.factVerified);
 }
 @Test public void missingAndWrongDirectionAbstain(){
  assertFalse(apply(rule(),Arrays.asList(e("1","a","supports","b")),"a").isPresent());
  assertFalse(apply(rule(),Arrays.asList(e("1","a","supports","b"),e("2","b","contains","c")),"a").isPresent());
 }
 @Test public void multipleTargetsAreNotGuessed(){
  List<Edge> edges=new ArrayList<>(demo("n").edges);edges.add(e("5","nd","contains","nf")); // direction wrong; no extra target
  assertTrue(apply(rule(),edges,"na").isPresent());
  edges.add(e("6","ng","contains","nd"));assertFalse(apply(rule(),edges,"na").isPresent());
 }
 @Test public void ambiguousDemonstrationsAreNotCertified(){
  List<Example> examples=new ArrayList<>();
  for(String n:Arrays.asList("a","b","c")){
   examples.add(new Example(Arrays.asList(e("1",n+"0","r",n+"1"),e("2",n+"1","s",n+"2"),e("3",n+"0","x",n+"3"),e("4",n+"3","y",n+"2")),n+"0",n+"2"));
  }
  assertFalse(learn(examples).isPresent());
 }
 @Test public void repeatedExampleCannotInflateLearning(){
  Example ex=demo("x");assertFalse(learn(Arrays.asList(ex,ex,ex)).isPresent());
 }
 @Test public void untrustedDuplicateEdgeIdsAndOversizeReject(){
  assertFalse(apply(rule(),Arrays.asList(e("1","a","supports","b"),e("1","c","contains","b")),"a").isPresent());
  List<Edge> huge=new ArrayList<>();for(int i=0;i<65;i++)huge.add(e("e"+i,"s","r","t"+i));assertFalse(apply(rule(),huge,"s").isPresent());
 }
 @Test public void randomizedNamesAndNoise(){
  Random random=new Random(7319);Rule r=rule();
  for(int i=0;i<120;i++){
   Example ex=demo("x"+random.nextInt(10000000)+"_");List<Edge> edges=new ArrayList<>(ex.edges);Collections.shuffle(edges,random);
   if(i%3==0)assertEquals(ex.target,apply(r,edges,ex.start).get().target);
   else if(i%3==1){edges.removeIf(e->e.id.equals("2"));assertFalse(apply(r,edges,ex.start).isPresent());}
   else{edges.add(e("5",ex.start+"other","contains",ex.start.substring(0,ex.start.length()-1)+"b"));assertFalse(apply(r,edges,ex.start).isPresent());}
  }
 }
}
