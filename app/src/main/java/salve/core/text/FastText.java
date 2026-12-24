package salve.core.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Las dos limpiezas de texto más repetidas de Salve con su expresión ya compilada.
 *
 * <p>{@code s.replaceAll("\\s+", " ")} y {@code s.replaceAll("\\p{M}+", "")} compilan la
 * expresión en cada llamada; aparecían en cientos de sitios que se ejecutan en cada turno y por
 * cada recuerdo consultado. El resultado es idéntico ({@link String#replaceAll} equivale a
 * {@code Pattern.compile(regex).matcher(s).replaceAll(repl)}), incluido el error si {@code s} es
 * null, así que el cambio no altera ningún comportamiento.
 */
public final class FastText {
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private FastText() { }

    /** Igual que {@code s.replaceAll("\\s+", " ")}. */
    public static String collapseSpaces(String s) {
        return SPACES.matcher(s).replaceAll(" ");
    }

    /** Igual que {@code s.replaceAll("\\p{M}+", "")} (y que {@code "\\p{M}"}): quita tildes tras NFD. */
    public static String stripMarks(String s) {
        return MARKS.matcher(s).replaceAll("");
    }

    /*
     * Las tres formas de «normalizar» que más se repetían (más de 60 copias en distintas clases).
     * Cada clase conserva su propio método normalize() —con su nombre y su juego de caracteres—,
     * pero ahora delega aquí. null da "" en las tres.
     */

    /** Minúsculas y sin tildes: {@code stripMarks(NFD(s.toLowerCase(ROOT)))}. */
    public static String fold(String s) {
        return s == null ? "" : stripMarks(Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD));
    }

    /** {@link #fold} con los espacios juntados y recortados. */
    public static String foldWords(String s) {
        return collapseSpaces(fold(s)).trim();
    }

    /** {@link #fold}, cambia por un espacio lo que case con {@code drop}, junta espacios y recorta. */
    public static String foldWords(String s, Pattern drop) {
        return collapseSpaces(drop.matcher(fold(s)).replaceAll(" ")).trim();
    }
}
