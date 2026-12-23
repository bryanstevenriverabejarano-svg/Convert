package salve.core.compute;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** One encrypted registry, excluded from backup; only settings UI writes it. */
public final class ComputeNodeStore {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^\\p{Cntrl}]{1,40}");

    private static final String PREFS = "salve_compute_nodes", ALIAS = "salve.compute.nodes.v1";
    private final SharedPreferences prefs;
    public ComputeNodeStore(Context context) { prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    public long revision() { return prefs.getLong("revision", 0); }
    public boolean enabled() { return prefs.getBoolean("enabled", false); }
    public void setEnabled(boolean enabled) { synchronized (ComputeNodeStore.class) {
        if (enabled && readRegistry().isEmpty()) throw new IllegalStateException("Añade un nodo primero");
        if (!prefs.edit().putBoolean("enabled", enabled).putLong("revision", revision() + 1).commit()) throw new IllegalStateException("No se pudo guardar el modo");
    } }
    public synchronized List<ComputeNode> load() {
        try { return readRegistry(); }
        catch (IllegalStateException unavailable) { return Collections.emptyList(); }
    }
    public synchronized boolean registryReadable() {
        try { readRegistry(); return true; } catch (IllegalStateException unavailable) { return false; }
    }
    private List<ComputeNode> readRegistry() { synchronized (ComputeNodeStore.class) {
        if (!prefs.contains("registry")) return Collections.emptyList();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, existingKey(), new GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
            String json = new String(cipher.doFinal(Base64.decode(prefs.getString("registry", ""), Base64.NO_WRAP)), StandardCharsets.UTF_8);
            List<ComputeNode> nodes = new ArrayList<>();
            for (JsonElement e : JsonParser.parseString(json).getAsJsonArray()) {
                JsonObject n = e.getAsJsonObject();
                nodes.add(new ComputeNode(n.get("id").getAsString(), n.get("name").getAsString(), n.get("endpoint").getAsString(), n.get("token").getAsString()));
                if (nodes.size() > ComputeRouter.MAX_NODES) throw new IllegalStateException();
            }
            return Collections.unmodifiableList(nodes);
        } catch (Exception unreadable) { throw new IllegalStateException("Registro cifrado inaccesible; se conservan los datos originales"); }
    } }
    public ComputeNode add(String name, String endpoint, String token) { synchronized (ComputeNodeStore.class) {
        List<ComputeNode> nodes = new ArrayList<>(readRegistry());
        ComputeNode node = new ComputeNode(UUID.randomUUID().toString(), name.trim(), endpoint, token.trim());
        if (nodes.size() >= ComputeRouter.MAX_NODES) throw new IllegalArgumentException("Máximo cuatro nodos");
        for (ComputeNode existing : nodes) if (existing.endpoint.equalsIgnoreCase(node.endpoint)) throw new IllegalArgumentException("Este servidor ya está registrado");
        nodes.add(node); save(nodes);
        return node;
    } }
    public void remove(String id) { synchronized (ComputeNodeStore.class) {
        List<ComputeNode> nodes = new ArrayList<>(readRegistry()); nodes.removeIf(n -> n.id.equals(id)); save(nodes);
        Set<String> disabled = new HashSet<>(prefs.getStringSet("disabled_ids", Collections.emptySet()));
        disabled.remove(id);
        prefs.edit().putStringSet("disabled_ids", disabled).remove("label_" + id).commit();
    } }

    /** Nodos que pueden recibir tareas: los registrados menos los que el dueño ha pausado. */
    public synchronized List<ComputeNode> loadActive() {
        Set<String> disabled = prefs.getStringSet("disabled_ids", Collections.emptySet());
        List<ComputeNode> active = new ArrayList<>();
        for (ComputeNode node : readRegistry()) if (!disabled.contains(node.id)) active.add(node);
        return Collections.unmodifiableList(active);
    }

    public boolean nodeEnabled(String id) {
        return !prefs.getStringSet("disabled_ids", Collections.emptySet()).contains(id);
    }

    /** Pausar un nodo cambia la revisión: una tarea en curso hacia él se detiene. */
    public void setNodeEnabled(String id, boolean enabled) { synchronized (ComputeNodeStore.class) {
        if (enabled) readRegistry(); // never re-enable a node whose registry is inaccessible
        Set<String> disabled = new HashSet<>(prefs.getStringSet("disabled_ids", Collections.emptySet()));
        if (enabled) disabled.remove(id); else disabled.add(id);
        if (!prefs.edit().putStringSet("disabled_ids", disabled).putLong("revision", revision() + 1).commit())
            throw new IllegalStateException("No se pudo guardar el cambio");
    } }

    /** Etiqueta de ubicación escrita por el dueño. Solo vive en este móvil; el nodo no la conoce. */
    public String locationLabel(String id) { return prefs.getString("label_" + id, ""); }

    public void setLocationLabel(String id, String label) {
        readRegistry();
        String value = label == null ? "" : label.trim();
        if (!value.isEmpty() && !REGEX_1.matcher(value).matches()) throw new IllegalArgumentException("Hasta 40 caracteres, sin saltos de línea");
        if (value.isEmpty()) prefs.edit().remove("label_" + id).apply();
        else prefs.edit().putString("label_" + id, value).apply();
    }
    private void save(List<ComputeNode> nodes) {
        try {
            JsonArray array = new JsonArray();
            for (ComputeNode n : nodes) {
                JsonObject o = new JsonObject(); o.addProperty("id", n.id); o.addProperty("name", n.name);
                o.addProperty("endpoint", n.endpoint); o.addProperty("token", n.token); array.add(o);
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
            String oldRegistry = prefs.getString("registry", null), oldIv = prefs.getString("iv", null);
            long previousRevision = revision();
            SharedPreferences.Editor edit = prefs.edit().putLong("revision", previousRevision + 1).putString("registry", Base64.encodeToString(cipher.doFinal(array.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP))
                    .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP));
            // Keep owned routing even with no nodes; removing the last one must never enable Gemini.
            if (!edit.commit()) {
                prefs.edit().putString("registry", oldRegistry).putString("iv", oldIv).putLong("revision", previousRevision).commit();
                throw new IllegalStateException();
            }
        } catch (Exception failure) { throw new IllegalStateException("No se pudo guardar el registro cifrado"); }
    }
    private static synchronized SecretKey existingKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        java.security.Key key = store.getKey(ALIAS, null);
        if (!(key instanceof SecretKey)) throw new IllegalStateException("Clave del registro inaccesible");
        return (SecretKey) key;
    }
    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        java.security.Key key = store.getKey(ALIAS, null); if (key instanceof SecretKey) return (SecretKey) key;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
