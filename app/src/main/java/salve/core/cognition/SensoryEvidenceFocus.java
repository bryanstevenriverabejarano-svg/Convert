package salve.core.cognition;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Bounded, Spanish-language evidence-scope cue. It cannot tell whether an
 * observation is true: it only detects an explicitly described source and
 * requested property outside that source, or imagination versus observation.
 * No acquisition, persistence, or model authority is implied.
 */
public final class SensoryEvidenceFocus {
    private SensoryEvidenceFocus() { }

    private static final Pattern ASK = p("\\?|\\b(?:dime|explica|compara|distingue|razona|evalua|justifica)\\b");
    private static final Pattern JUDGE = p("\\b(?:sab(?:er|es|emos)|conoc\\p{L}*|determin\\p{L}*|comprob\\p{L}*|verific\\p{L}*|deduc\\p{L}*|infer\\p{L}*|confirm\\p{L}*|demostr\\p{L}*|prob\\p{L}*|disting\\p{L}*|asegur\\p{L}*|fiabl\\p{L}*|certeza|evidencia|pruebas?|diferencia|cumpl\\p{L}*|respet\\p{L}*)\\b");
    private static final Pattern CREATIVE = p("^(?:por favor )?(?:inventa|escribe|escribeme|crea|narra|continua|cuentame|traduce|rep[eí]te|repite)\\b");
    private static final Pattern VISUAL = p("\\b(?:fotos?|fotografias?|imagen(?:es)?|capturas? de pantalla|video sin (?:sonido|audio)|video mudo)\\b");
    private static final Pattern AUDIO = p("\\b(?:audios?|grabacion(?:es)? (?:sonora|de voz|de audio)|sonido grabado|clip de voz)\\b");
    private static final Pattern TEXT = p("\\b(?:transcripcion(?:es)?|texto transcrito|subtitulos?)\\b");
    private static final Pattern IMAGINED = p("\\b(?:imaginacion|imagina(?:r|s|mos)?|imaginad[oa]s?|visualizacion mental)\\b");
    private static final Pattern OBSERVED = p("\\b(?:observ\\p{L}*|percib\\p{L}*|vision|vemos|ves|ver|evidencia|realidad|real)\\b");
    private static final Pattern SMELL = p("\\b(?:olor(?:es)?|olfato|aroma(?:s)?|huel\\p{L}*|ol[eé]r|fragancia(?:s)?)\\b");
    private static final Pattern TASTE = p("\\b(?:sabor(?:es)?|gusto|sabe a|degust\\p{L}*|probar su sabor)\\b");
    private static final Pattern THERMAL = p("\\b(?:temperatura(?:s)?|calient\\p{L}*|frio|fria|calor|t[eé]rmic\\p{L}*)\\b");
    private static final Pattern SOUND = p("\\b(?:sonido(?:s)?|ruido(?:s)?|voz|tono de voz|volumen|escuch\\p{L}*|o[ií]r)\\b");
    private static final Pattern COLOR = p("\\b(?:color(?:es)?|coloracion|forma fisica|aspecto|apariencia|vestimenta|ropa)\\b");
    private static final Pattern VOICE = p("\\b(?:timbre|tono de voz|acento|entonacion|volumen|voz original|pronunciacion)\\b");
    private static final Pattern TOUCH = p("\\b(?:tacto|textura al tacto|suavidad al tacto|rugosidad al tacto)\\b");
    private static final Pattern IMAGINATION_QUESTION = p("\\b(?:diferencia|disting\\p{L}*|compara|pruebas?|evidencia|fiabl\\p{L}*|certeza)\\b");
    private static final Pattern HEDGED = p("\\b(?:no|nunca|ni|tampoco|podria|podrian|quizas|tal vez|parece|hipotesis|supuesto|ejemplo|si)\\b");
    private static final Pattern SILENT = p("\\b(?:sin (?:sonido|audio)|video mudo)\\b");
    private static final Pattern MEASUREMENT_IN_IMAGE = p("\\b(?:termograf\\p{L}*|camara termica|termometro|lectura de sensor)\\b");
    private static final Pattern NONCONTACT = p("\\b(?:sin tocar(?:lo|la|los|las)?|sin contacto|sin contacto fisico|no tocar(?:lo|la|los|las)?)\\b");
    private static final Pattern CONTACT_INSTRUMENT = p("\\b(?:termometro|sensor|sonda|medidor|instrumento) de contacto\\b");
    private static final Pattern CONSTRAINT_CLAIM = p("\\b(?:cumpl\\p{L}*|respet\\p{L}*|sirve para|es adecuad[oa])\\b");
    private static final Pattern STRONG = p("\\b(?:demuestra|prueba|garantiza|confirma|permite saber exactamente|es (?:una )?prueba irrefutable|se puede saber con certeza|puedo saber exactamente|puedo saber con certeza|podemos saber con certeza)\\b");

    private static Pattern p(String regex) { return Pattern.compile(regex); }
    private static boolean has(Pattern p, String q) { return p.matcher(q).find(); }

    private static final class Scope {
        final List<Pattern> missing = new ArrayList<>();
        boolean visual, audio, transcript, imagination, noncontact;
        boolean relevant() { return imagination || noncontact || !missing.isEmpty(); }
    }

    private static Scope classify(String input) {
        Scope s = new Scope();
        if (input == null || input.length() > 1600) return s;
        String q = FastText.foldWords(input);
        if (!has(ASK, q) || !has(JUDGE, q) || has(CREATIVE, q)) return s;
        s.visual = has(VISUAL, q);
        s.audio = has(AUDIO, q) && !has(SILENT, q);
        s.transcript = has(TEXT, q);
        // More than one positive source can provide complementary evidence.
        // Leave ambiguous mixtures to ordinary reasoning.
        if (s.visual && !s.audio && !s.transcript) {
            for (Pattern property : new Pattern[]{SMELL, TASTE, THERMAL, SOUND, TOUCH})
                if (has(property, q) && !(property == THERMAL && has(MEASUREMENT_IN_IMAGE, q))) s.missing.add(property);
        } else if (s.audio && !s.visual && !s.transcript) {
            for (Pattern property : new Pattern[]{SMELL, TASTE, THERMAL, COLOR, TOUCH})
                if (has(property, q) && !(property == THERMAL && has(MEASUREMENT_IN_IMAGE, q))) s.missing.add(property);
        } else if (s.transcript && !s.visual && !s.audio && has(VOICE, q)) {
            s.missing.add(VOICE);
        }
        s.imagination = has(IMAGINED, q) && has(OBSERVED, q)
                && has(IMAGINATION_QUESTION, q);
        s.noncontact = has(NONCONTACT, q);
        return s;
    }

    public static boolean relevant(String input) { return classify(input).relevant(); }

    public static String instruction(String input) {
        Scope s = classify(input);
        if (!s.relevant()) return null;
        if (s.noncontact && !s.imagination && s.missing.isEmpty())
            return "Identifica la condición explícita de no contacto físico y comprueba cada opción contra ella antes de elegir; distingue un método de contacto de uno remoto sin inventar recursos.";
        return "Distingue lo que capta la fuente indicada de lo imaginado o inferido. "
                + "Indica si basta para la propiedad preguntada y qué observación o medición adicional permitiría comprobarla; "
                + "una señal indirecta no equivale a una prueba definitiva. No presupongas acceso a otros sentidos."
                + (s.noncontact ? " Respeta la condición explícita de comprobar sin contacto físico." : "");
    }

    /**
     * Revision signal only for an unambiguous assertion in a short clause,
     * not for an omitted detail, hypothesis, quoted counterexample, or truth
     * guarantee. Deliberately allows many uncertain phrasings through.
     */
    public static String problem(String input, String draft) {
        Scope s = classify(input);
        if (!s.relevant() || draft == null || draft.length() > 4000) return null;
        String q = FastText.foldWords(draft);
        for (String clause : q.split("[.!?;\\n]+")) {
            if (s.noncontact && has(CONTACT_INSTRUMENT, clause)) {
                Matcher claim = CONSTRAINT_CLAIM.matcher(clause);
                if (claim.find() && !has(HEDGED, clause.substring(0, claim.start()))
                        && clause.indexOf('"') < 0 && clause.indexOf('«') < 0 && clause.indexOf('»') < 0)
                    return "comprueba si el método que propones respeta la condición explícita de no contacto; no basta con afirmar que la cumple";
            }
            if (clause.indexOf('"') >= 0 || clause.indexOf('«') >= 0 || clause.indexOf('»') >= 0
                    || has(HEDGED, clause)) continue;
            Matcher certainty = STRONG.matcher(clause);
            if (!certainty.find()) continue;
            if (s.imagination && clause.contains("prueba irrefutable")
                    && has(OBSERVED, clause))
                return "distingue observación de imaginación sin presentar una percepción como prueba irrefutable";
            Pattern source = s.visual ? VISUAL : s.audio ? AUDIO : TEXT;
            if (!has(source, clause)) continue;
            for (Pattern property : s.missing) {
                if (has(property, clause))
                    return "revisa si la fuente indicada permite comprobar esa propiedad; separa observación, inferencia y comprobación adicional";
            }
        }
        return null;
    }
}
