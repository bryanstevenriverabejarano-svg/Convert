package salve.experimental.reasoning;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public final class RelationalInductionDeviceTest {
 static RelationalInductionLab.Graph g(String start,String[] edges,String... targets){List<RelationalInductionLab.Edge> xs=new ArrayList<>();for(String e:edges){String[] v=e.split(":");xs.add(new RelationalInductionLab.Edge(v[0],v[1],v[2]));}return new RelationalInductionLab.Graph(start,xs,Arrays.asList(targets));}
 static RelationalInductionLab.Graph parse(String part){String[] s=part.split(";",-1);return g(s[0],s[1].isEmpty()?new String[0]:s[1].split(","),s[2].isEmpty()?new String[0]:s[2].split(","));}
 @Test public void actualAndroidFrozenFixturesExactAndMeasured()throws Exception{
  ArrayList<Long> ns=new ArrayList<>();int n=0,positive=0;
  try(BufferedReader br=new BufferedReader(new InputStreamReader(InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("relational_induction_fixture.txt"),java.nio.charset.StandardCharsets.UTF_8))){
   String line;while((line=br.readLine())!=null){if(line.isEmpty())continue;String[] parts=line.split("\\|",-1);Map<String,String> mapping=new HashMap<>();for(String x:parts[0].split(",")){String[] y=x.split(":");mapping.put(y[0],y[1]);}List<RelationalInductionLab.Graph> demos=new ArrayList<>();for(int i=1;i<parts.length-2;i++)demos.add(parse(parts[i]));var test=parse(parts[parts.length-2]);String expected=parts[parts.length-1].isEmpty()?null:parts[parts.length-1];long begin=System.nanoTime();var result=RelationalInductionLab.infer(demos,mapping,test,4,4096);ns.add(System.nanoTime()-begin);assertEquals("fixture "+n,expected,result.target);n++;if(expected!=null)positive++;}
  }
  assertEquals(512,n);assertEquals(176,positive);Collections.sort(ns);android.os.Bundle metrics=new android.os.Bundle();metrics.putString("induction_metrics","cases="+n+", unique="+positive+", p50_us="+ns.get(ns.size()/2)/1000+", p95_us="+ns.get((int)Math.ceil(ns.size()*.95)-1)/1000+", max_us="+ns.get(ns.size()-1)/1000);InstrumentationRegistry.getInstrumentation().sendStatus(0,metrics);
 }
 @Test public void disagreementAndOutOfBudgetFailClosed(){
  var d=g("a",new String[]{"a:r:b","a:s:b"},"b");var t=g("q",new String[]{"q:u:x","q:v:y"});Map<String,String> map=Map.of("r","u","s","v");assertEquals("hypothesis-disagreement",RelationalInductionLab.infer(List.of(d,d),map,t,4,4096).reason);assertEquals("budget",RelationalInductionLab.infer(List.of(d),map,t,4,2).reason);var consensus=g("q",new String[]{"q:u:x","q:v:x"});assertEquals("x",RelationalInductionLab.infer(List.of(d,d),map,consensus,4,4096).target);
 }
}