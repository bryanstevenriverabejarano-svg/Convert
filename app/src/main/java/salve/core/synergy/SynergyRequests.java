package salve.core.synergy;

import java.text.Normalizer;
import java.util.Locale;

/** Explicit request to inspect the computational regulator. */
public final class SynergyRequests {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("\\p{M}+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^a-z0-9 ]");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("\\s+");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(estado de (tu |la )?sinergia|estado sinergico|tu energia cognitiva|tu energia interna|nucleo sinergico)\\b.*");

    private SynergyRequests() {}
    public static boolean isStatus(String input) {
        if(input==null)return false;
        String s=REGEX_3.matcher(REGEX_2.matcher(REGEX_1.matcher(Normalizer.normalize(input.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)).replaceAll("")).replaceAll(" ")).replaceAll(" ").trim();
        return REGEX_4.matcher(s).matches();
    }
}