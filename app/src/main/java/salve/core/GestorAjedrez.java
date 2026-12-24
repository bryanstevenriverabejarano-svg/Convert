package salve.core;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import salve.core.chess.ChessGame;
import salve.core.chess.ChessLearning;
import salve.core.chess.ChessExperience;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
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
    private static final String ARCHIVE = "experience_v1", SESSION = "session_v1", FIRST = "first_ply_v1";
    private static final String LAST_RECALL = "last_recall_v1";
    private static final Object LOCK = new Object();
    private final Context app;
    private final SharedPreferences local;
    private final java.util.function.BooleanSupplier screen;
    private void requireScreen(){if(!screen.getAsBoolean())throw new IllegalStateException("Sesión privada no vigente.");}
    private String memoryVersion;
    private ChessExperience.Memory memory;
    public GestorAjedrez(Context context) {this(context,()->{IdentityManager id=IdentityManager.get(context.getApplicationContext());return id.privateAccess()&&id.session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR;});}
    public GestorAjedrez(Context context,java.util.function.BooleanSupplier screen) {
        this.screen=screen;
        app = context.getApplicationContext();
        local = app.getSharedPreferences("salve_chess", Context.MODE_PRIVATE);
    }
    public String abrirTablero() {
        if(!screen.getAsBoolean())return "Verifica tu identidad en Salve antes de abrir la partida.";
        try {
            app.startActivity(new Intent(app, ChessActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            return "Abro nuestro tablero de ajedrez. Tú juegas con blancas; las jugadas se guardan en este móvil.";
        } catch (RuntimeException unavailable) {
            return "No pude abrir el tablero ahora. Abre Salve en pantalla y vuelve a pedírmelo.";
        }
    }
    public ChessGame load() {
        requireScreen();
        String saved = local.getString(SAVED, null);
        return saved == null ? ChessGame.start() : ChessGame.restore(saved);
    }
    public boolean save(ChessGame expected, ChessGame game) {
        synchronized (LOCK) {
            requireScreen();
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected != null && !actual.equals(expected.save())) return false;
            // New/restored boards are not experience; never credit an old pending move.
            ChessLearning learner = learning();
            learner.clearPending();
            ChessExperience.Archive archive = archive();
            ChessGame previous = expected;
            if (previous == null) try { previous=ChessGame.restore(actual); } catch(IllegalArgumentException corrupt) { /* allow board recovery */ }
            boolean added = previous!=null && archiveSession(archive, previous, local.getString(SESSION, null), local.getInt(FIRST, 0));
            requireScreen();
            boolean saved = local.edit().putString(SAVED, game.save()).putString(LEARNING, learner.encode())
                    .putString(ARCHIVE, archive.encode()).putString(SESSION, UUID.randomUUID().toString())
                    .putInt(FIRST, game.history().size()).remove(LAST_RECALL).commit();
            if (saved && added) scheduleExperienceSync();
            return saved;
        }
    }
    private ChessLearning learning() {
        return ChessLearning.decode(local.getString(LEARNING, null));
    }
    public String learningSummary() {
        try { return learning().summary() + "\n"
                + (episodesEnabled() ? "Uso de partidas anteriores: activo." : "Uso de partidas anteriores: desactivado; archivo conservado.")
                + " Las recompensas de jugadas no demuestran aprendizaje general."; }
        catch (IllegalArgumentException invalid) { return "Aprendizaje local no legible. Puedes reiniciarlo."; }
    }
    public boolean resetLearning(ChessGame expected) {
        synchronized (LOCK) {
            requireScreen();
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected == null || !actual.equals(expected.save())) return false;
            // Do not secretly continue using archived examples after reset: the history stays
            // readable but episodic assistance is explicitly disabled until re-enabled.
            requireScreen();
            return local.edit().remove(LEARNING).remove(LAST_RECALL).putBoolean("use_episodes",false).commit();
        }
    }
    /** Save board and observed reward together; never train on a rejected or stale move. */
    public ChessGame playTurn(ChessGame expected, String whiteMove) {
        synchronized (LOCK) {
            requireScreen();
            String actual = local.getString(SAVED, ChessGame.start().save());
            if (expected == null || !actual.equals(expected.save()))
                throw new IllegalStateException("La partida cambió. Vuelve a abrir el tablero.");
            ChessLearning learner = learning();
            String session = local.getString(SESSION, null);
            int first = local.getInt(FIRST, expected.history().size());
            if (session == null) { session = UUID.randomUUID().toString(); first = expected.history().size(); }
            ChessGame next = expected;
            if (next.whiteToMove()) next = learner.white(next, whiteMove);
            else if (whiteMove != null) throw new IllegalArgumentException("No es tu turno.");
            if (!next.result().isEmpty() && next == expected) return expected;
            String recall = "";
            if (next.result().isEmpty() && !next.whiteToMove()) {
                ChessExperience.Memory episodes = null;
                if(local.getBoolean("use_episodes",true)) try { episodes=episodeMemory(); }
                catch(RuntimeException invalid) { recall="Archivo no disponible; jugaré solo con mi experiencia acumulada."; }
                String reply = learner.choose(next, new Random(), episodes);
                if (reply != null) {
                    if (episodes != null) recall = episodes.recall(next,reply,true).explanation();
                    next = learner.black(next, reply);
                }
            }
            SharedPreferences.Editor edit = local.edit().putString(SAVED, next.save()).putString(LEARNING, learner.encode())
                    .putString(SESSION, session).putInt(FIRST, first).putString(LAST_RECALL, recall);
            boolean added = false;
            if (!next.result().isEmpty()) {
                ChessExperience.Archive archive = archive();
                added = archiveSession(archive, next, session, first);
                edit.putString(ARCHIVE, archive.encode());
            }
            requireScreen();
            if (!edit.commit()) throw new IllegalStateException("No se pudo guardar la partida y el aprendizaje.");
            if (added) scheduleExperienceSync();
            return next;
        }
    }
    private ChessExperience.Memory episodeMemory() {
        String raw=local.getString(ARCHIVE,"[]");
        if(memory==null || !raw.equals(memoryVersion)) {
            memory=ChessExperience.Archive.decode(raw).memory();
            memoryVersion=raw;
        }
        return memory;
    }
    public boolean episodesEnabled() { return local.getBoolean("use_episodes",true); }
    public boolean setEpisodesEnabled(boolean enabled) {
        synchronized(LOCK) { requireScreen(); return local.edit().putBoolean("use_episodes",enabled).remove(LAST_RECALL).commit(); }
    }
    public String recallSummary() { return local.getString(LAST_RECALL,""); }

    private ChessExperience.Archive archive() {
        return ChessExperience.Archive.decode(local.getString(ARCHIVE, null));
    }
    private static boolean archiveSession(ChessExperience.Archive archive, ChessGame game, String id, int first) {
        return id != null && first < game.history().size()
                && archive.add(ChessExperience.record(id, System.currentTimeMillis(), first, game));
    }
    private void scheduleExperienceSync() {
        if (cloudReady()) try { salve.data.sync.SyncWorker.enqueueWhenOnline(app); }
        catch (RuntimeException unavailable) { /* Periodic existing sync retries. */ }
    }
    public ChessExperience.Report experienceReport() {
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate para revisar mis partidas.");
        return experienceForStudy();
    }
    /** Internal background consolidation: contains counts only, never raw personal records. */
    ChessExperience.Report experienceForStudy() {
        synchronized (LOCK) { return episodeMemory().report; }
    }
    public List<ChessExperience.Receipt> historyEntries() {
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate para revisar mis partidas.");
        synchronized (LOCK) { return archive().recent(); }
    }

    /** Existing opt-in sync worker, data-only archive. No model or board replacement. */
    public int syncExperiences(PCloudProvider provider) {
        if (!cloudReady()) return 0;
        try {
            List<String> remote = provider.listFilesChecked(ChessExperience.REMOTE);
            if (remote == null || remote.size() > 4096) return 0;
            List<ChessExperience.Receipt> localRows;
            synchronized (LOCK) { localRows = archive().recent(); }
            Set<String> cloud = new HashSet<>(remote);
            int moved = 0, attempts = 0;
            // Oldest unarchived first; one bounded batch each time the normal sync runs.
            for (ChessExperience.Receipt row : localRows) {
                if (!cloudReady() || attempts >= 8) break;
                if (cloud.contains(row.remotePath())) continue;
                attempts++;
                try {
                    row.replay();
                    if (provider.uploadJson(row.remotePath(), row.encode())) {
                        moved++; cloud.add(row.remotePath());
                    }
                } catch (RuntimeException invalid) { /* Never upload malformed local evidence. */ }
            }
            Set<String> known = new HashSet<>();
            for (ChessExperience.Receipt row : localRows) known.add(row.remotePath());
            List<ChessExperience.Receipt> incoming = new ArrayList<>();
            attempts=0;
            List<String> paths=ChessExperience.newestPaths(remote);
            for (String path : paths.subList(0,Math.min(paths.size(),ChessExperience.MAX_GAMES))) {
                if (!cloudReady() || attempts >= 8) break;
                if (known.contains(path)) continue;
                attempts++;
                try {
                    byte[] data = provider.downloadBounded(path, ChessExperience.MAX_RECEIPT_BYTES);
                    if (data != null) incoming.add(ChessExperience.fromRemote(
                            new String(data, StandardCharsets.UTF_8), path));
                } catch (RuntimeException invalid) { /* No activation from malformed cloud data. */ }
            }
            if (!incoming.isEmpty() && cloudReady()) synchronized (LOCK) {
                ChessExperience.Archive archive = archive();
                int restored=0;
                int rejectedBefore = archive.rejectedCount();
                for (ChessExperience.Receipt row : incoming) if (archive.add(row)) restored++;
                if ((restored>0 || archive.rejectedCount() != rejectedBefore)
                        && local.edit().putString(ARCHIVE, archive.encode()).commit()) moved+=restored;
            }
            return moved;
        } catch (Exception unavailable) { return 0; }
    }

    public boolean cloudReady() { return CloudSyncManager.isEnabled(app) && CloudSyncManager.isPCloudConfigured(app); }
    /** Called only by the explicit backup button; no code or credentials in the archive. */
    public boolean backup(ChessGame game) {
        requireScreen();
        if (!cloudReady()) return false;
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate en Salve antes de guardar en pCloud.");
        try {
            JSONObject data = new JSONObject().put("version", 1).put("game", game.save());
            requireScreen();
            return new PCloudProvider(app).uploadJson(REMOTE, data.toString());
        } catch (Exception failed) { return false; }
    }
    /** Read and validate before a separate local commit. Never downloads executable content. */
    public ChessGame readBackup() throws Exception {
        requireScreen();
        if (!cloudReady()) throw new IllegalStateException("pCloud no está activo.");
        if (!IdentityManager.get(app).privateAccess()) throw new IllegalStateException("Verifícate en Salve antes de recuperar pCloud.");
        byte[] raw = new PCloudProvider(app).downloadBounded(REMOTE, 16 * 1024);
        requireScreen();
        if (raw == null) throw new IllegalArgumentException("No se pudo leer una copia.");
        JSONObject data = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        if (data.length() != 2 || data.getInt("version") != 1 || !(data.get("game") instanceof String))
            throw new IllegalArgumentException("Copia no válida.");
        requireScreen();
        return ChessGame.restore(data.getString("game"));
    }
}
