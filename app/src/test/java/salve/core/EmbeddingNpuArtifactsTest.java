package salve.core;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
import salve.core.evaluation.EmbeddingRetrievalBenchmark;
public class EmbeddingNpuArtifactsTest {
 @Test public void npuCommandIsDistinctAndExplicit(){
  assertTrue(EmbeddingRetrievalBenchmark.isNpuCommand("Comparar embeddings Qualcomm"));
  assertFalse(EmbeddingRetrievalBenchmark.isCommand("Comparar embeddings Qualcomm"));
  assertFalse(EmbeddingRetrievalBenchmark.isNpuCommand("Comparar embeddings"));
  assertFalse(EmbeddingRetrievalBenchmark.isNpuCommand("Comparar embeddings Qualcomm y guarda"));
 }
 @Test public void onlySm8650(){assertTrue(EmbeddingNpuArtifacts.supportsSoc("SM8650"));assertTrue(EmbeddingNpuArtifacts.supportsSoc("SM8650-AC"));assertFalse(EmbeddingNpuArtifacts.supportsSoc("SM8750"));assertFalse(EmbeddingNpuArtifacts.supportsSoc(null));}
 @Test public void exactSixLibrariesAndFourNotices(){
  Set<String> names=new HashSet<>();int so=0,notice=0;
  for(EmbeddingNpuArtifacts.Artifact a:EmbeddingNpuArtifacts.FILES){assertTrue(names.add(a.name));assertFalse(a.name.contains("/"));assertFalse(a.name.contains("\\"));assertTrue(a.bytes>0);assertTrue(a.sha.matches("[0-9a-f]{64}"));if(a.name.endsWith(".so"))so++;else notice++;}
  assertEquals(6,so);assertEquals(4,notice);assertTrue(names.contains("QNN_LICENSE.pdf"));assertTrue(names.contains("libQnnHtpV75Skel.so"));assertTrue(EmbeddingNpuArtifacts.MODEL_SHA.matches("[0-9a-f]{64}"));
 }
}
