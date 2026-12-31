package salve.core.schema;

import java.util.*;

/** Experimental bounded relational rule induction from independently supplied examples.
 * Relation keys must already be mapped by a trusted caller. A derived path is an
 * analogical proposal with exact edge IDs, not proof of an open-world fact. */
public final class RelationalSkillLab {
 public static final class Edge {
  public final String id,from,relation,to;
  public Edge(String id,String from,String relation,String to){
   if(!valid(id)||!valid(from)||!valid(relation)||!valid(to)||from.equals(to))throw new IllegalArgumentException();
   this.id=id;this.from=from;this.relation=relation;this.to=to;
  }
 }
 public static final class Example {
  public final List<Edge> edges;public final String start,target;
  public Example(List<Edge> edges,String start,String target){
   if(edges==null||edges.isEmpty()||edges.size()>64||!valid(start)||!valid(target)||start.equals(target))throw new IllegalArgumentException();
   this.edges=Collections.unmodifiableList(new ArrayList<>(edges));this.start=start;this.target=target;
  }
 }
 private static final class Step {
  final String relation;final boolean forward;
  Step(String relation,boolean forward){this.relation=relation;this.forward=forward;}
  @Override public boolean equals(Object other){if(!(other instanceof Step))return false;Step s=(Step)other;return forward==s.forward&&relation.equals(s.relation);}
  @Override public int hashCode(){return Objects.hash(relation,forward);}
 }
 public static final class Rule {
  private final List<Step> steps;
  private Rule(List<Step> steps){this.steps=Collections.unmodifiableList(new ArrayList<>(steps));}
  public int length(){return steps.size();}
  public List<String> describe(){List<String> out=new ArrayList<>();for(Step s:steps)out.add((s.forward?"forward:":"reverse:")+s.relation);return Collections.unmodifiableList(out);}
 }
 public static final class Proposal {
  public final String target;public final List<String> evidenceEdgeIds;public final boolean factVerified=false;
  Proposal(String target,List<String> evidence){this.target=target;this.evidenceEdgeIds=Collections.unmodifiableList(new ArrayList<>(evidence));}
 }
 private static final int MAX_EXPANDED=2048,MAX_DEPTH=3,MAX_EXAMPLES=12;
 private static boolean valid(String s){return s!=null&&!s.isEmpty()&&s.length()<=128;}
 private static final class Move {final Step step;final String next,id;Move(Step step,String next,String id){this.step=step;this.next=next;this.id=id;}}
 private static final class Index {
  final Map<String,List<Move>> adjacency=new HashMap<>();
  Index(List<Edge> edges){
   if(edges==null||edges.size()>64)throw new IllegalArgumentException();Set<String> ids=new HashSet<>();
   for(Edge e:edges){if(e==null||!ids.add(e.id))throw new IllegalArgumentException();
    adjacency.computeIfAbsent(e.from,k->new ArrayList<>()).add(new Move(new Step(e.relation,true),e.to,e.id));
    adjacency.computeIfAbsent(e.to,k->new ArrayList<>()).add(new Move(new Step(e.relation,false),e.from,e.id));
   }
  }
 }
 private static final class Work {
  final Map<List<Step>,Map<String,List<String>>> paths=new HashMap<>();int expanded;
  void visit(Index idx,String node,List<Step> rule,List<String> proof,Set<String> visited){
   if(rule.size()>=MAX_DEPTH)return;
   for(Move m:idx.adjacency.getOrDefault(node,Collections.emptyList())){
    if(visited.contains(m.next))continue;if(++expanded>MAX_EXPANDED)throw new IllegalStateException("Bounded graph search exhausted");
    List<Step> next=new ArrayList<>(rule);next.add(m.step);List<String> witness=new ArrayList<>(proof);witness.add(m.id);
    paths.computeIfAbsent(next,k->new HashMap<>()).putIfAbsent(m.next,witness);
    Set<String> seen=new HashSet<>(visited);seen.add(m.next);visit(idx,m.next,next,witness,seen);
   }
  }
 }
 private static Work paths(List<Edge> edges,String start){
  Work w=new Work();w.visit(new Index(edges),start,Collections.emptyList(),Collections.emptyList(),Collections.singleton(start));return w;
 }
 /** Learn only the unique shortest rule that yields exactly the target in each demonstration. */
 public static Optional<Rule> learn(List<Example> examples){
  if(examples==null||examples.size()<3||examples.size()>MAX_EXAMPLES)return Optional.empty();
  try{
   Set<String> independent=new HashSet<>();Set<List<Step>> viable=null;
   for(Example e:examples){
    if(e==null||!independent.add(e.start))return Optional.empty();
    Set<List<Step>> matching=new HashSet<>();
    for(Map.Entry<List<Step>,Map<String,List<String>>> p:paths(e.edges,e.start).paths.entrySet())
     if(p.getValue().size()==1&&p.getValue().containsKey(e.target))matching.add(p.getKey());
    if(viable==null)viable=matching;else viable.retainAll(matching);
    if(viable.isEmpty())return Optional.empty();
   }
   int min=viable.stream().mapToInt(List::size).min().orElse(0);List<List<Step>> shortest=new ArrayList<>();
   for(List<Step> r:viable)if(r.size()==min)shortest.add(r);
   return shortest.size()==1?Optional.of(new Rule(shortest.get(0))):Optional.empty();
  }catch(RuntimeException invalid){return Optional.empty();}
 }
 public static Optional<Proposal> apply(Rule rule,List<Edge> edges,String start){
  if(rule==null||!valid(start))return Optional.empty();
  try{
   Map<String,List<String>> matches=paths(edges,start).paths.get(rule.steps);
   if(matches==null||matches.size()!=1)return Optional.empty();
   Map.Entry<String,List<String>> e=matches.entrySet().iterator().next();return Optional.of(new Proposal(e.getKey(),e.getValue()));
  }catch(RuntimeException invalid){return Optional.empty();}
 }
 private RelationalSkillLab(){}
}
