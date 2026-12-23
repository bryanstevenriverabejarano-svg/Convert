package salve.core;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import salve.core.chess.ChessGame;
import salve.core.chess.ChessLearning;
import java.util.Random;
import salve.core.identity.IdentityManager;
import salve.data.sync.CloudSyncManager;
import salve.data.sync.PCloudProvider;
import salve.presentation.ui.ChessActivity;

/** Existing conversational chess entry, now backed by verified moves and explicit saved games. */
public final class GestorAjedrez {
    private static final String REMOTE = "/Salve/chess/game-v1.json";
    private static final String SAVED = "game";
    private static final String LEARNING = "learning_v1";
    private static final Object LOCK = new Object();
    private final Context app;
    private final SharedPreferences local;
    public GestorAjedrez(Context context) {
        app = context.getApplicationContext();
        local = app.getSharedPreferences("salve_chess", Context.MODE_PRIVATE);
    }
    public String abrirTablero() {
        try {
            app.startActivity(new Intent(app, ChessActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return "Abro nuestro tablero de ajedrez. Tú juegas con blancas; las jugadas se guardan en este móvil.";
        } catch (RuntimeException unavailable) {
            return "No pude abrir el tablero ahora. Abre Salve en pantalla y vuelve a pedírmelo.";
        }
    }
    public ChessGame load() {
        String saved = local.getString(SAVED, null);
        return saved == null ? ChessGame.start() : ChessGame.restore(saved);
    }
    public boolean save(ChessGame expected, ChessGame game) {
        synchronized (LOCK) {
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected != null && !actual.equals(expected.save())) return false;
            // New/restored boards are not experience; never credit an old pending move.
            ChessLearning learner = learning();
            learner.clearPending();
            return local.edit().putString(SAVED, game.save()).putString(LEARNING, learner.encode()).commit();
        }
    }
    private ChessLearning learning() {
        return ChessLearning.decode(local.getString(LEARNING, null));
    }
    public String learningSummary() {
        try { return learning().summary(); }
        catch (IllegalArgumentException invalid) { return "Aprendizaje local no legible. Puedes reiniciarlo."; }
    }
    public boolean resetLearning(ChessGame expected) {
        synchronized (LOCK) {
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected == null || !actual.equals(expected.save())) return false;
            return local.edit().remove(LEARNING).commit();
        }
    }
    /** Save board and observed reward together; never train on a rejected or stale move. */
    public ChessGame playTurn(ChessGame expected, String whiteMove) {
        synchronized (LOCK) {
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected == null || !actual.equals(expected.save()))
                throw new IllegalStateException("La partida cambió. Vuelve a abrir el tablero.");
            ChessLearning learner = learning();
            ChessGame next = expected;
            if (next.whiteToMove()) next = learner.white(next, whiteMove);
            else if (whiteMove != null) throw new IllegalArgumentException("No es tu turno.");
            if (!next.result().isEmpty() && next == expected) return expected;
            if (next.result().isEmpty() && !next.whiteToMove()) {
                String reply = learner.choose(next, new Random());
                if (reply != null) next = learner.black(next, reply);
            }
            if (!local.edit().putString(SAVED, next.save()).putString(LEARNING, learner.encode()).commit())
                throw new IllegalStateException("No se pudo guardar la partida y el aprendizaje.");
            return next;
        }
    }
    public boolean cloudReady() { return CloudSyncManager.isEnabled(app) && CloudSyncManager.isPCloudConfigured(app); }
    /** Called only by the explicit backup button; no code or credentials in the archive. */
    public boolean backup(ChessGame game) {
        if (!cloudReady()) return false;
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate en Salve antes de guardar en pCloud.");
        try {
            JSONObject data = new JSONObject().put("version", 1).put("game", game.save());
            return new PCloudProvider(app).uploadJson(REMOTE, data.toString());
        } catch (Exception failed) { return false; }
    }
    /** Read and validate before a separate local commit. Never downloads executable content. */
    public ChessGame readBackup() throws Exception {
        if (!cloudReady()) throw new IllegalStateException("pCloud no está activo.");
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate en Salve antes de recuperar pCloud.");
        byte[] raw = new PCloudProvider(app).downloadBounded(REMOTE, 16 * 1024);
        if (raw == null) throw new IllegalArgumentException("No se pudo leer una copia.");
        JSONObject data = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        if (data.length() != 2 || data.getInt("version") != 1 || !(data.get("game") instanceof String))
            throw new IllegalArgumentException("Copia no válida.");
        return ChessGame.restore(data.getString("game"));
    }
}
