package salve.core.mind;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Con quién habla Salve.
 *
 * <p>Un modelo pequeño confunde «¿sabes quién soy?» con «¿quién eres?» y responde hablando de sí
 * mismo. Esta clase detecta las preguntas sobre la identidad del usuario y responde con lo que
 * consta en memoria, distinguiendo lo declarado de lo verificado: decir «soy tu creador» no lo
 * demuestra, así que se registra como presentación del usuario.</p>
 */
public final class Interlocutor {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(quien eres|quien eres tu|como te llamas)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(y yo|me conoces|quien soy)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[.,;:!¡¿?\\n]");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("tu|el|la|un|una|de|muy|bien|yo|salve|tu creador|creador|alguien");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("[.]+$");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("[^\\p{L}0-9 ]+");

    private static final Pattern IDENTITY_QUESTION = Pattern.compile(
            "\\b(sabes quien soy|quien soy yo|me conoces|me reconoces|sabes con quien (estas )?hablando|"
                    + "con quien (estas )?hablando|con quien hablas|sabes quien te habla|quien te habla|"
                    + "sabes como me llamo|como me llamo|recuerdas mi nombre|te acuerdas de mi|sabes mi nombre|"
                    + "y yo quien soy|quien soy|cual es mi nombre(?: completo)?|cuales son mis (?:dos )?nombres|como me llaman|cual es mi segundo nombre)\\b");
    private static final Pattern NAME = Pattern.compile(
            "\\b(?:me llamo|mi nombre(?: completo)? es)\\s+([\\p{L}][\\p{L}'\\-]*(?:\\s+[\\p{L}][\\p{L}'\\-]*){0,3})");
    /** «Soy X» solo cuenta como nombre si X va en mayúscula («soy Bryan», no «soy programador»). */
    private static final Pattern SOY_NAME = Pattern.compile(
            "\\b[Ss]oy\\s+(\\p{Lu}[\\p{L}'\\-]*(?:\\s+\\p{Lu}[\\p{L}'\\-]*){0,3})");
    private static final Pattern STOP_WORDS = Pattern.compile(
            "\\s+(?:y|e|pero|que|porque|aunque|tu|tú|te|me|el|la|de|del|a|en|con|para|por|como|soy|estoy|vivo|tengo|quiero|"
                    + "trabajo|ya|si|sí|no|tu creador|creador)\\b.*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Lo que consta del usuario en esta instalación. */
    public static final class Known {
        public final String name;
        public final String nameSource;
        public final boolean declaredCreator;
        public final String givenNames;

        public Known(String name, String nameSource, boolean declaredCreator) {
            this(name, nameSource, declaredCreator, null);
        }

        public Known(String name, String nameSource, boolean declaredCreator, String declaration) {
            this.givenNames = confirmedPair(name, declaration);
            this.name = name;
            this.nameSource = nameSource;
            this.declaredCreator = declaredCreator;
        }
    }

    private Interlocutor() {}

    // Solo se vinculan los dos nombres que el hablante identifica como propios.
    // No deducir nombres de pila contando apellidos, ni usar esto para autenticar.
    public static String confirmedPair(String name, String declaration) {
        if (name == null || declaration == null || declaration.length() > 700
                || declaration.matches("(?s).*[¿?«»\"“”].*")) return null;
        String[] parts = name.trim().split(" +");
        if (parts.length < 2) return null;
        String a = normalize(parts[0]), b = normalize(parts[1]);
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) return null;
        String text = normalize(declaration);
        String pair = "(?:" + a + " (?:y|o|u|y otras?|otras?|y otros?|otros?|y otras? me llaman|y otros? me llaman) " + b
                + "|" + b + " (?:y|o|u|y otras?|otras?|y otros?|otros?|y otras? me llaman|y otros? me llaman) " + a + ")";
        if (!text.matches("(?:salve )?(?:mi nombre(?: completo)? es|me llamo|soy) " + normalize(name)
                + "(?: completo)? (?:(?:algunas personas|algunos|unas personas|unos|tambien|a veces) me llaman |me llaman |mis (?:dos )?nombres son )"
                + pair + "(?: (?:ambos son mis nombres(?: y se refieren a mi)?|tengo dos nombres|twngo dos nombres))?")) return null;
        return parts[0] + " y " + parts[1];
    }

    public static String pairUpdate(Known known, String input) {
        if (known == null || known.name == null || input == null || input.length() > 320) return null;
        String combined = "Mi nombre completo es " + known.name + ". " + input.trim();
        return confirmedPair(known.name, combined) == null ? null : combined;
    }

    public static boolean keepProfile(Known known, String input) {
        String name = extractName(input);
        return name == null || shortForm(known, name)
                || (known != null && known.givenNames != null && name.equalsIgnoreCase(known.name)
                    && confirmedPair(name, input) == null);
    }

    public static boolean shortForm(Known known, String name) {
        if (known == null || name == null || known.name == null || name.trim().isEmpty()) return false;
        String n = normalize(name);
        return normalize(known.name).startsWith(n + " ") || (known.givenNames != null
                && java.util.Arrays.asList(normalize(known.givenNames).split(" y ")).contains(n));
    }

    public static boolean asksPair(Known known, String input) {
        if (known == null || known.givenNames == null) return false;
        String[] pair = normalize(known.givenNames).split(" y ");
        if (pair.length != 2) return false;
        return normalize(input).matches("(?:salve )?(?:(?:soy|me llamo|me llaman) (?:"
                + pair[0] + " [oy] " + pair[1] + "|" + pair[1] + " [oy] " + pair[0] + ")|"
                + "(?:" + pair[0] + " y " + pair[1] + "|" + pair[1] + " y " + pair[0] + ") son (?:la )?misma persona)");
    }

    /** Pregunta breve sobre quién es el usuario (no sobre quién es Salve). */
    public static boolean asksWhoUserIs(String input) {
        String t = normalize(input);
        if (t.isEmpty() || t.split(" ").length > 16) return false;
        if (REGEX_1.matcher(t).matches() && !REGEX_2.matcher(t).matches())
            return false;
        return IDENTITY_QUESTION.matcher(t).find();
    }

    /** Extrae el nombre de «me llamo Bryan Steven y soy tu creador…» → «Bryan Steven». */
    public static String extractName(String statement) {
        if (statement == null) return null;
        String text = FastText.collapseSpaces(REGEX_3.matcher(statement).replaceAll(" ")).trim();
        String raw;
        Matcher m = NAME.matcher(text.toLowerCase(Locale.ROOT));
        if (m.find()) raw = text.substring(m.start(1), m.end(1));
        else {
            Matcher soy = SOY_NAME.matcher(text);
            if (!soy.find()) return null;
            raw = soy.group(1);
        }
        raw = STOP_WORDS.matcher(raw).replaceFirst("").trim();
        if (raw.isEmpty()) return null;
        String first = normalize(raw.split(" ")[0]);
        if (REGEX_4.matcher(first).matches()) return null;
        StringBuilder out = new StringBuilder();
        for (String part : raw.split(" ")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static final Pattern DIRECT_NAME_PREFIX = Pattern.compile(
            "^(me llamo|mi nombre(?: completo)? es|soy)\\s+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NAME_CORRECTION_PREFIX = Pattern.compile(
            "^(?:(?:corrijo mi nombre|correcci[oó]n de mi nombre|en realidad)[,:]?\\s+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * Canonical owner names must be an explicit, whole first-person declaration.
     * The broad extractor above remains useful for language analysis, never authority.
     */
    public static String directNameDeclaration(String input) {
        if (input == null || input.length() > 700 || input.matches("(?s).*[¿?«»\"“”‘’\\r\\n].*")) return null;
        if (normalize(input).matches(".*\\b(personaje|fictici[oa]s?|hipotetic[oa]s?|hipoteticamente|imaginari[oa]s?|roleplay|simulacion|ficcion)\\b.*")) return null;
        String cleaned = input.trim().replaceFirst("(?iu)^(?:hola|buenas|salve)[,!. ]+","");
        cleaned = NAME_CORRECTION_PREFIX.matcher(cleaned).replaceFirst("");
        Matcher prefix = DIRECT_NAME_PREFIX.matcher(cleaned);
        if (!prefix.find()) return null;
        if ("soy".equalsIgnoreCase(prefix.group(1))
                && (prefix.end() >= cleaned.length() || !Character.isUpperCase(cleaned.charAt(prefix.end())))) return null;
        String name = extractName(cleaned);
        if (name == null) return null;
        String text = normalize(cleaned);
        String expected = normalize(prefix.group(1)) + " " + normalize(name);
        if (text.equals(expected) || text.equals(expected + " y soy tu creador")
                || text.equals(expected + " soy tu creador")
                || confirmedPair(name, cleaned) != null) return name;
        return null;
    }

    /** A different name is a guest presentation unless a verified speaker explicitly corrects it. */
    public static boolean explicitNameCorrection(String input) {
        return input != null && NAME_CORRECTION_PREFIX.matcher(input.trim()).find()
                && directNameDeclaration(input) != null;
    }

    public static boolean declaresCreator(String statement) {
        return BeliefEvidence.creator(statement, "") == BeliefEvidence.Match.SUPPORT;
    }

    /** Respuesta directa, sin pasar por el modelo, a «¿sabes quién soy?». */
    public static String answer(Known known, String configuredCreator, List<SelfModel.Belief> aboutUser) {
        if (known == null || known.name == null) {
            return "Todavía no tengo tu nombre guardado en esta instalación, así que no puedo confirmar quién eres. "
                    + (configuredCreator == null ? "" : "Me creó " + configuredCreator + "; si eres tú, ")
                    + "dime «me llamo …» y lo recordaré.";
        }
        StringBuilder out = new StringBuilder("Eres ").append(known.name);
        if (known.declaredCreator) out.append(", mi creador: así te presentaste");
        out.append('.');
        if (known.givenNames != null) out.append(" Tus dos nombres son ").append(known.givenNames)
                .append(". Te llaman de las dos formas.");
        int shown = 0;
        if (aboutUser != null) for (SelfModel.Belief b : aboutUser) {
            out.append(shown == 0 ? " También recuerdo: " : "; ");
            out.append(REGEX_5.matcher(b.statement).replaceAll(""));
            if (++shown == 2) break;
        }
        if (shown > 0) out.append('.');
        return out.toString();
    }

    /** Línea para el prompt de cada turno: el modelo sabe con quién habla antes de responder. */
    public static String promptLine(Known known) {
        if (known == null || known.name == null)
            return "Interlocutor: no identificado en esta instalación; si surge con naturalidad, pregúntale su nombre. Si pregunta quién es él, no hables de ti.";
        return "Interlocutor: " + known.name + (known.declaredCreator ? " (se presentó como tu creador)" : "")
                + (known.givenNames == null ? "" : ". Sus nombres de pila son " + known.givenNames
                        + ". Ambos se refieren a esta persona cuando habla de sí misma")
                + ". USER en HISTORY es esta persona; si pregunta quién es, responde sobre él, no sobre ti.";
    }

    // La declaración se acepta únicamente como turno completo, nunca dentro de citas o historias.
    public static final String SELF_NAME = "self_name";
    private static final Pattern NAME_GIVEN = Pattern.compile(
            "^(?:salve[, ]+)?(?:recuerda que |guarda que |a partir de ahora )?"
            + "(?:te llamas|tu nombre es|te puse el nombre de|te di el nombre de) "
            + "([\\p{L}][\\p{L}\\p{M}'-]{0,31})[.!]?$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public static String givenName(String input) {
        if (input == null || input.length() > 150) return null;
        // Un «te llamas Ana» sin signo de interrogación puede ser una pregunta dictada.
        if (normalize(input).matches("(salve )?te llamas .*")) return null;
        Matcher match = NAME_GIVEN.matcher(input.trim());
        if (!match.matches()) return null;
        String name = match.group(1);
        return normalize(name).matches("como|cual|que|asi|ese|otro|yo|tu|mi|el|ella|real|correcto|desconocido")
                ? null : name;
    }

    public static boolean asksOwnName(String input) {
        return normalize(input).matches("(?:salve )?(?:como te llamas(?: tu)?|cual es tu nombre|"
                + "recuerdas tu nombre|que nombre te (?:puse|di)|sabes como te llamas)");
    }

    /** Pure conversational address, not a stored-name lookup or a request for engine telemetry. */
    public static boolean asksConversationalName(String input) {
        return normalize(input).matches("(?:salve )?(?:(?:y )?(?:aparte del modelo|mas alla del modelo|sin hablar del modelo) )?"
                + "(?:como te llamas(?: tu)?|cual es tu nombre|como (?:quieres|prefieres) que te llame|como puedo llamarte|que nombre (?:quieres|prefieres) que (?:use contigo|utilice contigo|te llame)|con que nombre (?:quieres|prefieres) que te llame|como (?:te gustaria) que te llamara)"
                + "(?: en (?:esta conversacion|el chat))?(?: por favor)?");
    }

    /** A direct question about the system's own life/history, not the speaker's identity or a greeting. */
    public static boolean asksAutobiographicalIdentity(String input) {
        return normalize(input).matches("(?:(?:oye )?salve )?(?:quien eres(?: tu)?|quien es salve)(?: de verdad| realmente)?(?: salve)?");
    }

    public static boolean asksAboutSelf(String input) {
        String q = normalize(input);
        return asksOwnName(input) || q.matches(".*\\b(quien eres|quien es salve|como eres|hablame de ti|"
                + "sobre ti|de ti misma|tu (identidad|historia|esencia|corazon|anhelo|personalidad|proposito|mision)|"
                + "tus (gustos|intereses|preferencias|experiencias|recuerdos)|que (te gusta|te interesa|prefieres|"
                + "quieres|quisieras|te gustaria|has aprendido|has hecho|intereses tienes)|quieras hacer|"
                + "como te (formas|defines|describes)|que te define|eres consciente|who are you|what do you like)\\b.*");
    }

    public static String nameAnswer(String declaration) {
        String name = givenName(declaration);
        return name == null ? "La aplicación se llama Salve. No tengo a mano un recuerdo confirmado de qué nombre me diste."
                : "Me llamo " + name + ". Así lo tengo guardado.";
    }

    static String normalize(String value) {
        return FastText.foldWords(value, REGEX_6);
    }
}
