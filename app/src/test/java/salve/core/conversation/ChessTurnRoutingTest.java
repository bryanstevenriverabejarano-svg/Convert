package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChessTurnRoutingTest {
    @Test public void syntacticChessMovesRemainRoutable() {
        for (String input : new String[]{"e4","Nf3","Cf3","e2e4","e2-e4","Bxa4","O-O","e8=Q+","muevo mi caballo a f3","mueve el peon de e2 a e4"})
            assertTrue(input,ChessTurnRouting.move(input));
    }
    @Test public void ordinaryDialogueDoesNotBecomeAChessMove() {
        for (String input : new String[]{"Salve estas bien?","No me refiero al tablero. Te pregunto por ti, Salve. Como estas?",
                "Hola Salve, soy Nouclau. Queria hablar contigo un momento. Como estas?","Mueve el dibujo a la derecha","e9","¿Qué opinas de e4?","¿Cómo está el tablero?"})
            assertFalse(input,ChessTurnRouting.move(input));
    }
    @Test public void boardStatusIsReadOnlyAndNeverAnImplicitMove() {
        for (String input : new String[]{"Cómo está el tablero?","Salve, cómo va nuestra partida","Muéstrame el tablero"})
            assertTrue(input,ChessTurnRouting.status(input));
        assertFalse(ChessTurnRouting.status("No me refiero al tablero."));
        assertFalse(ChessTurnRouting.status("Salve estas bien?"));
    }
}
