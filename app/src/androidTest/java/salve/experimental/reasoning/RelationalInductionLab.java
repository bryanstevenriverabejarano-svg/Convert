package salve.experimental.reasoning;
import java.util.*;

/** Offline laboratory hypothesis enumeration. Neither a runtime tool nor a permission grant. */
public final class RelationalInductionLab {
  public static final class Edge {
    final String from,label,to;
    public Edge(String from,String label,String to){this.from=Objects.requireNonNull(from);this.label=Objects.requireNonNull(label);this.to=Objects.requireNonNull(to);}
  }
  public static final class Graph {
    final String start;final List<Edge> edges;final Set<String> targets;
    public Graph(String start,List<Edge> edges,Collection<String> targets){this.start=Objects.requireNonNull(start);this.edges=Collections.unmodifiableList(new ArrayList<>(edges));this.targets=Collections.unmodifiableSet(new HashSet<>(targets));}
  }
  public static final class Result {
    public final String target,reason;public final int survivors,attempted;
    Result(String target,String reason,int survivors,int attempted){this.target=target;this.reason=reason;this.survivors=survivors;this.attempted=attempted;}
  }
  private static final int MAX_EDGES=512,MAX_DEMOS=8,MAX_LABELS=8,MAX_LENGTH=4,MAX_BUDGET=4096;
  private RelationalInductionLab(){}
  static Set<String> follow(Graph g,List<String> seq){Set<String> cur=new HashSet<>();cur.add(g.start);for(String label:seq){Set<String> next=new HashSet<>();for(Edge e:g.edges)if(e.label.equals(label)&&cur.contains(e.from))next.add(e.to);cur=next;if(cur.isEmpty())break;}return cur;}
  static boolean validGraph(Graph g,Set<String> labels){if(g==null||g.edges.size()>MAX_EDGES||g.start.isEmpty()||g.start.length()>128||g.targets.size()>MAX_EDGES)return false;for(Edge e:g.edges)if(e==null||e.from.length()>128||e.to.length()>128||e.from.isEmpty()||e.to.isEmpty()||!labels.contains(e.label))return false;for(String target:g.targets)if(target==null||target.length()>128||target.isEmpty())return false;return true;}
  public static Result infer(List<Graph> demos,Map<String,String> rename,Graph test,int maxLength,int budget){
    if(rename==null||rename.isEmpty()||rename.size()>MAX_LABELS||demos==null||demos.isEmpty()||demos.size()>MAX_DEMOS||maxLength<1||maxLength>MAX_LENGTH||budget<1||budget>MAX_BUDGET)return new Result(null,"invalid-schema",0,0);
    Set<String> mapped=new HashSet<>(rename.values());if(mapped.size()!=rename.size())return new Result(null,"invalid-schema",0,0);
    for(Map.Entry<String,String> e:rename.entrySet())if(e.getKey()==null||e.getValue()==null||e.getKey().isEmpty()||e.getValue().isEmpty()||e.getKey().length()>128||e.getValue().length()>128)return new Result(null,"invalid-schema",0,0);
    for(Graph g:demos)if(!validGraph(g,rename.keySet()))return new Result(null,"invalid-schema",0,0);
    if(!validGraph(test,mapped))return new Result(null,"invalid-schema",0,0);
    long required=0,term=1;for(int k=1;k<=maxLength;k++){term*=rename.size();required+=term;}if(required>budget)return new Result(null,"budget",0,0);
    List<String> labels=new ArrayList<>(rename.keySet());Collections.sort(labels);
    List<List<String>> survivors=new ArrayList<>();int[] attempted={0};
    for(int k=1;k<=maxLength;k++)enumerate(labels,k,new ArrayList<>(),demos,survivors,attempted);
    if(survivors.isEmpty())return new Result(null,"no-consistent-hypothesis",0,attempted[0]);
    Set<String> consensus=null;
    for(List<String> seq:survivors){List<String> mappedSeq=new ArrayList<>();for(String r:seq)mappedSeq.add(rename.get(r));Set<String> targets=follow(test,mappedSeq);if(consensus==null)consensus=targets;else if(!consensus.equals(targets))return new Result(null,"hypothesis-disagreement",survivors.size(),attempted[0]);}
    if(consensus==null||consensus.size()!=1)return new Result(null,"ambiguous-or-absent-target",survivors.size(),attempted[0]);
    return new Result(consensus.iterator().next(),"consensus",survivors.size(),attempted[0]);
  }
  static void enumerate(List<String> labels,int remaining,List<String> seq,List<Graph> demos,List<List<String>> out,int[] attempted){
    if(remaining==0){attempted[0]++;for(Graph demo:demos)if(!follow(demo,seq).equals(demo.targets))return;out.add(new ArrayList<>(seq));return;}
    for(String label:labels){seq.add(label);enumerate(labels,remaining-1,seq,demos,out,attempted);seq.remove(seq.size()-1);}
  }
}