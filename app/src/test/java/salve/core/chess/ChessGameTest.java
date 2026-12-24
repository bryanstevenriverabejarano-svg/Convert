package salve.core.chess;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChessGameTest {
    private static ChessGame game(String... moves) {
        ChessGame g = ChessGame.start();
        for (String m : moves) g = g.play(m);
        return g;
    }
    private static void illegal(ChessGame g, String move) {
        String before = g.save();
        try { g.play(move); fail("Aceptó jugada ilegal " + move); }
        catch (IllegalArgumentException expected) { assertEquals(before, g.save()); }
    }
    @Test public void initialLegalAndIllegalMoves() {
        ChessGame g = ChessGame.start();
        assertEquals(20, g.legalMoves().size());
        illegal(g, "e2e5"); illegal(g, "e7e5"); illegal(g, "a1a4"); illegal(g, "e1e2");
        ChessGame n = g.play("e2e4");
        assertEquals('P', n.piece(ChessGame.square("e4")));
        assertEquals('.', n.piece(ChessGame.square("e2")));
        assertFalse(n.whiteToMove());
        assertTrue(n.legalMoves().contains(n.blackReply()));
        assertEquals('P', g.piece(ChessGame.square("e2")));
    }
    @Test public void openingPerftMatchesPublishedChessCounts() {
        ChessGame g = ChessGame.start();
        int depth2 = 0, depth3 = 0;
        for (String a : g.legalMoves()) {
            ChessGame one = g.play(a);
            depth2 += one.legalMoves().size();
            for (String b : one.legalMoves()) depth3 += one.play(b).legalMoves().size();
        }
        assertEquals(400, depth2);
        assertEquals(8902, depth3);
    }
    @Test public void enPassantAndExpiration() {
        ChessGame g = game("e2e4","a7a6","e4e5","d7d5");
        ChessGame n = g.play("e5d6");
        assertEquals('P', n.piece(ChessGame.square("d6")));
        assertEquals('.', n.piece(ChessGame.square("d5")));
        illegal(g.play("g1f3").play("a6a5"), "e5d6");
    }
    @Test public void castlingMovesRookAndKingAndRightsDoNotReturn() {
        ChessGame g = game("g1f3","a7a6","e2e3","a6a5","f1e2","b7b6");
        ChessGame n = g.play("e1g1");
        assertEquals('K', n.piece(ChessGame.square("g1")));
        assertEquals('R', n.piece(ChessGame.square("f1")));
        assertEquals('.', n.piece(ChessGame.square("h1")));
        illegal(g.play("e1f1").play("b6b5").play("f1e1").play("b5b4"), "e1g1");
    }
    @Test public void checkMateAndNoIllegalKingEscape() {
        ChessGame g = game("f2f3","e7e5","g2g4","d8h4");
        assertTrue(g.inCheck(true));
        assertTrue(g.result().contains("Jaque mate"));
        assertTrue(g.legalMoves().isEmpty());
        illegal(g, "a2a3");
    }
    @Test public void promotionChoiceIsRequiredAndHonored() {
        ChessGame g = game("a2a4","h7h5","a4a5","h5h4","a5a6","h4h3","a6b7","h3g2");
        illegal(g, "b7a8");
        ChessGame n = g.play("b7a8n");
        assertEquals('N', n.piece(ChessGame.square("a8")));
        assertEquals('Q', g.play("b7a8q").piece(ChessGame.square("a8")));
    }
    @Test public void repetitionDrawStaysFinished() {
        ChessGame g = game("g1f3","g8f6","f3g1","f6g8","g1f3","g8f6","f3g1","f6g8");
        assertTrue(g.result().contains("triple repetición"));
        illegal(g, "e2e4");
        assertEquals(g.result(), ChessGame.restore(g.save()).result());
    }
    @Test public void savedGameIsValidatedAndReplaysExactly() {
        ChessGame g = game("e2e4","e7e5","g1f3","b8c6","f1b5");
        ChessGame copy = ChessGame.restore(g.save());
        for (int i = 0; i < 64; i++) assertEquals(g.piece(i), copy.piece(i));
        assertEquals(g.whiteToMove(), copy.whiteToMove());
        assertEquals(g.history(), copy.history());
        assertEquals(g.legalMoves(), copy.legalMoves());
        for (String bad : new String[]{"", "SALVE-CHESS-1\ne2e5", "SALVE-CHESS-1\ne2e4 delete()", "SALVE-CHESS-2\n"}) {
            try { ChessGame.restore(bad); fail("Copia inválida aceptada"); }
            catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void opponentPlaysLegalMovesRepeatedlyAndWorksOffline() {
        ChessGame g = ChessGame.start();
        for (int i = 0; i < 12 && g.result().isEmpty(); i++) {
            g = g.play(g.legalMoves().get(0));
            if (g.result().isEmpty()) {
                String reply = g.blackReply();
                assertNotNull(reply);
                assertTrue(g.legalMoves().contains(reply));
                g = g.play(reply);
            }
        }
        assertEquals(g.save(), ChessGame.restore(g.save()).save());
    }
}
