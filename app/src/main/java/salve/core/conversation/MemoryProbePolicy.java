package salve.core.conversation;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/**
 * A model may refine a read-only memory query, but it cannot silently search
 * an unrelated personal topic injected by a web page or other tool output.
 * The caller must separately enforce authenticated private-memory access.
 */
public final class MemoryProbePolicy {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(eres|unica|unico|identidad|tu mente|tu historia)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");

    private MemoryProbePolicy() { }

    /** Throws before reading memory when a proposed query is out of scope. */
    public static String scoped(String input, List<ChatMessage> history, String proposed) {
        String original = MemoryRecall.query(input, history);
        if (proposed == null || proposed.isEmpty()) return original;
        if (proposed.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT))
            throw new IllegalArgumentException("Consulta de memoria con caracteres de control");
        if (proposed.trim().isEmpty()) return original;
        String query = FastText.collapseSpaces(proposed.trim());
        if (query.length() < 3 || query.length() > 160
                || proposed.indexOf('\n') >= 0 || proposed.indexOf('\r') >= 0
                || query.contains("://") || query.contains("@")
                || query.contains("{") || query.contains("}")) {
            throw new IllegalArgumentException("Consulta de memoria fuera del formato permitido");
        }
        Set<String> allowed = terms(original);
        allowed.addAll(terms(input));
        // A new explicit topic does not authorize unrelated earlier turns.
        // For a bare continuation, at most the nearest previous USER message
        // supports the already-existing conversational scope.
        String normalizedInput = norm(input);
        String explicitScope = input;
        if (history != null && normalizedInput.matches("^(?:y )?(?:despues|luego|entonces)$")) {
            for (int i = history.size() - 1; i >= 0; i--) {
                ChatMessage m = history.get(i);
                if (m == null || m.getRole() != ChatMessage.Role.USER
                        || norm(m.getContent()).equals(normalizedInput)) continue;
                allowed.addAll(terms(m.getContent()));
                explicitScope = m.getContent();
                break;
            }
        }
        // Never introduce credential/financial/private identifiers by model refinement.
        Set<String> explicitWords = new HashSet<>(java.util.Arrays.asList(norm(explicitScope).split(" ")));
        for (String token : norm(query).split(" ")) {
            if ((token.matches("(?:contrasen|password|passwd|secret|bancar|cuent|credencial|token|clave|iban|tarjet|pin|dni|pasaport|direccion|domicilio|telefono|correo).*")
                    || token.matches("[0-9]+")) && !explicitWords.contains(token))
                throw new IllegalArgumentException("Consulta añade datos sensibles no solicitados");
        }
        if (REGEX_1.matcher(normalizedInput).matches()) {
            allowed.add("salve"); allowed.add("ident"); allowed.add("recue");
        }
        int overlap = 0;
        Set<String> proposedTerms = terms(query);
        for (String word : proposedTerms) if (allowed.contains(word)) overlap++;
        // A term from the original turn must anchor a refinement; most new
        // terms must not steer retrieval to an unrelated private topic.
        if (overlap == 0 || overlap * 2 < proposedTerms.size())
            throw new IllegalArgumentException("Consulta de memoria ajena al objetivo de este turno");
        return query;
    }
    private static Set<String> terms(String input) {
        Set<String> out = new HashSet<>();
        for (String word : norm(input).split(" ")) {
            if (word.length() < 4 || STOP.contains(word)) continue;
            out.add(word.substring(0, Math.min(5, word.length())));
        }
        return out;
    }
    private static String norm(String input) {
        return REGEX_2.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD))).replaceAll(" ").trim();
    }
    private static final Set<String> STOP = new HashSet<>(java.util.Arrays.asList(
            "quiero", "dime", "donde", "cuando", "porque", "puedes",
            "tengo", "tienes", "sobre", "esto", "esta", "este", "hacer",
            "sabes", "saber", "como", "para", "cual", "entre", "desde",
            "estas", "eres", "pero", "tambien", "otras", "cosas", "antes"));
}
