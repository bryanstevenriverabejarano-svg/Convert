package salve.core.evaluation;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class EmbeddingRetrievalBenchmarkTest {
 @Test public void ggufCommandsAreExactAndSeparate(){
   assertTrue(EmbeddingRetrievalBenchmark.isGgufCommand("Comparar embeddings GGUF"));
   assertTrue(EmbeddingRetrievalBenchmark.isGgufProfileCommand("Comparar embeddings GGUF perfil"));
   assertFalse(EmbeddingRetrievalBenchmark.isGgufCommand("Comparar embeddings GGUF perfil"));
   assertFalse(EmbeddingRetrievalBenchmark.isGgufProfileCommand("Comparar embeddings Qualcomm"));
   assertFalse(EmbeddingRetrievalBenchmark.isGgufCommand("Comparar embeddings GGUF y guarda"));
 }
 @Test public void commandIsExplicit(){assertTrue(EmbeddingRetrievalBenchmark.isCommand("Comparar embeddings"));assertFalse(EmbeddingRetrievalBenchmark.isCommand("Que son embeddings?"));assertFalse(EmbeddingRetrievalBenchmark.isCommand("Comparar embeddings y guarda recuerdos"));}
 @Test public void rankAndNegativeAreDistinct(){
   List<float[]> docs=Arrays.asList(new float[]{1,0},new float[]{0,1});
   EmbeddingRetrievalBenchmark.Score s=EmbeddingRetrievalBenchmark.rank(new float[]{0,1},docs,1);
   assertEquals(1,s.top);assertEquals(1,s.rank);assertEquals(1,s.best,0.001);
   assertEquals(0,EmbeddingRetrievalBenchmark.rank(new float[]{0,1},docs,-1).rank);
 }
 @Test(expected=IllegalArgumentException.class) public void rejectsDifferentSpaces(){EmbeddingRetrievalBenchmark.cosine(new float[]{1},new float[]{1,0});}
 @Test(expected=IllegalArgumentException.class) public void rejectsNan(){EmbeddingRetrievalBenchmark.cosine(new float[]{Float.NaN},new float[]{1});}
 @Test(expected=InterruptedException.class) public void cancellationBeforeAnyEmbedding()throws Exception{
   EmbeddingRetrievalBenchmark.run(new EmbeddingRetrievalBenchmark.Encoder(){public float[] query(String x){throw new AssertionError();}public float[] passage(String x){throw new AssertionError();}},()->true);
 }
 @Test public void frozenCorpusAndQueriesAreDistinct(){
  assertEquals(16,EmbeddingRetrievalBenchmark.CORPUS.size());assertEquals(16,EmbeddingRetrievalBenchmark.EVALUATION.size());
  Set<String> cal=new HashSet<>();for(EmbeddingRetrievalBenchmark.Query q:EmbeddingRetrievalBenchmark.CALIBRATION)cal.add(q.text);
  long p=0,n=0;for(EmbeddingRetrievalBenchmark.Query q:EmbeddingRetrievalBenchmark.EVALUATION){assertFalse(cal.contains(q.text));if(q.expected<0)n++;else p++;}
  assertEquals(12,p);assertEquals(4,n);
 }
 @Test public void completeSyntheticPipelineScoresSeparateNegatives()throws Exception{
   EmbeddingRetrievalBenchmark.Report r=EmbeddingRetrievalBenchmark.run(new EmbeddingRetrievalBenchmark.Encoder(){
      public float[] passage(String text){float[] v=new float[17];v[EmbeddingRetrievalBenchmark.CORPUS.indexOf(text)]=1;return v;}
      public float[] query(String text){for(EmbeddingRetrievalBenchmark.Query q:EmbeddingRetrievalBenchmark.CALIBRATION)if(q.text.equals(text))return v(q.expected);
         for(EmbeddingRetrievalBenchmark.Query q:EmbeddingRetrievalBenchmark.EVALUATION)if(q.text.equals(text))return v(q.expected);throw new AssertionError();}
      float[] v(int i){float[] v=new float[17];v[i<0?16:i]=1;return v;}
   },()->false);
   assertEquals(12,r.top1);assertEquals(12,r.acceptedCorrect);assertEquals(4,r.abstentions);assertEquals(0,r.falseAccepts);assertEquals(1,r.mrr,0.001);
   assertEquals(16,r.rows.size());
 }
 @Test public void calibrationPrefersAbstentionInTie(){
   List<EmbeddingRetrievalBenchmark.Score> s=Arrays.asList(new EmbeddingRetrievalBenchmark.Score(0,1,.6),new EmbeddingRetrievalBenchmark.Score(0,0,.7));
   List<EmbeddingRetrievalBenchmark.Query> q=Arrays.asList(new EmbeddingRetrievalBenchmark.Query("yes",0),new EmbeddingRetrievalBenchmark.Query("no",-1));
   assertTrue(EmbeddingRetrievalBenchmark.calibrate(s,q)>.7);
 }
}
