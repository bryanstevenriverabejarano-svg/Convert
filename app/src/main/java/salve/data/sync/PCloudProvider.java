package salve.data.sync;

import android.content.Context;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** pCloud-backed remote store. Upload success is acknowledged only after a remote checksum matches. */
public final class PCloudProvider implements CloudProvider {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.pcloud\\.com");

    private final Context context;
    private final OkHttpClient client;
    private final PCloudCredentialStore.Credentials pinned;
    private final CloudOutboxPolicy.Grant pinnedGrant;
    private volatile String scope;
    private static final java.util.Set<okhttp3.Call> ACTIVE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.atomic.AtomicLong AUTH_GENERATION = new java.util.concurrent.atomic.AtomicLong();
    private final long generation = AUTH_GENERATION.get();
    static void cancelSync() { AUTH_GENERATION.incrementAndGet(); for (okhttp3.Call call : ACTIVE) call.cancel(); }

    public PCloudProvider(Context context) {
        this.context = context.getApplicationContext();
        this.pinned = PCloudCredentialStore.load(this.context);
        this.pinnedGrant = CloudSyncManager.currentGrant(this.context);
        this.client = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(40, TimeUnit.SECONDS)
                .writeTimeout(40, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false)
                .build();
    }

    @Override
    public boolean isConfigured() {
        return PCloudCredentialStore.load(context) != null;
    }

    /** Called by the OAuth completion flow; token is encrypted locally and never belongs in source control. */
    public static void configureOAuth(Context context, String accessToken, String apiHost) {
        configureOAuth(context, accessToken, apiHost, () -> false);
    }
    public static void configureOAuth(Context context, String accessToken, String apiHost, java.util.function.BooleanSupplier cancelled) {
        salve.core.identity.SessionIdentity session = salve.core.identity.IdentityManager.get(context).session();
        long ownerGeneration = session.generation();
        java.util.function.BooleanSupplier active = () -> cancelled != null && !cancelled.getAsBoolean()
                && CloudSyncManager.verifiedOwner(context) && ownerGeneration == session.generation();
        if (!active.getAsBoolean()) throw new java.util.concurrent.CancellationException();
        String host = PCloudCredentialStore.normalizeHost(apiHost);
        String account;
        try { account = new PCloudProvider(context).accountId(new Credentials(accessToken, host)); }
        catch (java.io.IOException failure) { throw new IllegalStateException(safeFailure(failure)); }
        if (!active.getAsBoolean()) throw new java.util.concurrent.CancellationException();
        String bound = PCloudCredentialStore.boundAccount(context);
        if (bound != null && !bound.equals(host + ":" + account))
            throw new IllegalStateException("Otra cuenta pCloud: no se mezclan recuerdos ni se cambia la cuenta de esta instalación.");
        // Reconnecting this verified account pauses the old grant. No remote operation is made under a new consent.
        CloudSyncManager.setEnabled(context, false, false);
        synchronized (session) {
            if (!active.getAsBoolean()) throw new java.util.concurrent.CancellationException();
            PCloudCredentialStore.save(context, accessToken, host, account);
        }
    }

    /** Authenticated read; a stored token alone is not a successful connection check. */
    public String checkConnection() throws java.io.IOException {
        return checkConnection(credentials());
    }
    private String checkConnection(Credentials c) throws java.io.IOException {
        String account = accountId(c);
        PCloudCredentialStore.bindAccount(context, c.host, account);
        return "Conexión autenticada con pCloud comprobada. "
                + (c.host.equals("eapi.pcloud.com") ? "Región europea." : "Región de Estados Unidos.")
                + " La recuperación de recuerdos se muestra por separado.";
    }
    private String accountId(Credentials c) throws java.io.IOException {
        if (c == null) throw new ApiFailure("No hay una autorización legible. Vuelve a conectar pCloud.");
        try {
            JsonObject response = json(new Request.Builder().url(api(c, "userinfo"))
                    .header("Authorization", "Bearer " + c.token).get().build(), c, false);
            requireOk(response);
            String id = response.has("userid") ? response.get("userid").getAsString() : "";
            if (!id.matches("[1-9][0-9]{0,20}")) throw new ApiFailure("pCloud no confirmó la cuenta.");
            return id;
        } catch (java.io.IOException failure) { throw failure; }
        catch (Exception failure) { throw new ApiFailure("La respuesta de pCloud no es válida."); }
    }

    static final class ApiFailure extends java.io.IOException { ApiFailure(String message) { super(message); } }
    static void requireOk(JsonObject response) throws java.io.IOException {
        if (response == null || !response.has("result")) throw new ApiFailure("pCloud devolvió una respuesta incompleta.");
        int code = response.get("result").getAsInt();
        if (code == 0) return;
        if (code == 1000 || code == 2000) throw new ApiFailure("La autorización de pCloud no es válida o ha caducado. Vuelve a conectar la cuenta.");
        if (code == 2003) throw new ApiFailure("pCloud denegó el acceso a la carpeta de recuerdos.");
        if (code == 4000) throw new ApiFailure("pCloud ha limitado temporalmente las conexiones. Inténtalo más tarde.");
        throw new ApiFailure("pCloud devolvió el error " + code + ".");
    }
    public static String safeFailure(Exception failure) {
        if (failure instanceof ApiFailure) return failure.getMessage();
        if (failure instanceof java.net.SocketTimeoutException || failure instanceof java.io.InterruptedIOException)
            return "pCloud no respondió a tiempo.";
        if (failure instanceof java.net.UnknownHostException) return "No se pudo resolver el servidor de pCloud; revisa Internet o el DNS.";
        return "No se pudo completar la conexión con pCloud. Revisa Internet y comprueba la cuenta desde Nube pCloud.";
    }

    @Override
    public boolean uploadJson(String remotePath, String jsonPayload) {
        if (jsonPayload == null) return false;
        String normalized;
        try { normalized = normalizeRemotePath(remotePath); } catch (RuntimeException bad) { return false; }
        if (!("/Salve/vida/vida.tsv".equals(normalized)
                || (isEventPath(normalized) && CloudOutboxPolicy.allowedOutboundPayload(jsonPayload)))) return false;
        try {
            File tmp = File.createTempFile("salve-cloud-", ".json", context.getCacheDir());
            try {
                java.nio.file.Files.write(tmp.toPath(), jsonPayload.getBytes(StandardCharsets.UTF_8));
                return uploadAllowedFile(normalized, tmp);
            } finally {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean uploadFile(String remotePath, File file) { return false; }
    private static boolean isEventPath(String path) {
        return path.matches("/Salve/events/[0-9]{1,19}-[a-zA-Z0-9_-]{1,96}\\.json");
    }
    private boolean uploadAllowedFile(String remotePath, File file) {
        Credentials c = credentials();
        if (c == null || file == null || !file.isFile()) return false;
        try {
            String normalized = normalizeRemotePath(remotePath);
            String folder = parent(normalized);
            String filename = normalized.substring(normalized.lastIndexOf('/') + 1);
            if (!ensureFolderTree(c, folder)) return false;

            HttpUrl url = api(c, "uploadfile").newBuilder()
                    .addQueryParameter("path", folder)
                    .addQueryParameter("filename", filename)
                    .addQueryParameter("nopartial", "1")
                    .build();
            RequestBody fileBody = RequestBody.create(file, MediaType.parse("application/octet-stream"));
            RequestBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("file", filename, fileBody)
                    .build();
            JsonObject uploaded = json(new Request.Builder().url(url)
                    .header("Authorization", "Bearer " + c.token)
                    .post(body).build(), c);
            if (!ok(uploaded)) return false;

            JsonArray metadata = uploaded.getAsJsonArray("metadata");
            if (metadata == null || metadata.size() == 0) return false;
            JsonObject meta = metadata.get(0).getAsJsonObject();
            long fileId = meta.get("fileid").getAsLong();

            JsonObject checksum = json(authenticatedGet(c, "checksumfile",
                    "fileid", Long.toString(fileId)), c);
            if (!ok(checksum)) return false;
            String remote = checksum.has("sha256") ? checksum.get("sha256").getAsString() :
                    checksum.has("sha1") ? checksum.get("sha1").getAsString() : null;
            String algorithm = checksum.has("sha256") ? "SHA-256" : "SHA-1";
            return remote != null && remote.equalsIgnoreCase(digest(file, algorithm)) && authorized(c);
        } catch (Exception e) {
            return false;
        }
    }

    public List<String> listFiles(String folderPath) {
        try { return listFilesChecked(folderPath); }
        catch (java.io.IOException failure) { return Collections.emptyList(); }
    }

    /** A disconnected account must not be confused with an empty history. */
    public List<String> listFilesChecked(String folderPath) throws java.io.IOException {
        Credentials c = credentials();
        if (c == null) throw new java.io.IOException("pCloud sin conectar");
        try {
            String normalized = normalizeRemotePath(folderPath);
            if (!"/Salve/events".equals(normalized) && !"/Salve/vida".equals(normalized)) throw new ApiFailure("Carpeta no autorizada");
            JsonObject result = json(authenticatedGet(c, "listfolder", "path", normalized), c);
            if (result != null && result.has("result") && result.get("result").getAsInt() == 2005)
                return Collections.emptyList();
            requireOk(result);
            if (!ok(result) || !result.has("metadata") || !result.getAsJsonObject("metadata").has("contents"))
                throw new java.io.IOException("No se pudo consultar pCloud; revisa la conexión y la cuenta");
            JsonArray contents = result.getAsJsonObject("metadata").getAsJsonArray("contents");
            List<String> paths = filePaths(normalized, contents);
            int expected = 0;
            for (com.google.gson.JsonElement entry : contents) {
                JsonObject item = entry.getAsJsonObject();
                if (!item.has("isfolder") || !item.get("isfolder").getAsBoolean()) expected++;
            }
            if (paths.size() != expected || new java.util.HashSet<>(paths).size() != paths.size())
                throw new ApiFailure("Índice de pCloud incompleto o ambiguo.");
            return paths;
        } catch (java.io.IOException failure) { throw failure; }
        catch (Exception failure) { throw new java.io.IOException("No se pudo leer el índice de pCloud", failure); }
    }

    static List<String> filePaths(String folder, JsonArray contents) {
        List<String> paths = new ArrayList<>();
        if (contents == null) return paths;
        String base = normalizeRemotePath(folder);
        if (!base.endsWith("/")) base += "/";
        for (int i = 0; i < contents.size(); i++) {
            try {
                JsonObject item = contents.get(i).getAsJsonObject();
                if (item.has("isfolder") && item.get("isfolder").getAsBoolean()) continue;
                String path = item.has("path") ? item.get("path").getAsString()
                        : base + item.get("name").getAsString();
                path = normalizeRemotePath(path);
                if (path.startsWith(base) && !path.substring(base.length()).contains("/")) paths.add(path);
            } catch (RuntimeException invalid) { /* Ignore malformed entries, preserving valid siblings. */ }
        }
        return paths;
    }

    @Override
    public byte[] download(String remotePath) {
        return downloadBounded(remotePath, 16 * 1024 * 1024);
    }

    public byte[] downloadBounded(String remotePath, int maxBytes) {
        Credentials c = credentials();
        if (c == null || maxBytes < 1) return null;
        try {
            String normalized = normalizeRemotePath(remotePath);
            if (!isEventPath(normalized) && !"/Salve/vida/vida.tsv".equals(normalized)) return null;
            JsonObject link = json(authenticatedGet(c, "getfilelink", "path", normalized), c);
            if (!ok(link)) return null;
            HttpUrl downloadUrl = downloadUrl(link);
            if (downloadUrl == null) return null;
            // The signed content URL does not need our bearer token. Binary photos must not
            // use gettextfile, which performs character-encoding conversion.
            Request request = new Request.Builder().url(downloadUrl).get().build();
            okhttp3.Call call = syncCall(request, c);
            try (Response response = call.execute()) {
                if (!response.isSuccessful() || response.body() == null) return null;
                if (response.body().contentLength() > maxBytes) return null;
                try (java.io.InputStream in = response.body().byteStream();
                     java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (out.size() > maxBytes - count || !authorized(c)) return null;
                        out.write(buffer, 0, count);
                    }
                    return authorized(c) ? out.toByteArray() : null;
                }
            } finally { ACTIVE.remove(call); }
        } catch (Exception e) {
            return null;
        }
    }

    static HttpUrl downloadUrl(JsonObject link) {
        try {
            JsonArray hosts = link.getAsJsonArray("hosts");
            if (hosts == null || hosts.size() == 0) return null;
            String host = hosts.get(0).getAsString().toLowerCase(Locale.ROOT);
            String path = link.get("path").getAsString();
            if (!REGEX_1.matcher(host).matches()
                    || !path.startsWith("/") || path.startsWith("//") || path.contains("\\")) return null;
            HttpUrl url = HttpUrl.get("https://" + host + path);
            return host.equals(url.host()) && url.port() == 443 ? url : null;
        } catch (RuntimeException invalid) { return null; }
    }

    private boolean ensureFolderTree(Credentials c, String folder) throws Exception {
        if ("/".equals(folder)) return true;
        String[] pieces = folder.substring(1).split("/");
        String current = "";
        for (String piece : pieces) {
            if (piece.isEmpty()) continue;
            current += "/" + piece;
            JsonObject result = json(authenticatedGet(c, "createfolderifnotexists", "path", current), c);
            if (!ok(result)) return false;
        }
        return true;
    }

    private Request authenticatedGet(Credentials c, String method, String key, String value) {
        HttpUrl url = api(c, method).newBuilder().addQueryParameter(key, value).build();
        return new Request.Builder().url(url).header("Authorization", "Bearer " + c.token).get().build();
    }

    private JsonObject json(Request request, Credentials c) throws Exception {
        return json(request, c, true);
    }
    private JsonObject json(Request request, Credentials c, boolean sync) throws Exception {
        okhttp3.Call call = sync ? syncCall(request, c) : client.newCall(request);
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) throw new ApiFailure("pCloud devolvió HTTP " + response.code() + ".");
            if (response.body() == null) throw new ApiFailure("pCloud devolvió una respuesta vacía.");
            final int max = 8 * 1024 * 1024;
            if (response.body().contentLength() > max) throw new ApiFailure("Índice pCloud demasiado grande.");
            try (java.io.InputStream in = response.body().byteStream(); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() > max - n || sync && !authorized(c)) throw new java.io.IOException("Respuesta no disponible");
                    out.write(buffer, 0, n);
                }
                if (sync && !authorized(c)) throw new java.io.IOException("Autorización cambiada");
                return JsonParser.parseString(out.toString("UTF-8")).getAsJsonObject();
            }
        } finally { ACTIVE.remove(call); }
    }

    private static boolean ok(JsonObject object) {
        return object != null && object.has("result") && object.get("result").getAsInt() == 0;
    }

    private static HttpUrl api(Credentials c, String method) {
        return HttpUrl.get("https://" + c.host + "/" + method);
    }

    private Credentials credentials() {
        PCloudCredentialStore.Credentials current = PCloudCredentialStore.load(context);
        if (pinned == null || current == null || !pinned.accessToken.equals(current.accessToken)
                || !pinned.apiHost.equals(current.apiHost)) return null;
        return new Credentials(pinned.accessToken, pinned.apiHost);
    }
    boolean isCurrentAuthorization() { return authorized(credentials()); }
    private boolean authorized(Credentials c) {
        return generation == AUTH_GENERATION.get() && c != null && pinned != null
                && c.token.equals(pinned.accessToken) && c.host.equals(pinned.apiHost)
                && CloudSyncManager.current(context, pinnedGrant);
    }
    synchronized String scope() throws java.io.IOException {
        Credentials c = credentials();
        if (!authorized(c)) throw new java.io.IOException("Sincronización pausada o cuenta cambiada");
        if (scope == null) {
            String id = accountId(c);
            if (!authorized(c)) throw new java.io.IOException("Autorización cambiada");
            PCloudCredentialStore.bindAccount(context, c.host, id);
            scope = c.host + ":" + id;
            if (!scope.equals(pinnedGrant.scope)) throw new java.io.IOException("Cuenta distinta del consentimiento");
        }
        return scope;
    }
    private okhttp3.Call syncCall(Request request, Credentials c) throws java.io.IOException {
        scope();
        if (!authorized(c)) throw new java.io.IOException("Sincronización pausada");
        okhttp3.Call call = client.newCall(request);
        ACTIVE.add(call);
        if (!authorized(c)) { call.cancel(); ACTIVE.remove(call); throw new java.io.IOException("Sincronización pausada"); }
        return call;
    }

    static String normalizeRemotePath(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("Ruta remota vacía");
        String value = path.trim().replace('\\', '/');
        if (!value.startsWith("/")) value = "/" + value;
        while (value.contains("//")) value = value.replace("//", "/");
        if (value.contains("/../") || value.endsWith("/..") || value.contains("/./") || value.endsWith("/.")) {
            throw new IllegalArgumentException("Ruta remota insegura");
        }
        return value;
    }

    private static String parent(String path) {
        int cut = path.lastIndexOf('/');
        return cut <= 0 ? "/" : path.substring(0, cut);
    }

    private static String digest(File file, String algorithm) throws Exception {
        MessageDigest md = MessageDigest.getInstance(algorithm);
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) md.update(buffer, 0, read);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
        return hex.toString();
    }

    private static final class Credentials {
        final String token;
        final String host;
        Credentials(String token, String host) { this.token = token; this.host = host; }
    }
}
