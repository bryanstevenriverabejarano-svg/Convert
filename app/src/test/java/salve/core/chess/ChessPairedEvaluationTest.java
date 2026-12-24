package salve.core.chess;
import org.junit.Test;
import java.util.Random;
import java.util.UUID;
import static org.junit.Assert.*;
/** Synthetic held-out openings, not human games, trained weights or real model inference. */
public class ChessPairedEvaluationTest {
 private static ChessGame board(String... moves) {
  ChessGame result=ChessGame.start();for(String m:moves)result=result.play(m);return result;
 }
 private static final String[] HOLDOUT={"d2d4","c2c4","g1f3","b1c3"};
 @Test public void pairedSeedsLegalWithoutPersistingAndSameAfterRestart() {
  ChessExperience.Archive archive=new ChessExperience.Archive();
  ChessGame example=board("e2e4","d7d5","e4d5","h7h6","g1f3");
  for(int i=1;i<=3;i++)archive.add(ChessExperience.record(new UUID(0,i).toString(),i,0,example));
  String archiveBefore=archive.encode();
  ChessLearning baseline=new ChessLearning();
  String weightsBefore=baseline.encode();
  int n=0,legalNo=0,legalYes=0,changed=0;
  for(String opening:HOLDOUT)for(int seed=1;seed<=4;seed++){
   ChessGame test=board(opening);
   ChessLearning l0=ChessLearning.decode(weightsBefore);
   ChessLearning l1=ChessLearning.decode(weightsBefore);
   String off=l0.choose(test,new Random(seed),null);
   String on=l1.choose(test,new Random(seed),archive.memory());
   String restarted=ChessLearning.decode(weightsBefore).choose(test,new Random(seed),ChessExperience.Archive.decode(archiveBefore).memory());
   assertEquals(on,restarted);
   if(test.legalMoves().contains(off))legalNo++;
   if(test.legalMoves().contains(on))legalYes++;
   if(!off.equals(on))changed++;
   assertEquals(weightsBefore,l0.encode());assertEquals(weightsBefore,l1.encode()); n++;
  }
  assertEquals(n,legalNo);assertEquals(n,legalYes);
  assertEquals(archiveBefore,archive.encode());
  System.out.println("Ajedrez sintético emparejado, fuera de archivo: "+n+" casos; legales sin/con episodios="+legalNo+"/"+legalYes+"; elecciones distintas="+changed+"; sin prueba de transferencia.");
 }
}
