package salve.core.memory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/** Extrae términos útiles para recuperación léxica sin salir del dispositivo. */
public final class MemoryQueryTerms {
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "para", "pero", "porque", "como", "cuando", "donde", "quien", "esto", "esta",
            "este", "estos", "estas", "sobre", "desde", "hasta", "tengo", "quiero", "puedes",
            "podrias", "dime", "sabes", "algo", "salve", "tambien", "mucho", "hacer",
            "que", "del", "con", "por", "una", "uno", "los", "las", "mis", "tus", "sus",
            "soy", "era", "fue", "son", "hay", "ese", "esa", "nos", "mas", "sin", "han"));

    private MemoryQueryTerms() {}

    public static List<String> extract(String input, int maxTerms) {
        List<String> result = new ArrayList<>();
        if (input == null || maxTerms <= 0) return result;
        String lowercase = Normalizer.normalize(input, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String token : lowercase.split("[^\\p{L}0-9]+")) {
            String folded = FastText.stripMarks(Normalizer.normalize(token, Normalizer.Form.NFD));
            if (token.length() < 3 || token.length() > 64 || STOP_WORDS.contains(folded)) continue;
            unique.add(token);
            if (unique.size() == maxTerms) break;
        }
        result.addAll(unique);
        return result;
    }
}
