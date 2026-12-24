package salve.presentation.ui;

import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import salve.core.GestorAjedrez;
import salve.core.chess.ChessGame;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class ChessActivityTest {
    @org.junit.Before public void verifiedOwnerFixture() {
        // Test-only simulation of a successful platform authentication callback.
        salve.core.identity.IdentityManager id=salve.core.identity.IdentityManager.get(RuntimeEnvironment.getApplication());
        if(salve.core.identity.IdentityManager.now()<=0)org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(1));
        long generation=id.session().generation();
        assertTrue(id.session().onBiometricSuccess(salve.core.identity.IdentityManager.now(),generation));
        assertEquals(salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR,id.session().state());
        assertTrue(id.privateAccess());
    }

    @Test public void existingEntryOpensRealBoardAndTouchPersistsMoves() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        GestorAjedrez manager = new GestorAjedrez(app);
        assertTrue(manager.save(null, ChessGame.start()));
        assertTrue(manager.abrirTablero().contains("tablero"));
        Intent opened = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(ChessActivity.class.getName(), opened.getComponent().getClassName());

        ActivityController<ChessActivity> c = Robolectric.buildActivity(ChessActivity.class).create().start().resume().visible();
        try {
            View root = c.get().findViewById(android.R.id.content);
            View pawn = waitFor(root, "e2, peón blanco");
            assertTrue(pawn.performClick());
            assertTrue(waitFor(root, "e4, vacía, jugada válida").performClick());
            waitFor(root, "e4, peón blanco");
            ChessGame saved = manager.load();
            assertEquals(2, saved.history().size());
            assertEquals("e2e4", saved.history().get(0));
            assertTrue(saved.whiteToMove());
        } finally { c.pause().stop().destroy(); }

        ActivityController<ChessActivity> reopened = Robolectric.buildActivity(ChessActivity.class).create().start().resume().visible();
        try {
            View root = reopened.get().findViewById(android.R.id.content);
            assertNotNull(waitFor(root, "e4, peón blanco"));
        } finally { reopened.pause().stop().destroy(); }
    }

    @Test public void staleStateCannotOverwriteNewerGame() {
        GestorAjedrez manager = new GestorAjedrez(RuntimeEnvironment.getApplication());
        ChessGame start = ChessGame.start(), next = start.play("e2e4");
        assertTrue(manager.save(null, start));
        assertTrue(manager.save(start, next));
        assertFalse(manager.save(start, start.play("d2d4")));
        assertEquals(next.save(), manager.load().save());
    }

    @Test public void actualTurnsPersistLearningAndNewGameDoesNotReplayIt() {
        Application app = RuntimeEnvironment.getApplication();
        GestorAjedrez manager = new GestorAjedrez(app);
        ChessGame start = ChessGame.start();
        assertTrue(manager.save(null, start));
        assertTrue(manager.resetLearning(start));
        ChessGame first = manager.playTurn(start, "e2e4");
        assertTrue(manager.learningSummary().contains("0 jugadas evaluadas"));
        GestorAjedrez reopened = new GestorAjedrez(app);
        assertEquals(first.save(), reopened.load().save());
        String illegalSummary = reopened.learningSummary();
        try { reopened.playTurn(first, "e4e8"); fail(); }
        catch (IllegalArgumentException expected) {}
        assertEquals(illegalSummary, reopened.learningSummary());
        assertEquals(first.save(), reopened.load().save());
        ChessGame second = reopened.playTurn(first, first.legalMoves().get(0));
        assertTrue(reopened.learningSummary().contains("1 jugadas evaluadas"));
        try { manager.playTurn(first, first.legalMoves().get(0)); fail(); }
        catch (IllegalStateException expected) {}
        assertEquals(second.save(), manager.load().save());
        assertTrue(manager.learningSummary().contains("1 jugadas evaluadas"));
        assertTrue(manager.save(second, start));
        assertTrue(manager.learningSummary().contains("1 jugadas evaluadas"));
        ChessGame again = manager.playTurn(start, "d2d4");
        assertTrue(manager.learningSummary().contains("1 jugadas evaluadas"));
        assertTrue(manager.resetLearning(again));
        assertEquals(again.save(), manager.load().save());
        assertTrue(manager.learningSummary().contains("0 jugadas evaluadas"));
    }

    @Test public void actualSessionIsArchivedOnceAndRestoredPrefixIsNotNewExperience() {
        Application app=RuntimeEnvironment.getApplication();
        GestorAjedrez manager=new GestorAjedrez(app);
        ChessGame start=ChessGame.start();
        assertTrue(manager.save(null,start));
        ChessGame first=manager.playTurn(start,"e2e4");
        assertTrue(manager.save(first,start));
        android.content.SharedPreferences prefs=app.getSharedPreferences("salve_chess",0);
        salve.core.chess.ChessExperience.Archive archived=salve.core.chess.ChessExperience.Archive.decode(prefs.getString("experience_v1",null));
        assertEquals(1,archived.size());
        assertEquals(first.save(),archived.recent().get(0).saved);
        assertEquals(0,archived.recent().get(0).firstPly);
        // Restore a board but make no new move, then start a new one: no duplicate receipt.
        assertTrue(manager.save(start,first));
        assertTrue(manager.save(first,start));
        assertEquals(1,salve.core.chess.ChessExperience.Archive.decode(prefs.getString("experience_v1",null)).size());
        assertTrue(manager.load().history().isEmpty());
    }

    @Test public void revocationDeniesMutationAndBoardRead() {
        Application app=RuntimeEnvironment.getApplication();
        GestorAjedrez manager=new GestorAjedrez(app);
        ChessGame start=ChessGame.start();
        assertTrue(manager.save(null,start));
        ChessGame first=manager.playTurn(start,"e2e4");
        android.content.SharedPreferences prefs=app.getSharedPreferences("salve_chess",0);
        java.util.Map<String,?> snapshot=new java.util.HashMap<>(prefs.getAll());
        salve.core.identity.IdentityManager.get(app).session().onNotCreator();
        try{manager.load();fail("Invitado no debe leer la partida");}catch(IllegalStateException expected){}
        try{manager.save(first,start);fail("Invitado no debe reemplazar la partida");}catch(IllegalStateException expected){}
        try{manager.playTurn(first,first.legalMoves().get(0));fail("Invitado no debe jugar");}catch(IllegalStateException expected){}
        assertEquals(snapshot,prefs.getAll());
        assertTrue(manager.abrirTablero().contains("Verifica"));
    }

    private static View waitFor(View root, String description) throws InterruptedException {
        for (int i = 0; i < 400; i++) {
            ShadowLooper.idleMainLooper();
            View found = find(root, description);
            if (found != null && found.isEnabled()) return found;
            Thread.sleep(10);
        }
        fail("No apareció la casilla: " + description); return null;
    }
    private static View find(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = find(((ViewGroup) view).getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }
}
