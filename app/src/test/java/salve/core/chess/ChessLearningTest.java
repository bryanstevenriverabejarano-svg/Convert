package salve.core.chess;

import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChessLearningTest {
    private static ChessGame game(String... moves) {
        ChessGame g=ChessGame.start();
        for(String m:moves) g=g.play(m);
        return g;
    }
    @Test public void neutralStartAndNoStrategyBeforeExperience() {
        ChessLearning p = new ChessLearning();
        ChessGame g=game("e2e4");
        for(String move:g.legalMoves()) assertEquals(0,p.score(g,move),0);
        assertEquals(0,p.observations());
        for(int i=0;i<30;i++) assertTrue(g.legalMoves().contains(p.choose(g,new Random(i))));
        assertEquals(0,p.observations());
    }
    @Test public void realCaptureChangesPreferenceAndGeneralizesToAnotherExposedPawn() {
        ChessLearning p=new ChessLearning();
        ChessGame before=game("e2e4");
        ChessGame after=p.black(before,"d7d5");
        assertEquals(0,p.observations());
        p=ChessLearning.decode(p.encode()); // restart before human reply
        p.white(after,"e4d5");
        assertEquals(1,p.observations());
        assertTrue(p.score(before,"d7d5") < 0);
        assertTrue(p.score(before,"f7f5") < p.score(before,"a7a6"));
        assertTrue(p.summary().contains("1 pérdidas"));
        assertEquals(p.encode(),ChessLearning.decode(p.encode()).encode());
    }
    @Test public void captureRewardObservedOnlyAfterTheReply() {
        ChessLearning p=new ChessLearning();
        // New position where black can take an actual white pawn.
        ChessGame before=game("e2e4","d7d5","e4d5");
        ChessGame after=p.black(before,"d8d5");
        assertEquals(0,p.observations());
        p.white(after,"g1f3");
        assertEquals(1,p.observations());
        assertTrue(p.score(before,"d8d5")>0);
        assertTrue(p.summary().contains("1 capturas"));
    }
    @Test public void mateOutcomeIsRealNotPredicted() {
        ChessLearning p=new ChessLearning();
        ChessGame before=game("f2f3","e7e5","g2g4");
        assertEquals(0,p.score(before,"d8h4"),0);
        assertTrue(p.black(before,"d8h4").result().contains("Gana Salve"));
        assertEquals(1,p.observations());
        assertTrue(p.score(before,"d8h4")>0);
        assertTrue(p.summary().contains("Victorias: 1"));
    }
    @Test public void defeatCreditsRecentChoicesNotOnlyLastMove() {
        ChessLearning p=new ChessLearning();
        ChessGame first=game("e2e4");
        ChessGame next=p.white(p.black(first,"e7e5"),"f1c4");
        next=p.white(p.black(next,"b8c6"),"d1h5");
        assertEquals(0,p.score(first,"e7e5"),0);
        ChessGame last=p.black(next,"g8f6");
        p=ChessLearning.decode(p.encode());
        ChessGame lost=p.white(last,"h5f7");
        assertTrue(lost.result().contains("Ganas tú"));
        assertTrue(p.summary().contains("Derrotas: 1"));
        assertTrue(p.score(first,"e7e5")<0);
    }
    @Test public void invalidMoveAndAbandonedRoundDoNotTrain() {
        ChessLearning p=new ChessLearning();
        ChessGame after=p.black(game("e2e4"),"d7d5");
        String initial=p.encode();
        try { p.white(after,"e4e7"); fail(); } catch(IllegalArgumentException expected) {}
        assertEquals(initial,p.encode());
        p.clearPending();
        p.white(after,"e4d5");
        assertEquals(0,p.observations());
    }
    @Test public void malformedStateRejectedAndStorageBounded() {
        ChessLearning p=new ChessLearning();
        ChessGame before=game("e2e4");
        for(int i=0;i<200;i++) p.white(p.black(before,"d7d5"),"e4d5");
        assertEquals(200,p.observations());
        assertTrue(p.encode().length()<8192);
        for(String bad:new String[]{"",p.encode()+",0",p.encode().replaceFirst(",0.0",",NaN"),new String(new char[8193])}) {
            try { ChessLearning.decode(bad); fail("Invalid profile accepted"); }
            catch(IllegalArgumentException expected) {}
        }
    }
    @Test public void severalActualGamesNeverChooseIllegalMoves() {
        ChessLearning p=new ChessLearning(); Random rng=new Random(1223);
        for(int match=0;match<5;match++) {
            ChessGame board=ChessGame.start();
            for(int i=0;i<60 && board.result().isEmpty();i++) {
                if(board.whiteToMove()) board=p.white(board,board.legalMoves().get(rng.nextInt(board.legalMoves().size())));
                else {
                    String move=p.choose(board,rng);
                    assertTrue(board.legalMoves().contains(move));
                    board=p.black(board,move);
                }
            }
            p.clearPending();
        }
        assertTrue(p.observations()>50);
    }
}
