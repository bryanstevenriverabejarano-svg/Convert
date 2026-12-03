package salve.core.text;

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
}
