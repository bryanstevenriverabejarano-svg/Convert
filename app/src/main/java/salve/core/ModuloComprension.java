package salve.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Indicador léxico conservador, no una medida de comprensión o confianza.
 *
 * Las antiguas proyecciones aleatorias podían convertir una entrada no relacionada
 * en una puntuación alta. Sin evidencia semántica calibrada, solo se reconoce la
 * presencia literal de un concepto registrado; una ausencia se trata como desconocida.
 * El indicador no autoriza aprendizaje, persistencia ni otras acciones.
 */
public class ModuloComprension {
    private static final Set<String> CONCEPTOS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "emoción", "memoria", "plugin", "hipótesis", "curiosidad", "refactorización", "auto", "emocional")));
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

    /** Firma histórica compatible. Las dimensiones y la semilla no simulan ya significados. */
    public ModuloComprension(int dimension, long seed) {
        if (dimension <= 0) throw new IllegalArgumentException("La dimensión debe ser positiva");
    }

    private static String registered(String concepto) {
        String key = FastText.foldWords(concepto);
        for (String known : CONCEPTOS) if (FastText.foldWords(known).equals(key)) return known;
        return "";
    }

    /** Resultado binario de mención literal. Cero expresa falta de evidencia, no incomprensión. */
    public double comprehensionScore(String texto, String concepto) {
        String known = registered(concepto);
        if (known.isEmpty()) return 0.0;
        String token = FastText.fold(known);
        Matcher matcher = TOKEN_PATTERN.matcher(FastText.fold(texto));
        while (matcher.find()) if (token.equals(matcher.group())) return 1.0;
        return 0.0;
    }

    /** Compatibilidad: se exige evidencia positiva, nunca un umbral de cero para desconocidos. */
    public boolean comprende(String texto, String concepto, double umbral) {
        double score = comprehensionScore(texto, concepto);
        return score > 0.0 && Double.isFinite(umbral) && umbral >= 0.0 && score >= umbral;
    }

    /** Solo una coincidencia inequívoca; un empate o texto sin evidencia devuelve vacío. */
    public String getConceptoMasRelacionado(String texto) {
        String result = "";
        for (String concept : CONCEPTOS) {
            if (comprehensionScore(texto, concept) == 0.0) continue;
            if (!result.isEmpty()) return "";
            result = concept;
        }
        return result;
    }
}
