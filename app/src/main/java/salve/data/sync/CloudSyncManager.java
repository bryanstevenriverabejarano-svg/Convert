package salve.data.sync;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import salve.data.db.*;
import salve.data.db.SyncEventDao;
import salve.data.db.SyncEventEntity;
import salve.core.visual.VisualMemoryRecord;
import salve.core.visual.VisualMemoryRepository;
import salve.core.visual.VisualMemoryStore;

/**
 * Offline-first synchronization coordinator.
 *
 * Local memories/events remain local. The sync table is an outbox plus local event journal:
 * successful pCloud uploads are marked synchronized, not deleted.
 */
public final class CloudSyncManager {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-z0-9-]{1,60}\\.txt");

    private static final String TAG = "CloudSync";
    private static final String PRIVACY_PREFS = "salve_privacy";
    private static final String CLOUD_SYNC_ENABLED = "cloud_sync_enabled";
    private static final String ROOT = "/Salve";

    private CloudSyncManager() {}

    private static final String GRANT_ID = "cloud_user_grant_v1", GRANT_SCOPE = "cloud_user_scope_v1", GRANT_AT = "cloud_user_grant_at_v1";

    private static volatile boolean revoked;

    static CloudOutboxPolicy.Grant currentGrant(Context ctx) {
        if (ctx == null || revoked) return null;
        android.content.SharedPreferences prefs = ctx.getSharedPreferences(PRIVACY_PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(CLOUD_SYNC_ENABLED, false)) return null;
        String scope = prefs.getString(GRANT_SCOPE, null);
        if (scope == null || !scope.equals(PCloudCredentialStore.boundAccount(ctx))) return null;
        return CloudOutboxPolicy.read(scope, prefs.getString(GRANT_ID, null), prefs.getLong(GRANT_AT, 0));
    }
    static boolean current(Context ctx, CloudOutboxPolicy.Grant expected) {
        return expected != null && expected.same(currentGrant(ctx)) && !Thread.currentThread().isInterrupted();
    }
    public static String currentGrantId(Context ctx) {
        CloudOutboxPolicy.Grant grant = currentGrant(ctx);
        return grant == null ? "" : grant.id;
    }
    public static boolean verifiedOwner(Context ctx) {
        salve.core.identity.IdentityManager id = salve.core.identity.IdentityManager.get(ctx);
        return id.privateAccess() && id.session().state() == salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR;
    }
    public static boolean isEnabled(Context ctx) { return currentGrant(ctx) != null; }

    /** OAuth connection is independent of permission to transfer any data. */
    public static void configurePCloud(Context ctx, String accessToken, String apiHost) {
        PCloudProvider.configureOAuth(ctx, accessToken, apiHost);
    }
    public static void configurePCloud(Context ctx, String accessToken, String apiHost, java.util.function.BooleanSupplier cancelled) {
        PCloudProvider.configureOAuth(ctx, accessToken, apiHost, cancelled);
    }

    public static boolean isPCloudConfigured(Context ctx) {
        return ctx != null && new PCloudProvider(ctx).isConfigured();
    }

    /** New grant only on a visible owner action. Revocation invalidates all prior unacknowledged sends. */
    public static void setEnabled(Context ctx, boolean enabled) { setEnabled(ctx, enabled, true); }

    public static synchronized void setEnabled(Context ctx, boolean enabled, boolean byUser) {
        if (ctx == null) return;
        android.content.SharedPreferences prefs = ctx.getSharedPreferences(PRIVACY_PREFS, Context.MODE_PRIVATE);
        if (!enabled) {
            // Stop in-flight transport before changing persisted state, and never retry under this grant.
            revoked = true;
            PCloudProvider.cancelSync();
            if (!prefs.edit().putBoolean(CLOUD_SYNC_ENABLED, false).putBoolean("cloud_sync_paused_by_user", true)
                    .remove(GRANT_ID).remove(GRANT_SCOPE).remove(GRANT_AT).commit())
                Log.w(TAG, "No se pudo confirmar la revocación en disco; sincronización cancelada.");
            try { SyncWorker.cancel(ctx); } catch (RuntimeException ignored) { }
            try { CloudAutoSync.cancelPeriodic(ctx); } catch (RuntimeException ignored) { }
            return;
        }
        if (!byUser || !isPCloudConfigured(ctx)
                || !verifiedOwner(ctx)) return;
        String scope = PCloudCredentialStore.boundAccount(ctx);
        if (scope == null) return; // manual connection check must establish the account first
        if (currentGrant(ctx) == null) {
            CloudOutboxPolicy.Grant grant = CloudOutboxPolicy.issue(scope, System.currentTimeMillis());
            if (grant == null) return;
            PCloudProvider.cancelSync();
            if (!prefs.edit().putBoolean(CLOUD_SYNC_ENABLED, true).putBoolean("cloud_sync_paused_by_user", false)
                    .putString(GRANT_ID, grant.id).putString(GRANT_SCOPE, grant.scope).putLong(GRANT_AT, grant.issuedAt)
                    .commit()) return;
            revoked = false;
        }
        // Opt-in is for new personal records only, not a bulk resend or unattended restoration.
        try { SyncWorker.enqueueWhenOnline(ctx.getApplicationContext()); } catch (RuntimeException ignored) { }
        try { CloudAutoSync.schedulePeriodic(ctx); } catch (RuntimeException ignored) { }
    }

    public static boolean pausedByUser(Context ctx) {
        return ctx.getSharedPreferences(PRIVACY_PREFS, Context.MODE_PRIVATE).getBoolean("cloud_sync_paused_by_user", false);
    }

    // ── Lo que aprende fuera de los recuerdos: dibujos, su diario de dibujo y sus acciones ──

    /** {archivo local relativo, ruta en pCloud}; base "files" o "nobackup". */
    static final String BIOGRAPHY = "mind/biography.json";
    static final String PEOPLE = "mind/people.json";
    static final String[][] KNOWLEDGE = {
            {"files", "sketch/learned.json", ROOT + "/sketch/learned.json"},
            {"files", "sketch/journal.json", ROOT + "/sketch/journal.json"},
            {"nobackup", "mind/actions.json", ROOT + "/mind/actions.json"},
            {"nobackup", "mind/lessons.json", ROOT + "/mind/lessons.json"},
            {"nobackup", "mind/skills.json", ROOT + "/mind/skills.json"},
            {"nobackup", BIOGRAPHY, ROOT + "/" + BIOGRAPHY},
            {"nobackup", PEOPLE, ROOT + "/" + PEOPLE},
            {"nobackup", "mind/milestones.json", ROOT + "/mind/milestones.json"},
            {"nobackup", "mind/stories.json", ROOT + "/mind/stories.json"},
            {"nobackup", "mind/concepts.json", ROOT + "/mind/concepts.json"},
    };

    /**
     * Sube los que cambiaron y, en una instalación nueva, descarga los que faltan. Fuera del hilo
     * principal. @return cuántos archivos movió
     */
    public static int syncKnowledge(Context ctx) {
        // A memory grant is not permission to move agent state, self-knowledge, skills or library files.
        return 0;
    }

    /** Trial evidence is archived by content hash, never installed as an active strategy. */
    private static int syncChessResearch(Context ctx,PCloudProvider provider) {
        if (!isEnabled(ctx) || !isPCloudConfigured(ctx)) return 0;
        try {
            String payload=salve.core.MindRuntime.get(ctx).exportChessResearch();
            if(payload==null || payload.getBytes(StandardCharsets.UTF_8).length>65536) return 0;
            String folder=ROOT+"/mind/chess-experiments";
            String path=folder+"/"+SkillCloudArchive.sha256(payload)+".json";
            java.util.List<String> files=provider.listFilesChecked(folder);
            if(files==null || files.size()>4096 || files.contains(path)) return 0;
            return isEnabled(ctx) && isPCloudConfigured(ctx) && provider.uploadJson(path,payload) ? 1 : 0;
        } catch(Exception unavailable) { return 0; }
    }

    /**
     * One opt-in cloud transport for the ALREADY verified symbolic laboratories.
     * Immutable, content-addressed files avoid overwriting versions from another
     * device. Remote downloads are quarantined; only the owner's explicit,
     * independently validated restoration can make them available for use.
     */
    static int syncVerifiedSkillArchives(Context ctx, PCloudProvider provider) {
        if (!isEnabled(ctx) || !isPCloudConfigured(ctx)) return 0;
        java.util.List<String> available;
        try { available = provider.listFilesChecked(SkillCloudArchive.ROOT); }
        catch (Exception notAvailable) { return 0; } // Never infer an empty cloud
        if (available == null || available.size() > 256) return 0;
        int moved = 0;
        File folder = new File(ctx.getNoBackupFilesDir(), "autonomy");
        File inboxFolder = new File(folder, "cloud-inbox");
        String[][] catalogs = {
            {SkillCloudArchive.TOOLS, "tools.json"},
            {SkillCloudArchive.INDUCTIVE, "inductive-skills.json"}
        };
        for (String[] item : catalogs) {
            File active = new File(folder, item[1]);
            File inbox = new File(inboxFolder, item[1]);
            try {
                if (active.isFile()) {
                    String payload = new salve.core.autonomy.FileToolStateStore(active).read();
                    // No backup of an empty laboratory or a rejected/corrupt file.
                    com.google.gson.JsonObject record = com.google.gson.JsonParser.parseString(payload).getAsJsonObject();
                    com.google.gson.JsonObject learned = record.getAsJsonObject(
                            SkillCloudArchive.TOOLS.equals(item[0]) ? "tools" : "skills");
                    if (learned == null || learned.size() == 0) continue;
                    String digest = SkillCloudArchive.sha256(payload);
                    boolean uploaded = false;
                    for (String remote : available) {
                        if (SkillCloudArchive.recognizedPath(remote)
                                && remote.startsWith(SkillCloudArchive.ROOT + "/" + item[0] + "-")
                                && remote.endsWith("-" + digest + ".json")) {
                            uploaded = true; break;
                        }
                    }
                    if (!uploaded) {
                        long at = System.currentTimeMillis();
                        String envelope = SkillCloudArchive.pack(item[0], payload, at);
                        String path = SkillCloudArchive.ROOT + "/" + item[0]
                                + "-" + at + "-" + digest + ".json";
                        if (provider.uploadJson(path, envelope)) {
                            available.add(path);
                            moved++;
                        }
                    }
                } else if (!active.exists() && !inbox.exists()) {
                    java.util.List<String> possible = SkillCloudArchive.candidates(item[0], available);
                    // Up to three recent, bounded attempts. Never search arbitrary cloud files.
                    for (int i = 0; i < possible.size() && i < 3; i++) {
                        String path = possible.get(i);
                        byte[] data = provider.downloadBounded(path, SkillCloudArchive.MAX_ARCHIVE_BYTES);
                        if (data == null || data.length == 0) continue;
                        try {
                            String envelope = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                                    .decode(java.nio.ByteBuffer.wrap(data)).toString();
                            if (SkillCloudArchive.stageIfMissing(active, inbox, envelope, path)) {
                                moved++; break;
                            }
                        } catch (Exception rejected) { /* Invalid cloud data remains inert. */ }
                    }
                }
            } catch (Exception invalidLocal) {
                // Do not delete or overwrite a corrupt, incompatible or private local registry.
            }
        }
        return moved;
    }

    /**
     * El texto entero de sus cuentos (inventados y leídos) va en files/library: el índice
     * (mind/stories.json) ya se sincroniza, y sin esto, al reinstalar sabría los títulos pero no
     * podría contarlos. Sube los que no estén subidos y baja los que falten, con los nombres que
     * dice el índice (y sus versiones anteriores).
     */
    static int syncLibrary(Context ctx, PCloudProvider provider, android.content.SharedPreferences prefs) {
        File index = new File(ctx.getNoBackupFilesDir(), "mind/stories.json");
        if (!index.isFile()) return 0;
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        try {
            com.google.gson.JsonArray list = com.google.gson.JsonParser.parseString(
                    new String(java.nio.file.Files.readAllBytes(index.toPath()), StandardCharsets.UTF_8)).getAsJsonArray();
            for (com.google.gson.JsonElement e : list) {
                com.google.gson.JsonObject o = e.getAsJsonObject();
                if (o.has("file") && o.get("file").isJsonPrimitive()) names.add(o.get("file").getAsString());
                if (o.has("earlier") && o.get("earlier").isJsonArray())
                    for (com.google.gson.JsonElement f : o.getAsJsonArray("earlier")) if (f.isJsonPrimitive()) names.add(f.getAsString());
            }
        } catch (Exception unreadable) { return 0; }
        File dir = new File(ctx.getFilesDir(), "library");
        int moved = 0;
        for (String name : names) {
            if (!REGEX_1.matcher(name).matches()) continue; // solo nombres que pone ella: nada de rutas
            File local = new File(dir, name);
            String remote = ROOT + "/library/" + name;
            try {
                if (local.isFile()) {
                    if (prefs.getBoolean("up:" + remote, false)) continue;
                    if (provider.uploadFile(remote, local)) { prefs.edit().putBoolean("up:" + remote, true).apply(); moved++; }
                } else {
                    byte[] bytes = provider.downloadBounded(remote, 4 * 1024 * 1024);
                    if (bytes == null || bytes.length == 0) continue;
                    if (!dir.isDirectory() && !dir.mkdirs()) continue;
                    File tmp = new File(dir, name + ".tmp");
                    java.nio.file.Files.write(tmp.toPath(), bytes);
                    java.nio.file.Files.move(tmp.toPath(), local.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    prefs.edit().putBoolean("up:" + remote, true).apply();
                    moved++;
                }
            } catch (Exception skip) { /* el siguiente */ }
        }
        return moved;
    }

    /** Legacy untyped chat/telemetry entry point. Keep raw conversation and diagnostics local. */
    public static void enqueue(Context ctx, String jsonPayload) { }

    public static void enqueueStandard(Context ctx, String type, String content, Integer emotion) { }

    /** Photo transfer needs a separate per-photo user grant; general memory consent never authorizes it. */
    public static void enqueueVisual(Context ctx, VisualMemoryRecord record) { }
    public static void enqueueArchivedPhotos(Context ctx) { }

    private static final Object FLUSH_LOCK = new Object();

    /** FIFO bound outbox; no automatic sending of old, unbound, failed or revoked rows. */
    public static int flush(Context ctx, int maxBatch) {
        CloudOutboxPolicy.Grant grant = currentGrant(ctx);
        if (grant == null || CloudOutboxPolicy.batchSize(maxBatch) == 0) return 0;
        synchronized (FLUSH_LOCK) {
            if (!current(ctx, grant)) return 0;
            PCloudProvider provider = new PCloudProvider(ctx);
            if (!provider.isConfigured()) return 0;
            int sent = 0;
            long deadline = android.os.SystemClock.elapsedRealtime() + 60000L;
            try {
                if (!grant.scope.equals(provider.scope())) return 0;
                SyncEventDao dao = MemoriaDatabase.getInstance(ctx).syncEventDao();
                for (SyncEventEntity e : dao.getAuthorizedPending(grant.prefix(), CloudOutboxPolicy.MAX_TRIES,
                        CloudOutboxPolicy.batchSize(maxBatch))) {
                    if (!current(ctx, grant) || !provider.isCurrentAuthorization()
                            || android.os.SystemClock.elapsedRealtime() >= deadline) break;
                    String path = ROOT + "/events/" + e.createdAt + "-" + sha256(e.payload.getBytes(StandardCharsets.UTF_8)) + ".json";
                    CloudOutboxPolicy.Outcome outcome = CloudOutboxPolicy.send(grant, currentGrant(ctx),
                            () -> current(ctx, grant) && provider.isCurrentAuthorization(), e.tries, e.payload,
                            () -> provider.uploadJson(path, e.payload),
                            success -> commitOutboxReceipt(ctx, grant, provider, dao, e, success));
                    if (outcome == CloudOutboxPolicy.Outcome.ACKNOWLEDGED) sent++;
                    if (outcome == CloudOutboxPolicy.Outcome.REVOKED) break;
                    if (outcome == CloudOutboxPolicy.Outcome.HELD) {
                        // An invalid row is retained for review, not retried. Terminal held status is visible below.
                        commitOutboxReceipt(ctx, grant, provider, dao, e, false);
                    }
                }
            } catch (Exception ex) { Log.w(TAG, "Envío no confirmado; se conservan los registros locales."); }
            return sent;
        }
    }

    private static synchronized boolean commitOutboxReceipt(Context ctx, CloudOutboxPolicy.Grant grant,
            PCloudProvider provider, SyncEventDao dao, SyncEventEntity event, boolean sent) {
        if (!current(ctx, grant) || !provider.isCurrentAuthorization()) return false;
        int n = sent ? dao.markAuthorizedSynced(event.id, event.tries, grant.receipt(event.id))
                : dao.incAuthorizedTries(event.id, event.tries, grant.receipt(event.id));
        return n == 1;
    }

    private static VisualMemoryRecord visualRecord(String payload) {
        com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(payload);
        if (!root.isJsonObject()) throw new IllegalArgumentException("Evento inválido");
        com.google.gson.JsonObject event = root.getAsJsonObject();
        if (!event.has("type")) return null;
        if (!event.get("type").isJsonPrimitive()) throw new IllegalArgumentException("Tipo de evento inválido");
        if (!"visual_memory".equals(event.get("type").getAsString())) return null;
        return VisualMemoryStore.validated(new com.google.gson.Gson().fromJson(event.get("visual_record"), VisualMemoryRecord.class));
    }

    public static boolean hasPending(Context context) {
        CloudOutboxPolicy.Grant grant = currentGrant(context);
        return grant != null && MemoriaDatabase.getInstance(context).syncEventDao()
                .authorizedPendingCount(grant.prefix(), CloudOutboxPolicy.MAX_TRIES) > 0;
    }

    /** Counts only; never returns private payload or account names. Call off the main thread. */
    public static String outboxStatus(Context ctx) {
        CloudOutboxPolicy.Grant grant = currentGrant(ctx);
        SyncEventDao dao = MemoriaDatabase.getInstance(ctx).syncEventDao();
        int eligible = grant == null ? 0 : dao.authorizedPendingCount(grant.prefix(), CloudOutboxPolicy.MAX_TRIES);
        return "Cola: " + eligible + " autorizados pendientes; "
                + Math.max(0, dao.unconfirmedCount() - eligible)
                + " retenidos sin envío (antiguos, revocados o reintentos agotados); "
                + dao.acknowledgedCount() + " con acuse local histórico. No se reenvían los retenidos automáticamente.";
    }

    public enum GraphUploadState { DISABLED, NOT_CONFIGURED, RESTORE_PENDING, NO_FILES, QUEUED, REJECTED }

    /** Rebuild from current Room rows rather than uploading an older file copied from cloud. */
    public static void uploadGrafoBundle(Context ctx) {
        salve.core.GrafoRecuerdos.generarVisual(ctx);
    }

    public static GraphUploadState uploadGrafoBundle(Context ctx, File graph, File index, File viewer) {
        // Derived documents may combine dates, photos, names and arbitrary private memories.
        // Generate/view locally only; a general record grant cannot export a whole graph.
        return GraphUploadState.DISABLED;
    }

    private static final String RESTORE_PREFS = "salve_memory_restore";
    private static final Object RESTORE_LOCK = new Object();
    private static final Object LOCAL_INDEX_LOCK = new Object();

    public static String memoryStatus(Context ctx) {
        if (!isPCloudConfigured(ctx)) return "pCloud sin conectar; consulto los recuerdos disponibles en este móvil.";
        if (!isEnabled(ctx)) return "pCloud en pausa; consulto la copia disponible en este móvil.";
        android.content.SharedPreferences prefs = ctx.getSharedPreferences(RESTORE_PREFS, Context.MODE_PRIVATE);
        return prefs.getString("status", "Recuperación de pCloud pendiente; la historia disponible puede estar incompleta.")
                + (prefs.getBoolean("snapshot_conflict", false) ? " Hay una revisión de respaldo en conflicto; se conservan ambas copias, sin sobrescribir." : "");
    }

    public static boolean memoryRestoreComplete(Context ctx) {
        return isEnabled(ctx) && isPCloudConfigured(ctx)
                && ctx.getSharedPreferences(RESTORE_PREFS, Context.MODE_PRIVATE).getBoolean("complete", false);
    }

    /** Legacy background requests cannot start a restoration. User requests call restoreNow. */
    public static void requestRestore(Context ctx) { }

    /** Explicit foreground request only; never applies an agent snapshot or copies permissions. */
    public static String restoreNow(Context ctx, java.util.function.BooleanSupplier cancelled,
                                    java.util.function.Consumer<String> progress) {
        CloudOutboxPolicy.Grant grant = currentGrant(ctx);
        if (grant == null || !verifiedOwner(ctx))
            return "Recuperación sin autorización vigente; confirma tu identidad y la cuenta.";
        final long identityGeneration = salve.core.identity.IdentityManager.get(ctx).session().generation();
        java.util.function.BooleanSupplier allowed = () -> current(ctx, grant)
                && verifiedOwner(ctx)
                && salve.core.identity.IdentityManager.get(ctx).session().generation() == identityGeneration
                && (cancelled == null || !cancelled.getAsBoolean());
        if (!allowed.getAsBoolean()) return "Recuperación detenida.";
        int restored = 0;
        RestoreBatch batch = null;
        for (int round = 0; round < 80 && allowed.getAsBoolean(); round++) {
            batch = restoreMemoryBatch(ctx, 150, grant, allowed);
            restored += batch.restored;
            if (!allowed.getAsBoolean()) break;
            if (progress != null && batch.more) progress.accept(memoryStatus(ctx));
            if (batch.retry || !batch.more) break;
        }
        if (!allowed.getAsBoolean()) return "Recuperación detenida; no se reanudará automáticamente.";
        String status = memoryStatus(ctx);
        return (restored > 0 ? restored + " recuerdos recuperados en esta sesión. "
                : batch != null && !batch.retry ? "No había nuevos recuerdos autorizados. " : "") + status;
    }

    private static final String MIND_REMOTE = ROOT + "/mind/salve_mind_v1.json";

    private static final String VIDA_REMOTE_DIR = ROOT + "/vida";
    private static final String VIDA_REMOTE = VIDA_REMOTE_DIR + "/vida.tsv";

    /**
     * Copia de Vida en pCloud. {@code null} = la cuenta responde y no hay copia;
     * IOException = no se pudo comprobar (sin conexión, sin cuenta o pausada). Fuera del hilo principal.
     */
    public static String fetchVida(Context ctx) throws java.io.IOException {
        if (!isEnabled(ctx) || !isPCloudConfigured(ctx)) throw new java.io.IOException("Nube pCloud no conectada o pausada");
        PCloudProvider provider = new PCloudProvider(ctx);
        boolean exists = false;
        for (String path : provider.listFilesChecked(VIDA_REMOTE_DIR)) if (path.endsWith("/vida.tsv")) exists = true;
        if (!exists) return null;
        byte[] bytes = provider.downloadBounded(VIDA_REMOTE, salve.core.vida.VidaService.MAX_CLOUD_BYTES);
        if (bytes == null) throw new java.io.IOException("No se pudo descargar la copia de Vida");
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** Sube el registro completo de Vida (verificado por checksum). Fuera del hilo principal. */
    public static boolean uploadVida(Context ctx, String content) {
        if (!isEnabled(ctx) || !isPCloudConfigured(ctx) || content == null) return false;
        return new PCloudProvider(ctx).uploadJson(VIDA_REMOTE, content);
    }

    /** Sube su mente (yo persistente y juego) si cambió desde la última copia. Fuera del hilo principal. */
    /** Historical API: disabled; permission for personal memory is never authority to move agent state. */
    public static boolean uploadMind(Context ctx) { return false; }
    public static boolean restoreMind(Context ctx) { return false; }
    public static boolean restoreMind(Context ctx, boolean force) { return false; }

    private static String sha256(byte[] bytes) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder out = new StringBuilder();
            for (byte b : hash) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    /** Empty means confirmed absent, not a failed download. No blind write on network failure. */
    private static String remoteRevision(PCloudProvider provider, String path, int max) throws java.io.IOException {
        if (!provider.listFilesChecked(path.substring(0, path.lastIndexOf('/'))).contains(path)) return "";
        byte[] remote = provider.downloadBounded(path, max);
        if (remote == null) throw new java.io.IOException("No se pudo comprobar la revisión remota");
        return sha256(remote);
    }
    private static void restoreStatus(Context ctx, String status, boolean complete) {
        ctx.getSharedPreferences(RESTORE_PREFS, Context.MODE_PRIVATE).edit()
                .putString("status", status).putBoolean("complete", complete).apply();
    }

    public static final class RestoreBatch {
        public final int restored;
        public final boolean retry, more;
        RestoreBatch(int restored, boolean retry) { this(restored, retry, false); }
        RestoreBatch(int restored, boolean retry, boolean more) { this.restored = restored; this.retry = retry; this.more = more; }
    }

    /** Restartable newest-first batches. Do not expose an older revision across an unresolved newer event. */
    /** Historic background API: no unattended restore. */
    public static RestoreBatch restoreMemoryBatch(Context ctx, int maxEvents) {
        return new RestoreBatch(0, false);
    }

    private static RestoreBatch restoreMemoryBatch(Context ctx, int maxEvents, CloudOutboxPolicy.Grant grant,
                                                   java.util.function.BooleanSupplier allowed) {
        if (!current(ctx, grant) || !allowed.getAsBoolean() || !isPCloudConfigured(ctx) || maxEvents <= 0)
            return new RestoreBatch(0, false);
        synchronized (RESTORE_LOCK) {
            int restored = 0, scanned = 0, pending = 0, errors = 0, invalid = 0, verified = 0;
            long deadline = android.os.SystemClock.elapsedRealtime() + 90000L;
            restoreStatus(ctx, "Recuperando recuerdos de pCloud…", false);
            try {
                PCloudProvider provider = new PCloudProvider(ctx);
                MemoriaDatabase db = MemoriaDatabase.getInstance(ctx);
                CloudMemoryImporter importer = new CloudMemoryImporter(db.recuerdoDao(), db.memorySyncStateDao());
                List<String> files = new java.util.ArrayList<>(provider.listFilesChecked(ROOT + "/events"));
                long listed = files.stream().filter(path -> path != null && path.endsWith(".json")).count();
                CloudMemoryImporter.orderRestorePaths(files);
                // Unexpected non-event files are not journal revisions.
                invalid += (int) (listed - files.size());
                if (!MemoryRevocationQueue.drain(db.memorySyncStateDao(),
                        (ids, rows) -> salve.core.MindRuntime.get(ctx).revokeMemorySources(ids, rows))) errors++;
                boolean newerUnresolved = invalid > 0;
                final String accountScope = provider.scope();
                if (!grant.scope.equals(accountScope) || !allowed.getAsBoolean()) return new RestoreBatch(0, false);
                java.util.Map<Long, java.util.List<String>> revisions = new java.util.LinkedHashMap<>();
                for (String path : files) revisions.computeIfAbsent(CloudMemoryImporter.timestampFromEventPath(path),
                        ignored -> new java.util.ArrayList<>()).add(path);
                for (java.util.List<String> group : revisions.values()) {
                    java.util.Map<String, String> staged = new java.util.LinkedHashMap<>();
                    java.util.List<String> unread = new java.util.ArrayList<>();
                    for (String remote : group) {
                        MemorySyncStateEntity receipt = db.memorySyncStateDao().get("remote_v2:" + accountScope + ":" + remote);
                        if (receipt == null) unread.add(remote);
                        else if (receipt.deleted) { invalid++; newerUnresolved = true; }
                        else verified++;
                    }
                    if (unread.isEmpty()) continue;
                    if (newerUnresolved || scanned >= maxEvents || android.os.SystemClock.elapsedRealtime() >= deadline
                            || !allowed.getAsBoolean() || !current(ctx, grant)) {
                        pending += unread.size(); continue;
                    }
                    // A timestamp tie is one revision window. Fetch all payloads before exposing any of it.
                    if (unread.size() > 256 || (scanned > 0 && scanned + unread.size() > maxEvents)) {
                        pending += unread.size();
                        if (unread.size() > 256) { invalid++; newerUnresolved = true; }
                        else scanned = maxEvents;
                        continue;
                    }
                    for (String remote : unread) {
                        if (android.os.SystemClock.elapsedRealtime() >= deadline || !allowed.getAsBoolean() || !current(ctx, grant)) { newerUnresolved = true; errors++; break; }
                        scanned++;
                        byte[] bytes = provider.downloadBounded(remote, 256 * 1024);
                        if (bytes == null) { errors++; newerUnresolved = true; break; }
                        String filename = remote.substring(remote.lastIndexOf('/') + 1);
                        String suffix = filename.substring(filename.indexOf('-') + 1, filename.length() - 5);
                        if (suffix.matches("[a-f0-9]{64}") && !suffix.equals(sha256(bytes))) {
                            errors++; newerUnresolved = true; break;
                        }
                        String raw = new String(bytes, StandardCharsets.UTF_8);
                        try { com.google.gson.JsonParser.parseString(raw).getAsJsonObject(); }
                        catch (RuntimeException corrupt) { invalid++; newerUnresolved = true; break; }
                        staged.put(remote, raw);
                    }
                    if (newerUnresolved) { pending += unread.size(); continue; }
                    // Delete before other events at the same timestamp; tombstones win ties.
                    unread.sort(java.util.Comparator.comparingInt(path -> {
                        com.google.gson.JsonObject event = com.google.gson.JsonParser.parseString(staged.get(path)).getAsJsonObject();
                        return event.has("type") && event.get("type").isJsonPrimitive()
                                && "profile_delete".equals(event.get("type").getAsString()) ? 0 : 1;
                    }));
                    for (String remote : unread) {
                    if (newerUnresolved || !allowed.getAsBoolean() || !provider.isCurrentAuthorization()) { pending++; newerUnresolved = true; continue; }
                    String receiptKey = "remote_v2:" + accountScope + ":" + remote;
                    String payload = staged.get(remote);
                    long createdAt = CloudMemoryImporter.timestampFromEventPath(remote);
                    try {
                        // Old raw chat, photos, derived agent state and other unapproved types stay remote.
                        if (!CloudOutboxPolicy.allowedPayload(payload)) {
                            invalid++;
                            newerUnresolved = true;
                            pending++;
                            continue;
                        }
                        // Capture exact live Room IDs BEFORE applying a cloud tombstone.
                        // Revoke only those sources afterward: an incomplete cloud restore
                        // is not proof that other missing episode IDs were deleted.
                        final java.util.List<salve.data.db.RecuerdoEntity> revokedRows = new java.util.ArrayList<>();
                        final java.util.concurrent.atomic.AtomicReference<java.util.List<Integer>> revokedIds =
                                new java.util.concurrent.atomic.AtomicReference<>(java.util.Collections.emptyList());
                        final boolean[] changed = {false};
                        if (!allowed.getAsBoolean() || !provider.isCurrentAuthorization()) { pending++; newerUnresolved = true; continue; }
                        db.runInTransaction(() -> {
                            if (!allowed.getAsBoolean() || !provider.isCurrentAuthorization()) throw new java.util.concurrent.CancellationException();
                            // Snapshot the exact affected rows in the SAME Room transaction
                            // as the accepted tombstone: concurrent profile updates must not
                            // change which source IDs are revoked.
                            revokedIds.set(CloudMemoryImporter.profileDeletionIds(payload, db.recuerdoDao()));
                            if (!revokedIds.get().isEmpty()) revokedRows.addAll(db.recuerdoDao().porIds(revokedIds.get()));
                            changed[0] = importer.ingest(payload, createdAt);
                            if (changed[0] && !revokedRows.isEmpty())
                                MemoryRevocationQueue.enqueue(db.memorySyncStateDao(), revokedRows, createdAt);
                            if (db.syncEventDao().countExact(createdAt, payload) == 0) {
                                SyncEventEntity event = new SyncEventEntity();
                                event.payload = payload; event.createdAt = createdAt; event.tries = -1;
                                db.syncEventDao().insert(event);
                            }
                            if (!allowed.getAsBoolean() || !provider.isCurrentAuthorization()) throw new java.util.concurrent.CancellationException();
                            db.memorySyncStateDao().put(MemorySyncStateEntity.of(receiptKey, createdAt, false));
                        });
                        if (changed[0] && !revokedIds.get().isEmpty())
                            salve.core.GrafoRecuerdos.invalidateAfterDeletion(ctx);
                        if (changed[0] && !revokedIds.get().isEmpty()
                                && !MemoryRevocationQueue.drain(db.memorySyncStateDao(),
                                        (ids, rows) -> salve.core.MindRuntime.get(ctx).revokeMemorySources(ids, rows))) {
                            errors++;
                            Log.w(TAG, "La nube confirmó el borrado, pero quedaron fuentes derivadas por reconciliar.");
                        }
                        restored++; verified++;
                    } catch (com.google.gson.JsonParseException | IllegalArgumentException invalidData) {
                        // Retain a rejection receipt. Do not expose older profiles until this newer revision is reconciled.
                        db.memorySyncStateDao().put(MemorySyncStateEntity.of(receiptKey, createdAt, true));
                        invalid++;
                        newerUnresolved = true;
                    } catch (Exception unavailable) { errors++; newerUnresolved = true; }
                }
                }
                if (!allowed.getAsBoolean() || !current(ctx, grant)) return new RestoreBatch(restored, false);
                boolean complete = pending == 0 && errors == 0 && invalid == 0;
                restoreStatus(ctx, "pCloud: " + verified + " de " + files.size() + " eventos recuperados. "
                        + (complete ? "Historial de eventos disponible hasta la última sincronización."
                        : pending + " pendientes; " + errors + " sin descargar; " + invalid + " no legibles. La historia puede estar incompleta."), complete);
                if (complete && restored > 0) salve.core.GrafoRecuerdos.generarVisual(ctx);
                // Invalid newer entries need explicit reconciliation, not an infinite immediate loop.
                return new RestoreBatch(restored, errors > 0, pending > 0 && !newerUnresolved);
            } catch (Exception failure) {
                restoreStatus(ctx, "No pude recuperar pCloud. " + PCloudProvider.safeFailure(failure)
                        + " Los recuerdos locales se conservan.", false);
                return new RestoreBatch(restored, true);
            }
        }
    }

    /** Repair journals downloaded by older app versions, including while offline. */
    public static void indexLocalJournal(Context ctx) {
        // Cleanup is local, including when network consent is paused.
        MemoryRevocationQueue.drain(MemoriaDatabase.getInstance(ctx).memorySyncStateDao(),
                (ids, rows) -> salve.core.MindRuntime.get(ctx).revokeMemorySources(ids, rows));
        synchronized (LOCAL_INDEX_LOCK) {
            MemoriaDatabase db = MemoriaDatabase.getInstance(ctx);
            MemorySyncStateEntity cursor = db.memorySyncStateDao().get("local_cursor_v1");
            long after = cursor == null ? 0 : cursor.updatedAt;
            CloudMemoryImporter importer = new CloudMemoryImporter(db.recuerdoDao(), db.memorySyncStateDao());
            while (!Thread.currentThread().isInterrupted()) {
                List<SyncEventEntity> page = db.syncEventDao().pageAfter(after, 200);
                if (page.isEmpty()) return;
                for (SyncEventEntity event : page) {
                    db.runInTransaction(() -> {
                        try { importer.ingest(event.payload, event.createdAt, false); }
                        catch (com.google.gson.JsonParseException | IllegalArgumentException invalidData) {
                            Log.w(TAG, "Evento antiguo no legible; se conserva el original");
                        }
                        db.memorySyncStateDao().put(MemorySyncStateEntity.of("local_cursor_v1", event.id, false));
                    });
                    after = event.id;
                }
            }
        }
    }

    /** Compatibility entry point; no implicit recovery. */
    public static int restoreEvents(Context ctx, int maxEvents) { return 0; }

    /** Capture at the controller/store entry, before a queued write can outlive its owner session. */
    public static CloudOutboxPolicy.Capture capturePersistence(Context ctx, CloudOutboxPolicy.Purpose purpose) {
        if (ctx == null) return null;
        long generation = salve.core.identity.IdentityManager.get(ctx).session().generation();
        boolean owner = verifiedOwner(ctx);
        CloudOutboxPolicy.Grant grant = currentGrant(ctx);
        return CloudOutboxPolicy.capture(grant, generation, owner
                && generation == salve.core.identity.IdentityManager.get(ctx).session().generation(), purpose);
    }

    private static boolean currentCapture(Context ctx, CloudOutboxPolicy.Capture capture,
                                          CloudOutboxPolicy.Purpose purpose, String payload, long time) {
        if (capture == null || !current(ctx, capture.grant())) return false;
        long generation = salve.core.identity.IdentityManager.get(ctx).session().generation();
        boolean owner = verifiedOwner(ctx);
        return generation == salve.core.identity.IdentityManager.get(ctx).session().generation()
                && CloudOutboxPolicy.permittedForCapture(capture,currentGrant(ctx),generation,owner,purpose,payload,time);
    }

    public static void enqueueMemory(Context ctx, RecuerdoEntity record, CloudOutboxPolicy.Capture capture) {
        if (record == null || capture == null) return;
        com.google.gson.JsonObject payload = com.google.gson.JsonParser.parseString(CloudMemoryImporter.serialize(record)).getAsJsonObject();
        payload.remove("emotion"); payload.remove("intensity");
        enqueueStable(ctx,capture,CloudOutboxPolicy.Purpose.PERSONAL_MEMORY,payload.toString(),record.timestamp);
    }

    public static void enqueueProfileDeletion(Context ctx, String category, long time, CloudOutboxPolicy.Capture capture) {
        if (capture == null) return;
        com.google.gson.JsonObject event = new com.google.gson.JsonObject();
        event.addProperty("type","profile_delete");
        event.addProperty("category",category);
        event.addProperty("time_ms",time);
        enqueueStable(ctx,capture,CloudOutboxPolicy.Purpose.PROFILE_DELETION,event.toString(),time);
    }

    private static void enqueueStable(Context ctx, CloudOutboxPolicy.Capture capture,
                                      CloudOutboxPolicy.Purpose purpose, String payload, long time) {
        if (!currentCapture(ctx,capture,purpose,payload,time)) return;
        CloudOutboxPolicy.Grant grant = capture.grant();
        MemoriaDatabase db = MemoriaDatabase.getInstance(ctx);
        final boolean[] added = {false};
        db.runInTransaction(() -> {
            if (!currentCapture(ctx,capture,purpose,payload,time)) return;
            SyncEventDao dao = db.syncEventDao();
            if (dao.countExact(time,payload)>0 || dao.authorizedPendingCount(grant.prefix(),CloudOutboxPolicy.MAX_TRIES)
                    >= CloudOutboxPolicy.MAX_PENDING) return;
            SyncEventEntity event = new SyncEventEntity();
            event.payload=payload; event.createdAt=time; event.tries=0;
            event.id=dao.insert(event);
            String key=grant.receipt(event.id);
            if (!currentCapture(ctx,capture,purpose,payload,time)) {
                dao.delete(event); // only this uncommitted outbox copy; canonical memory remains local
                return;
            }
            db.memorySyncStateDao().put(MemorySyncStateEntity.of(key,time,false));
            if (!currentCapture(ctx,capture,purpose,payload,time)) {
                db.memorySyncStateDao().remove(key);
                dao.delete(event);
                return;
            }
            added[0]=true;
        });
        if (added[0] && current(ctx,grant)) try { SyncWorker.enqueueWhenOnline(ctx); }
        catch (RuntimeException unavailable) { Log.w(TAG,"Evento conservado localmente; sincronización no programada"); }
    }

    public static void enqueueExistingProfiles(Context ctx) { }
    public static boolean enqueueExistingMemories(Context ctx) { return false; }
    public static int restoreCoreMemory(Context ctx, int maxEvents) { return 0; }
    public static boolean restoreTextArtifact(Context ctx, String remotePath, File localTarget) { return false; }

    private static void uploadAsync(PCloudProvider provider, File file, String remotePath) {
        executeOn(UPLOADER, () -> {
            boolean ok = provider.uploadFile(remotePath, file);
            Log.d(TAG, "pCloud " + remotePath + ": " + (ok ? "VERIFIED" : "FAIL"));
        });
    }

    /**
     * Antes cada evento y cada archivo abrían su propio hilo: los eventos podían guardarse
     * desordenados y una versión vieja de un archivo podía terminar de subirse después de la nueva.
     * Ahora hay una cola para eventos y otra para subidas, ambas en orden.
     */
    private static final java.util.concurrent.ExecutorService EVENT_WRITER = serialDaemon("salve-cloud-eventos");
    private static final java.util.concurrent.ExecutorService UPLOADER = serialDaemon("salve-cloud-subidas");

    private static java.util.concurrent.ExecutorService serialDaemon(String name) {
        return new java.util.concurrent.ThreadPoolExecutor(1,1,0L,java.util.concurrent.TimeUnit.MILLISECONDS,
                new java.util.concurrent.ArrayBlockingQueue<>(8), r -> { Thread t = new Thread(r,name); t.setDaemon(true); return t; });
    }

    private static void executeOn(java.util.concurrent.ExecutorService queue, Runnable task) {
        try { queue.execute(task); }
        catch (java.util.concurrent.RejectedExecutionException closed) { Log.w(TAG, "Solicitud remota retenida: cola ocupada"); }
    }

    private static File firstExisting(File a, File b) {
        if (a != null && a.exists()) return a;
        if (b != null && b.exists()) return b;
        return null;
    }
}
