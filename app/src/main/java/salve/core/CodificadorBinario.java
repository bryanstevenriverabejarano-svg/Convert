package salve.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Versioned reversible encoding for legacy memory fields, NOT encryption. */
public class CodificadorBinario {
    private static final String PREFS_NAME = "salve_codigos_binarios";
    private static final String PREFIX = "texto_v2:";
    private static final Object LOCK = new Object();
    private final SharedPreferences prefs;

    public CodificadorBinario(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Legacy manual training remains supported, but never changes or aliases existing codes. */
    public void entrenar(String palabra, String binario) {
        if (palabra == null || palabra.isEmpty() || binario == null || !binario.matches("[0-9]+"))
            throw new IllegalArgumentException("Código legado inválido");
        synchronized (LOCK) {
            Map<String, ?> stored = prefs.getAll();
            if (stored.containsKey(palabra)) {
                if (!binario.equals(stored.get(palabra))) throw new IllegalArgumentException("Palabra ya codificada");
                return;
            }
            if (stored.containsValue(binario)) throw new IllegalArgumentException("Código legado ocupado");
            if (!prefs.edit().putString(palabra, binario).commit())
                throw new IllegalStateException("No se pudo guardar el código legado");
        }
    }

    /** New memory fields preserve exact UTF-8 text without mutating a shared dictionary. */
    public String codificar(String frase) { return encodeExact(frase); }

    static String encodeExact(String phrase) {
        if (phrase == null) throw new IllegalArgumentException("Texto ausente");
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(phrase.getBytes(StandardCharsets.UTF_8));
    }

    public String decodificar(String encoded) {
        if (encoded == null) return "[texto no disponible]";
        if (encoded.startsWith(PREFIX)) return decodeExact(encoded);
        synchronized (LOCK) {
            return decodeLegacy(encoded, prefs.getAll());
        }
    }

    static String decodeExact(String encoded) {
        try {
            return new String(Base64.getUrlDecoder().decode(encoded.substring(PREFIX.length())), StandardCharsets.UTF_8);
        } catch (RuntimeException invalid) { return "[texto no disponible]"; }
    }

    /** Old collisions cannot be recovered; mark ambiguity instead of inventing a word. */
    static String decodeLegacy(String encoded, Map<String, ?> stored) {
        Map<String, String> reverse = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        for (Map.Entry<String, ?> entry : stored.entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            String code = (String) entry.getValue();
            String previous = reverse.putIfAbsent(code, entry.getKey());
            if (previous != null && !previous.equals(entry.getKey())) ambiguous.add(code);
        }
        StringBuilder text = new StringBuilder();
        for (String token : encoded.split("-")) {
            if (text.length() > 0) text.append(' ');
            text.append(ambiguous.contains(token) ? "[código ambiguo]" : reverse.getOrDefault(token, "[desconocido]"));
        }
        return text.toString();
    }
}
