package salve.core.mind;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Comprobación local de citas propuestas por el modelo. Una duda no reduce la confianza. */
final class BeliefEvidence {
    enum Match { SUPPORT, AGAINST, NEUTRAL, UNCERTAIN }
    private static final String USER = "[declaracion_usuario] ";
    private static final Pattern ROLE = Pattern.compile(
            "^(?:(?:haber|a ver|salve|hola|no sobrw ti|no sobre ti) )*(?:yo )?(no )?soy "
            + "(?:([a-z]+(?: [a-z]+){0,3}?) )?tu (?:crwadir|creadora?|programador|desarrollador)"
            + "(?: ([a-z]+(?: [a-z]+){0,3}))?$");
    private static final Pattern CLAIM = Pattern.compile(
            "^([a-z]+(?: [a-z]+){0,3}) es (?:el |mi |tu )?creador(?: de salve)?$");

    private BeliefEvidence() {}

    static Match creator(String raw, String subject) {
        if (raw == null || raw.length() > 1400 || raw.matches("(?s).*[«»“”\"].*")) return Match.UNCERTAIN;
        Match found = Match.NEUTRAL;
        for (String part : raw.split("(?<=\\?)\\s+|[.;!\\n]|(?i)\\bpero\\b")) {
            String text = Interlocutor.normalize(part);
            if (text.startsWith("no soy un usuario") || text.startsWith("no soy una usuaria")) continue;
            boolean tag = text.endsWith(" lo sabes no") || text.endsWith(" lo sabes");
            if (part.contains("¿") || (part.contains("?") && !tag)) continue;
            text = text.replaceFirst(" lo sabes(?: no)?$", "")
                    .replaceFirst("^(?:bueno |vale |hola )?(?:si )?(?:me llamo|mi nombre(?: completo)? es) "
                            + "((?!(?:no|nunca) )[a-z]+(?: (?!no |nunca |y |soy )[a-z]+){0,3}) (?:y )?soy tu ", "soy $1 tu ")
                    .replaceFirst(" (?:a quien debes .*|como (?:tu )?mencionaste)$", "");
            Matcher m = ROLE.matcher(text);
            Match vote;
            if (m.matches()) {
                String name = m.group(2) == null ? m.group(3) : m.group(2);
                if (name != null && (name.matches(".*\\b(no|si|otro|como|el|su|un|y|de|pero|que)\\b.*")
                        || !subject.isEmpty() && !(subject + " ").startsWith(name + " "))) return Match.UNCERTAIN;
                if (!subject.isEmpty() && (name == null || !text.matches(".*\\b(creadora?|crwadir)\\b.*")))
                    return Match.UNCERTAIN;
                vote = m.group(2) != null && m.group(3) != null ? Match.UNCERTAIN
                        : m.group(1) != null ? Match.AGAINST : Match.SUPPORT;
            } else if (subject.isEmpty() && text.matches("soy quien te (ha creado|creo)|yo te cree|te cree yo"))
                vote = Match.SUPPORT;
            else continue;
            if (found != Match.NEUTRAL && found != vote) return Match.UNCERTAIN;
            found = vote;
        }
        return found;
    }

    static Match classify(String statement, Episode e) {
        if (e == null || e.memoryNumber() <= 0 || !e.text.startsWith(USER)) return Match.UNCERTAIN;
        // Stored records are still available for recall or questions; unverified authorship cannot support
        // or contradict a factual belief merely because the declaring text matches it literally.
        if (e.authorProvenance() == Episode.AuthorProvenance.UNVERIFIED_USER
                || e.authorProvenance() == Episode.AuthorProvenance.OTHER) return Match.UNCERTAIN;
        String raw = e.text.substring(USER.length()).trim();
        if (raw.length() > 1400 || raw.matches("(?s).*[«»“”\"].*")) return Match.UNCERTAIN;
        String claim = Interlocutor.normalize(statement), text = Interlocutor.normalize(raw);
        Matcher owner = CLAIM.matcher(claim);
        if (owner.matches() && !owner.group(1).endsWith(" no")) {
            if (text.equals(claim) && !raw.contains("?") && !raw.contains("¿")) return Match.SUPPORT;
            if (text.equals(claim.replaceFirst(" es ", " no es ")) && !raw.contains("?") && !raw.contains("¿"))
                return Match.AGAINST;
            return creator(raw, owner.group(1));
        }
        if (text.isEmpty() || raw.contains("?") || raw.contains("¿")
                || text.matches("(hola|buenas|como estas|quien eres|como te llamas)( salve)?")) return Match.NEUTRAL;
        if (text.equals(claim)) return Match.SUPPORT;
        if (claim.matches("[a-z]+ (vive en|trabaja en|es de) .+")
                && text.matches("(vivo en|trabajo en|soy de) .+")) {
            String fact = text.replaceFirst("^vivo ", "vive ").replaceFirst("^trabajo ", "trabaja ").replaceFirst("^soy ", "es ");
            return claim.substring(claim.indexOf(' ') + 1).equals(fact) ? Match.SUPPORT : Match.UNCERTAIN;
        }
        if (claim.matches(".*\\b(creador|creadora)\\b.*")) return Match.UNCERTAIN;
        if (text.matches(".*\\b(dijo|imagina|supongamos|quizas|cuento|ejemplo|finge|si)\\b.*")) return Match.UNCERTAIN;
        if (claim.matches("[a-z]+ prefiere (?:explicaciones|respuestas) (largas|cortas|breves)")
                && text.matches("(?:por favor )?se mas (?:direct[ao]|breve|concis[ao])(?: por favor)?"))
            return claim.endsWith("largas") ? Match.AGAINST : Match.SUPPORT;
        if (claim.matches("[a-z]+ prefiere (?:explicaciones|respuestas) (largas|cortas|breves)")
                && text.matches("prefiero (?:que me respondas |respuestas )(?:cort[oa]s?|larg[oa]s?|breves?)"))
            return claim.contains("largas") == text.contains("larg") ? Match.SUPPORT : Match.AGAINST;
        if (text.matches("[a-z]+ no (es|tiene|vive|trabaja|prefiere) .+") && text.replaceFirst(" no ", " ").equals(claim))
            return Match.AGAINST;
        if (text.matches(".*\\b(no|nunca|jamas|tampoco|sin)\\b.*") || claim.matches(".*\\b(no|nunca|sin)\\b.*"))
            return Match.UNCERTAIN;
        // Coincidir en el tema no demuestra el hecho. Puede cambiar sujeto, valor,
        // relación, fecha o contexto. Sin una regla verificable, conserva la
        // incertidumbre: ni apoyo ni contradicción, incluso con muchas palabras comunes.
        return Match.UNCERTAIN;
    }

    static Episode find(String id, List<Episode> episodes) {
        for (Episode e : episodes) if (e.id.equals(id)) return e;
        return null;
    }

    static void filter(MindPatch patch, List<Episode> episodes, List<SelfModel.Belief> current) {
        for (MindPatch.NewBelief proposal : patch.beliefs)
            proposal.sources.removeIf(id -> !id.startsWith("acciones:")
                    && classify(proposal.statement, find(id, episodes)) != Match.SUPPORT);
        for (MindPatch.Contradiction c : patch.contradictions) {
            SelfModel.Belief target = null;
            for (SelfModel.Belief b : current) if (b.id.equals(c.beliefId)) target = b;
            final String statement = target == null ? null : target.statement;
            c.sources.removeIf(id -> statement == null || classify(statement, find(id, episodes)) != Match.AGAINST);
        }
    }
}
