package salve.experimental.reasoning;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static salve.experimental.reasoning.GraphProvenanceOverlayLab.*;
public final class GraphProvenanceOverlayLabTest {
 static int passed=0;
 static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static String digest(char x){char[] a=new char[64];Arrays.fill(a,x);return new String(a);}
 static Edge edge(long id,long to,long revision){return new Edge(id,100,to,"position",revision,digest('a'));}
 static Proof proof(Edge e,String id,Kind k,boolean verified){return new Proof(e,id,1,77,k,verified);}
 static List<Assessment> assess(List<Edge> all,List<Proof> proposed,Map<String,Proof> truth){return GraphProvenanceOverlayLab.assess(all,proposed,(id,rev,stamp)->truth.get(id),()->77,77);}
 public static void main(String[] args){
  Edge e=edge(1,1,1),other=edge(2,2,1);Proof verified=proof(e,"real",Kind.OBSERVATION,true),fiction=proof(other,"story",Kind.FICTION,false);
  var results=assess(List.of(e,other),List.of(verified,fiction),Map.of("real",verified,"story",fiction));eq(results.size(),2);eq(results.get(0).status,Status.CONFIRMED);eq(results.get(1).status,Status.UNVERIFIED);passed++;
  var fake=proof(other,"story",Kind.OBSERVATION,true);eq(assess(List.of(other),List.of(fake),Map.of("story",fiction)).get(0).status,Status.UNVERIFIED);passed++;
  eq(assess(List.of(edge(1,1,2)),List.of(verified),Map.of("real",verified)).get(0).status,Status.STALE);passed++;
  eq(assess(List.of(e),List.of(verified),Map.of()).get(0).status,Status.STALE);passed++;
  eq(assess(List.of(e),List.of(),Map.of()).get(0).status,Status.UNVERIFIED);passed++;
  Proof verified2=proof(other,"second",Kind.OBSERVATION,true);results=assess(List.of(e,other),List.of(verified,verified2),Map.of("real",verified,"second",verified2));var marked=markFunctionalConflicts(results,Set.of("position"),()->77,77);eq(marked.get(0).status,Status.CONFLICT);eq(marked.get(1).status,Status.CONFLICT);eq(results.get(0).status,Status.CONFIRMED);passed++;
  eq(markFunctionalConflicts(results,Set.of(),()->77,77).get(0).status,Status.CONFIRMED);passed++;
  AtomicLong stamp=new AtomicLong(77);try{GraphProvenanceOverlayLab.assess(List.of(e),List.of(verified),(id,r,s)->{stamp.set(0);return verified;},stamp::get,77);throw new AssertionError();}catch(IllegalStateException expected){passed++;}
  Random rng=new Random(731);for(int i=1;i<=1000;i++){Edge x=edge(i,i+1,1);Proof p=proof(x,"id"+i,Kind.OBSERVATION,true);boolean valid=rng.nextBoolean();Proof v=valid?p:proof(x,"id"+i,Kind.ATTRIBUTION,false);eq(assess(List.of(x),List.of(p),Map.of(v.sourceId,v)).get(0).status,valid?Status.CONFIRMED:Status.UNVERIFIED);}passed++;
  System.out.println("guarded="+passed+"/9; randomized=1000; no original graph writes");
 }
}