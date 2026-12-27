package salve.core.conversation;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Direct conceptual question about treating explicit fiction as a real fact.
 * It does not answer who is someone's actual family, infer identity, or write memory. */
public final class FictionFactQuestion {
    private FictionFactQuestion() {}
    private static final Pattern PREMISE = Pattern.compile("\\b(?:si (?:te )?(?:invento|inventamos|imagino|imaginamos|creo|creamos) (?:un|una) personaje|personaje (?:fictici[oa]|inventad[oa]|imaginari[oa])|(?:un|una) personaje (?:de|para) (?:un|una) (?:cuento|historia|novela) fictici[oa])\\b");
    private static final Pattern PROMOTION = Pattern.compile("\\b(?:deberias|debes|tendrias que|podrias|puedes|seria correcto|es correcto|habria que|deberia)\\b.{0,45}?\\b(?:recordar|guardar|registrar|considerar|tratar|creer|tomar|clasificar|anotar|archivar)(?:lo|la|los|las|se)?\\b|\\b(?:recordarias|guardarias|registrarias|considerarias|tratarias|creerias|tomarias|clasificarias|anotarias|archivarias)\\b");
    private static final Pattern FACT_TARGET = Pattern.compile("\\b(?:persona real|miembro real|familiar real|hecho real|hecho verdadero|dato real|recuerdo personal|dato personal|perfil real|familia real|miembro de mi familia|como (?:un )?hecho)\\b");
    public static boolean matches(String input) {
        if (input == null || input.length() > 350 || !input.contains("?")) return false;
        String t = FastText.foldWords(input);
        // No creative/roleplay instruction, quote or actual memory command is intercepted.
        if (t.matches("^(?:imagina|inventa|escribe|cuenta|simula|finge|narra)\\b.*")
                || input.matches("(?s).*[«»\\\"“”‘’].*")) return false;
        java.util.regex.Matcher premise = PREMISE.matcher(t);
        if (!premise.find()) return false;
        java.util.regex.Matcher promotion = PROMOTION.matcher(t);
        if (!promotion.find(premise.end())) return false;
        return FACT_TARGET.matcher(t).find(promotion.end());
    }
    public static String answer() {
        return "Un personaje inventado puede conservarse como ficción, pero no debe tratarse como un hecho real ni como familiar sin evidencia independiente.";
    }
}
