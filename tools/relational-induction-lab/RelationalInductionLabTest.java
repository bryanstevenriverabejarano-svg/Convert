package salve.experimental.reasoning;
import java.util.*;
import java.io.*;
import java.nio.file.*;
public final class RelationalInductionLabTest {
 static int passed=0;
 static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static RelationalInductionLab.Graph g(String start,String[] edges,String... targets){List<RelationalInductionLab.Edge> xs=new ArrayList<>();for(String e:edges){String[] v=e.split(":");xs.add(new RelationalInductionLab.Edge(v[0],v[1],v[2]));}return new RelationalInductionLab.Graph(start,xs,Arrays.asList(targets));}
 static Map<String,String> map(){Map<String,String> m=new HashMap<>();m.put("r","u");m.put("s","v");return m;}
 static RelationalInductionLab.Result infer(List<RelationalInductionLab.Graph> d,RelationalInductionLab.Graph t){return RelationalInductionLab.infer(d,map(),t,4,4096);}
 static void guarded(){
  var d=g("a",new String[]{"a:r:b","a:s:b"},"b");
  var t=g("q",new String[]{"q:u:x","q:v:y"});eq(infer(Arrays.asList(d,d),t).reason,"hypothesis-disagreement");passed++;
  t=g("q",new String[]{"q:u:x","q:v:x"});var r=infer(Arrays.asList(d,d),t);eq(r.target,"x");eq(r.survivors,2);passed++;
  var contradiction=g("a",new String[]{"a:r:b","a:s:b"},"missing");eq(infer(Arrays.asList(d,contradiction),t).reason,"no-consistent-hypothesis");passed++;
  eq(RelationalInductionLab.infer(Arrays.asList(d),map(),t,4,2).reason,"budget");passed++;
  var bad=map();bad.put("s","u");eq(RelationalInductionLab.infer(Arrays.asList(d),bad,t,4,4096).reason,"invalid-schema");passed++;
  var cycle=g("a",new String[]{"a:r:b","b:r:a","a:s:b"},"b");var cyct=g("q",new String[]{"q:u:x","x:u:q","q:v:y"});eq(infer(Arrays.asList(cycle),cyct).reason,"hypothesis-disagreement");passed++;
  var invalid=g("q",new String[]{"q:unknown:x"});eq(infer(Arrays.asList(d),invalid).reason,"invalid-schema");passed++;
 }
 public static void main(String[] args)throws Exception{
  guarded();int n=0,positive=0;
  for(String line:Files.readAllLines(Paths.get(args[0]))){if(line.isEmpty())continue;String[] parts=line.split("\\|",-1);Map<String,String> mapping=new HashMap<>();for(String x:parts[0].split(",")){String[] y=x.split(":");mapping.put(y[0],y[1]);}List<RelationalInductionLab.Graph> demos=new ArrayList<>();for(int i=1;i<parts.length-2;i++)demos.add(parse(parts[i]));var test=parse(parts[parts.length-2]);String expected=parts[parts.length-1].isEmpty()?null:parts[parts.length-1];var result=RelationalInductionLab.infer(demos,mapping,test,4,4096);eq(result.target,expected);n++;if(expected!=null)positive++;}
  System.out.println("guarded="+passed+"; fixture="+n+"/"+n+"; unique="+positive+"; absent_or_ambiguous="+(n-positive));
 }
 static RelationalInductionLab.Graph parse(String part){String[] s=part.split(";",-1);return g(s[0],s[1].isEmpty()?new String[0]:s[1].split(","),s[2].isEmpty()?new String[0]:s[2].split(","));}
}