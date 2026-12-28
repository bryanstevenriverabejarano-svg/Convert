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

    // Only an explicit reset / independent fictional exercise may isolate
    // prior prompt material. A regular source-limited question or follow-up
    // does not imply that the real conversation should be ignored.
    private static final Pattern INDEPENDENT_EXERCISE = p(
            "^(?:salve[,: ]+)?(?:otro ejercicio ficticio|ejercicio ficticio independiente|otro ejemplo ficticio independiente|(?:otro )?experimento ficticio independiente|cambiemos de tema)\\b");
    private static final Pattern ONLY_SOURCE = p(
            "\\b(?:solo|solamente|unicamente|exclusivamente|por si sol[oa]|sin (?:audio|sonido|otros datos|mas datos|otra evidencia))\\b");
    private static final Pattern PRIOR_REFERENCE = p(
            "\\b(?:anterior(?:es)?|antes|recuerdas|recuerda|dijiste|recordabas|siguiendo|continuando|continuemos|seguimos|mismo caso|misma pregunta|ese ejercicio|esa prueba|esa regla|esas cajas|esa foto|esta foto|ese audio|este audio|esa grabacion|esta grabacion|esa transcripcion|esta transcripcion)\\b");
    private static final Pattern EXTERNAL_OR_IDENTITY = p(
            "\\b(?:busca|buscame|consulta|investiga|investigame|abre|muestrame|dibuja|guarda|envia|llama|reproduce|ejecuta|crea|escribe|programa|descarga|prepara|elabora|genera|adjunta|inventa|narra|cuentame|traduce|repite|quien soy|quien eres|mi nombre|mi identidad|reconoceme|reconocerme|quien habla|datos personales)\\b");

    // Unlike sensory questions, these are explicitly bounded fictional
    // experiments with a measured observation and a request to assess it.
    // The question need not contain a sensory property or modality.
    private static final Pattern MEASURED_EXPERIMENT = p(
            "^(?:salve[,: ]+)?(?:otro )?(?:experimento|ejercicio|caso) ficticio independiente\\s*:");
    private static final String QUANTITY = "(?:\\d+(?:[.,]\\d+)?|(?:un[oa]?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|veinte|treinta|cuarenta|cincuenta|cien))";
    private static final Pattern COUNTED_EVIDENCE = p("\\b" + QUANTITY
            + "\\s+(?:de|entre|sobre)\\s+" + QUANTITY + "\\b|\\b" + QUANTITY
            + "\\s*(?:%|por ciento|mm|cm|kg|segundos?|minutos?|min|metros?|gramos?|litros?)(?:\\b|(?<=%))");
    private static final Pattern EVALUATION_REQUEST = p(
            "\\b(?:que datos publicarias|que datos incluirias|como (?:evaluarias|interpretarias|comprobar(?:ias|lo)|verificarias)|que (?:puedes|podemos|podrias) concluir|que conclusion(?:es)?|que limites|que evidencia|que controles|que resultados)\\b");
    private static final Pattern EXPERIMENT_OPT_OUT = p(
            "\\b(?:retoma|usa mis|usa nuestros|mi[s]? (?:recuerdos?|archivos?|fotos?|informes?|datos|historial)|nuestra charla|conversacion|historia|cuento|personaje|identidad|publica|manda|adjunta|exporta|guarda|traduce|rep[eé]te|repite)\\b");

    private static boolean independentMeasuredExperiment(String input) {
        if (input == null || input.length() > 1600) return false;
        String q = FastText.foldWords(input);
        if (!MEASURED_EXPERIMENT.matcher(q).find() || !q.contains("?")) return false;
        // A measured statement must precede the request, in the same input.
        Matcher request = EVALUATION_REQUEST.matcher(q);
        if (!request.find()) return false;
        String premise = q.substring(0, request.start());
        return COUNTED_EVIDENCE.matcher(premise).find() && !has(EXPERIMENT_OPT_OUT, q);
    }
    // Teaching a fully named distinction requested with an explicit exclusion
    // of earlier examples. The exclusion itself is not a request for recall.
    // Abstain on pronouns, personal references and additional operations.
    private static final Pattern TEACHING_EXCLUSION = p(
            "^(?:salve[,: ]+)?(?:sin (?:hablar de|usar|repetir|recurrir a) los ejemplos anteriores|con un ejemplo (?:nuevo|distinto) sin (?:usar|repetir) los ejemplos anteriores)[,;:] *");
    private static final Pattern TEACHING_TASK = p(
            "^(?:¿?como explicarias(?: a (?:una persona|un estudiante|alguien))?|explica(?:me)?) la diferencia entre (.{3,100}?) y (.{3,100}?)\\? ?"
            +"(?:usa|utiliza|pon|da|dame) un ejemplo (?:sencillo|nuevo|distinto|cotidiano)(?: de la vida diaria| de la vida cotidiana)?[.]?$");
    private static final Pattern TEACHING_ANAPHORA = p(
            "\\b(?:esto|eso|aquello|este|ese|aquel|esta|esa|aquella|estas|esas|estos|esos|dicho|mencionado|lo anterior|lo mismo|mi|mis|nuestro|nuestra|nuestros|nuestras)\\b");
    private static boolean independentTeaching(String input) {
        if (input == null || input.length() > 400) return false;
        String q = FastText.foldWords(input);
        Matcher exclusion = TEACHING_EXCLUSION.matcher(q);
        if (!exclusion.find()) return false;
        String task = q.substring(exclusion.end());
        Matcher lesson = TEACHING_TASK.matcher(task);
        if (!lesson.matches()) return false;
        return !has(PRIOR_REFERENCE, task) && !has(EXTERNAL_OR_IDENTITY, task)
                && !has(EXPERIMENT_OPT_OUT, task) && !has(TEACHING_ANAPHORA, lesson.group(1))
                && !has(TEACHING_ANAPHORA, lesson.group(2));
    }

    // A conservative review cue for a common incomplete contrast: a generic
    // introduction names both concepts, then only defines one. Do not equate
    // absence of an exact term with absence of meaning: explicit contrast,
    // referential explanations and open-ended paraphrases must abstain.
    private static final Pattern CONTRAST_FRAME = p(
            "\\b(?:son|constituyen) (?:dos )?(?:conceptos|pasos|ideas|cosas|procesos|fenomenos|magnitudes|metodos) (?:distintos|distintas|diferentes)\\b");
    private static final Pattern ALTERNATE_EXPLANATION = p(
            "\\b(?:mientras|en cambio|por otro lado|por el contrario|a diferencia|la segunda|el segundo|la primera|el primero|la otra|el otro|frente a|pero|sin embargo|en contraste|podria|podrian|quizas|tal vez|es posible|suponemos|supongamos)\\b");
    private static java.util.Set<String> conceptStems(String concept) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String word : concept.split("[^a-z]+")) {
            if (word.length() >= 4 && !word.matches("algo|cosa|cosas|como|para|sobre|hacer|tener|esta|este|unos|unas|entre|cada"))
                out.add(word.substring(0, Math.min(6, word.length())));
        }
        return out;
    }
    private static boolean containsConcept(String text, java.util.Set<String> stems) {
        for (String word : text.split("[^a-z]+"))
            for (String stem : stems) if (word.startsWith(stem)) return true;
        return false;
    }
    /** Optional existing reviewer signal, not a proof of semantic completeness. */
    public static String incompleteTeachingContrast(String input, String draft) {
        if (!independentTeaching(input) || draft == null || draft.length() > 2000) return null;
        String q = FastText.foldWords(input);
        Matcher exclusion = TEACHING_EXCLUSION.matcher(q);
        if (!exclusion.find()) return null;
        Matcher lesson = TEACHING_TASK.matcher(q.substring(exclusion.end()));
        if (!lesson.matches()) return null;
        java.util.Set<String> a = conceptStems(lesson.group(1)), b = conceptStems(lesson.group(2));
        if (a.isEmpty() || b.isEmpty() || !java.util.Collections.disjoint(a, b)) return null;
        String reply = FastText.foldWords(draft);
        int period = reply.indexOf('.');
        if (period < 0 || period + 1 >= reply.length()) return null;
        String intro = reply.substring(0, period);
        String body = reply.substring(period + 1).trim();
        if (!has(CONTRAST_FRAME, intro) || !containsConcept(intro, a) || !containsConcept(intro, b)
                || has(ALTERNATE_EXPLANATION, body) || body.contains(":")) return null;
        // Only a clearly one-sided definitional body following the generic frame.
        // If both terms are present, this surface check cannot judge the explanation.
        String firstBody = body.split("[.!?\n]", 2)[0];
        if (!firstBody.matches("^(?:(?:el|la|los|las) )?[^.!?]{1,100} (?:es|son|consiste en) [^.!?]+$")) return null;
        boolean oneSide = containsConcept(firstBody, a) && !containsConcept(body, b)
                || containsConcept(firstBody, b) && !containsConcept(body, a);
        return oneSide ? "parece que has definido un solo concepto tras anunciar la comparacion; explica ambos y aplica los dos al mismo ejemplo cotidiano" : null;
    }
    // Explicit, self-contained citation exercise. Reuse the controller's
    // existing independent-source route; never isolate an ordinary recall or
    // request to obtain the real document.
    private static final Pattern CITATION_EXERCISE = p(
            "^(?:salve[,: ]+)?(?:otro )?(?:ejercicio|caso|ejemplo) (?:ficticio|inventado|hipotetico|imaginario)(?: independiente)?\\s*:");
    private static final Pattern CITATION_QUESTION = p(
            "(?:[.!;]\\s*|¿)\\s*(?:¿\\s*)?(?:podemos|podriamos|puedo|puede|pueden|debo|deberia|debemos|deberiamos|podria|"
            + "es (?:correcto|valido|legitimo|fiel)|seria (?:correcto|valido|fiel)|que tipo de cita|como distinguir|conviene)\\b");
    private static final Pattern CITATION_SOURCE_STATE = p(
            "\\b(?:solo (?:queda|tenemos|disponemos de|conservamos)|no (?:tenemos|conservamos|disponemos de|guardamos|hay)|"
            + "tenemos|conservamos|disponemos de|se conserva|queda|existe|hay|falta|faltan) "
            + "(?:(?:el|la|los|las|un|una|su|sus|ningun[oa]?|solo|ningunas?|ningunos?) )?"
            + "(?:original(?:es)?|texto original|texto literal|resumen(?:es)?|parafrasis|transcripcion(?:es)?|palabras (?:exactas|literales)|grabacion(?:es)?)\\b");
    private static final Pattern CITATION_SCOPE_OPT_OUT = p(
            "\\b(?:mi|mis|nuestro|nuestra|nuestros|nuestras|retoma|recupera|utiliza (?:el|la) (?:archivo|documento|registro)|"
            + "segun lo que (?:dije|dijimos|dijiste|hablamos)|publica|manda|exporta|envia|adjunta)\\b");

    private static boolean independentCitationExercise(String input) {
        String q = FastText.foldWords(input);
        Matcher frame = CITATION_EXERCISE.matcher(q);
        if (!frame.find() || !EpistemicPromptFocus.citationFidelity(input) || !q.contains("?")) return false;
        if (has(PRIOR_REFERENCE, q) || has(EXTERNAL_OR_IDENTITY, q) || has(CITATION_SCOPE_OPT_OUT, q)) return false;
        Matcher question = CITATION_QUESTION.matcher(q);
        if (!question.find() || question.start() <= frame.end()) return false;
        // A declared state of the evidence must precede the question, not
        // merely occur in the requested answer or an external reference.
        return CITATION_SOURCE_STATE.matcher(q.substring(frame.end(), question.start())).find();
    }

    /** The independent route preserves the teaching goal without pretending
     * that excluding old context guarantees a novel generated example. */
    public static String independentScopeInstruction(String input) {
        if (independentCitationExercise(input))
            return "Ejercicio ficticio de citas: usa sólo el enunciado actual. Decide según el estado de la fuente declarado; distingue paráfrasis y palabras exactas sin atribuir hechos a personas reales.";
        return independentTeaching(input)
                ? "Empieza con un caso concreto: aplica los dos al mismo ejemplo cotidiano nuevo. Contrasta ambos conceptos. Sin preámbulo."
                : "Ejercicio ficticio independiente: usa sólo el enunciado actual. Conserva los datos explícitos, distingue resultado y conclusión, y no presupongas una observación real.";
    }
    /** Keep the existing isolated recheck focused without copying the old draft. */
    public static String independentScopeRecheckInstruction(String input) {
        return independentTeaching(input)
                ? "Comienza por un ejemplo concreto nuevo aplicado a ambos conceptos; contrástalos después. Sin introducción."
                : "Vuelve a responder a todas las preguntas del enunciado actual y contrasta sus límites explícitos, sin depender de un borrador anterior.";
    }
    /**
     * A literal, independent source-limited exercise, not authority to
     * disregard history in ordinary turns. The controller must additionally
     * exclude real attachments, stories, and tools before selecting this route.
     */
    public static boolean independentExercise(String input) {
        if (input == null || input.length() > 1600) return false;
        String q = FastText.foldWords(input);
        if (independentTeaching(input) || independentCitationExercise(input)) return true;
        if (has(PRIOR_REFERENCE, q) || has(EXTERNAL_OR_IDENTITY, q)) return false;
        Scope s = classify(input);
        return (!s.missing.isEmpty() && has(INDEPENDENT_EXERCISE, q) && has(ONLY_SOURCE, q))
                || independentMeasuredExperiment(input);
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
        String incomplete = incompleteTeachingContrast(input, draft);
        if (incomplete != null) return incomplete;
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
