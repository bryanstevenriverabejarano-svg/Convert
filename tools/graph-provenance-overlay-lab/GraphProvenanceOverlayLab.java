package salve.experimental.reasoning;
import java.util.*;
import java.util.function.LongSupplier;

/** Test-only, transient view. Existing graph is never modified, and provenance is supplied by trusted controller. */
public final class GraphProvenanceOverlayLab {
 public enum Kind { OBSERVATION,ATTRIBUTION,FICTION,PLAN,HISTORICAL,UNKNOWN }
 public enum Status { CONFIRMED,UNVERIFIED,CONFLICT,STALE }
 public static final class Edge {
  public final long id,from,to,revision;public final String type,digest;
  public Edge(long id,long from,long to,String type,long revision,String digest){this.id=id;this.from=from;this.to=to;this.type=Objects.requireNonNull(type);this.revision=revision;this.digest=Objects.requireNonNull(digest);}
  boolean same(Edge other){return other!=null&&id==other.id&&from==other.from&&to==other.to&&revision==other.revision&&type.equals(other.type)&&digest.equals(other.digest);}
 }
 public static final class Proof {
  public final Edge edge;public final String sourceId;public final long sourceRevision,ownerStamp; public final Kind kind;public final boolean independentlyVerified;
  public Proof(Edge edge,String sourceId,long sourceRevision,long stamp,Kind kind,boolean verified){this.edge=Objects.requireNonNull(edge);this.sourceId=Objects.requireNonNull(sourceId);this.sourceRevision=sourceRevision;ownerStamp=stamp;this.kind=Objects.requireNonNull(kind);independentlyVerified=verified;}
 }
 public interface Controller {Proof verify(String sourceId,long sourceRevision,long ownerStamp);}
 public static final class Assessment {public final Edge edge;public final Status status;Assessment(Edge e,Status s){edge=e;status=s;}}
 private GraphProvenanceOverlayLab(){}
 private static void guard(LongSupplier owner,long stamp){if(owner==null||stamp<=0||owner.getAsLong()!=stamp)throw new IllegalStateException("session revoked");}
 private static boolean valid(Edge e){return e!=null&&e.id>0&&e.from>0&&e.to>0&&e.revision>0&&!e.type.isEmpty()&&e.type.length()<=128&&e.digest.matches("[0-9a-f]{64}");}
 public static List<Assessment> assess(List<Edge> all,List<Proof> proposals,Controller controller,LongSupplier session,long stamp){
  guard(session,stamp);if(controller==null||all==null||proposals==null||all.size()>4096||proposals.size()>8192)throw new IllegalArgumentException("scope");
  Map<Long,List<Proof>> by=new HashMap<>();for(Proof p:proposals){if(p!=null&&p.ownerStamp==stamp&&p.sourceRevision>0&&!p.sourceId.isEmpty()&&p.sourceId.length()<=128&&valid(p.edge))by.computeIfAbsent(p.edge.id,x->new ArrayList<>()).add(p);}
  List<Assessment> output=new ArrayList<>();Set<Long> seen=new HashSet<>();
  for(Edge e:all){guard(session,stamp);if(!valid(e)||!seen.add(e.id))throw new IllegalArgumentException("invalid graph");boolean found=false,stale=false;

   for(Proof p:by.getOrDefault(e.id,Collections.emptyList())){
    guard(session,stamp);if(!e.same(p.edge)){stale=true;continue;}
    Proof v=controller.verify(p.sourceId,p.sourceRevision,stamp);guard(session,stamp);
    if(v==null||v.ownerStamp!=stamp||!p.sourceId.equals(v.sourceId)||p.sourceRevision!=v.sourceRevision||!v.edge.same(e)){stale=true;continue;}
    if(v.kind==Kind.OBSERVATION&&v.independentlyVerified){found=true;}else if(v.kind==Kind.HISTORICAL||v.kind==Kind.UNKNOWN){stale=true;}
    // Fiction/plan/attribution does not contradict a confirmed observation on its own.
   }
   // Two different confirmed current targets for a functional role need explicit caller semantics.
   output.add(new Assessment(e,found?Status.CONFIRMED:stale?Status.STALE:Status.UNVERIFIED));
  }
  guard(session,stamp);return Collections.unmodifiableList(output);
 }
 /** For a role explicitly declared functional by the experiment, contradictory verified targets stay visible and are marked. */
 public static List<Assessment> markFunctionalConflicts(List<Assessment> input,Set<String> functionalRelations,LongSupplier session,long stamp){
  guard(session,stamp);if(input==null||functionalRelations==null||input.size()>4096||functionalRelations.size()>128)throw new IllegalArgumentException("scope");
  Map<Long,Map<String,Set<Long>>> seen=new HashMap<>();for(Assessment a:input){guard(session,stamp);if(a.status==Status.CONFIRMED&&functionalRelations.contains(a.edge.type))seen.computeIfAbsent(a.edge.from,x->new HashMap<>()).computeIfAbsent(a.edge.type,x->new HashSet<>()).add(a.edge.to);}
  List<Assessment> out=new ArrayList<>();for(Assessment a:input){guard(session,stamp);Set<Long> targets=seen.getOrDefault(a.edge.from,Collections.emptyMap()).getOrDefault(a.edge.type,Collections.emptySet());out.add(a.status==Status.CONFIRMED&&targets.size()>1?new Assessment(a.edge,Status.CONFLICT):a);}
  guard(session,stamp);return Collections.unmodifiableList(out);
 }
}