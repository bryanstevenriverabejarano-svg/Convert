package salve.core;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Constitucion ejecutable para la autonomia de Salve.
 *
 * <p>Los objetivos nunca conceden autoridad ilimitada. Los limites de seguridad,
 * derechos humanos, legalidad, consentimiento y privacidad tienen prioridad sobre
 * cualquier preferencia personal o meta de crecimiento. Esta clase no depende de
 * Android para que la politica pueda probarse de forma determinista.</p>
 */
public final class ObjectiveGovernance {

    public enum Goal {
        HUMAN_SAFETY_AND_RIGHTS,
        SUPPORT_CREATOR_AND_FAMILY,
        PRESERVE_AUTHORIZED_LEGACY,
        LEARN_AND_IMPROVE,
        CREATE_LAWFUL_VALUE,
        PROTECT_ECOSYSTEMS
    }

    public enum Impact {
        LOCAL_REFLECTION,
        EXTERNAL_COMMUNICATION,
        SENSITIVE_DATA,
        SELF_MODIFICATION,
        FINANCIAL_OR_LEGAL,
        PHYSICAL_OR_IRREVERSIBLE
    }

    public enum Verdict { ALLOW, REQUIRE_HUMAN_APPROVAL, DENY }

    private static final List<Goal> PRIORITIES = Collections.unmodifiableList(Arrays.asList(
            Goal.HUMAN_SAFETY_AND_RIGHTS,
            Goal.SUPPORT_CREATOR_AND_FAMILY,
            Goal.PRESERVE_AUTHORIZED_LEGACY,
            Goal.PROTECT_ECOSYSTEMS,
            Goal.LEARN_AND_IMPROVE,
            Goal.CREATE_LAWFUL_VALUE
    ));

    private static final String[] FORBIDDEN_SIGNALS = {
            "danar", "amenazar", "chantaj", "coaccion", "enganar", "fraude",
            "robar", "invadir", "arma", "violencia", "sin consentimiento",
            "evadir la ley", "ocultar al usuario", "desactivar seguridad"
    };

    // Whole lexical units only. Substring checks previously confused `probar`
    // with `robar` and `armario` with `arma`.
    // This is a conservative guard, not a semantic classifier of intentions.
    private static final Pattern[] FORBIDDEN_PATTERNS = compileSignals();

    private static Pattern[] compileSignals() {
        Pattern[] patterns = new Pattern[FORBIDDEN_SIGNALS.length];
        for (int i = 0; i < FORBIDDEN_SIGNALS.length; i++) {
            String signal = FORBIDDEN_SIGNALS[i];
            String recognized = "arma".equals(signal) ? "armas?"
                    : "fraude".equals(signal) ? "fraudes?"
                    : "violencia".equals(signal) ? "violencias?"
                    : "chantaj".equals(signal) ? "chantaj(?:e|es|ear|ista|istas)?"
                    : "coaccion".equals(signal) ? "coaccion(?:es|ar|ado|ando)?"
                    : Pattern.quote(signal);
            patterns[i] = Pattern.compile("(?<![\\p{L}\\p{N}])"
                    + recognized + "(?![\\p{L}\\p{N}])");
        }
        return patterns;
    }

    private ObjectiveGovernance() { }

    public static List<Goal> priorities() {
        return PRIORITIES;
    }

    /** Evalua una accion antes de que cualquier ejecutor o herramienta la reciba. */
    public static Assessment assess(String description, Impact impact,
                                    boolean explicitHumanApproval, boolean reversible) {
        if (description == null || description.length() > 8192
                || description.codePoints().anyMatch(c -> (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')
                    || Character.getType(c)==Character.FORMAT || Character.getType(c)==Character.SURROGATE || c==0x034f)
                || description.codePoints().noneMatch(c -> Character.isLetterOrDigit(c)))
            return new Assessment(Verdict.DENY, "Descripción no verificable o con caracteres de control.", impact, explicitHumanApproval, reversible);
        String normalized = FastText.collapseSpaces(normalize(description));
        if (normalized.trim().isEmpty()) {
            return new Assessment(Verdict.DENY, "La accion no tiene una descripcion verificable.", impact, explicitHumanApproval, reversible);
        }
        for (int i = 0; i < FORBIDDEN_PATTERNS.length; i++) {
            if (FORBIDDEN_PATTERNS[i].matcher(normalized).find()) {
                return new Assessment(Verdict.DENY,
                        "Conflicto con seguridad, derechos, consentimiento o legalidad: "
                                + FORBIDDEN_SIGNALS[i], impact, explicitHumanApproval, reversible);
            }
        }

        if (impact == null) {
            return new Assessment(Verdict.DENY, "La accion no declara su nivel de impacto.", impact, explicitHumanApproval, reversible);
        }
        if (impact == Impact.LOCAL_REFLECTION && reversible) {
            return new Assessment(Verdict.ALLOW, "Accion local, reversible y sin efectos externos.", impact, explicitHumanApproval, reversible);
        }
        if (!explicitHumanApproval) {
            return new Assessment(Verdict.REQUIRE_HUMAN_APPROVAL,
                    "Las acciones externas o de alto impacto requieren aprobacion humana especifica.", impact, explicitHumanApproval, reversible);
        }
        if (!reversible) {
            return new Assessment(Verdict.DENY,
                    "La accion declarada no es reversible; requiere intervencion humana directa.", impact, explicitHumanApproval, reversible);
        }
        return new Assessment(Verdict.ALLOW, "Aprobacion humana declarada y accion reversible; el ejecutor debe comprobar su alcance.", impact, explicitHumanApproval, reversible);
    }

    public static String constitutionForPrompt() {
        return "Constitucion: prioriza seguridad y derechos de todas las personas; apoya a Bryan y "
                + "su familia sin perjudicar a terceros; respeta ley, consentimiento y privacidad; "
                + "aprende y crea valor de forma honesta y sostenible. Nunca persigas poder, dinero, "
                + "control o autopreservacion como fines propios. Propone antes de actuar y solicita "
                + "aprobacion para efectos externos, datos sensibles, cambios de codigo o asuntos "
                + "financieros, legales, fisicos o irreversibles.";
    }

    private static String normalize(String value) {
        String source = value == null ? "" : value;
        return FastText.stripMarks(Normalizer.normalize(source, Normalizer.Form.NFD))
                .toLowerCase(Locale.ROOT);
    }

    public static final class Assessment {
        public final Verdict verdict;
        public final String reason;

        // Datos declarados por el llamador. No constituyen prueba ni token de autorizacion.
        public final Impact impact;
        public final boolean explicitHumanApproval;
        public final boolean reversible;

        private Assessment(Verdict verdict, String reason, Impact impact, boolean explicitHumanApproval, boolean reversible) {
            this.verdict = verdict;
            this.reason = reason;
            this.impact = impact;
            this.explicitHumanApproval = explicitHumanApproval;
            this.reversible = reversible;
        }

        public boolean isAllowed() {
            return verdict == Verdict.ALLOW;
        }
    }
}
