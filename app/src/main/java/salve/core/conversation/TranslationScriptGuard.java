package salve.core.conversation;

import java.lang.Character.UnicodeScript;
import java.text.Normalizer;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import salve.core.text.FastText;

/**
 * Conservative Unicode-script observation for explicit, source-only translations.
 * This is not language identification, bilingual semantic verification, or a
 * translation engine. Latin words, numbers, punctuation, and explicitly
 * supplied foreign-script literal spans may be legitimate names or loans.
 */
public final class TranslationScriptGuard {
    private TranslationScriptGuard() { }

    public enum Status {
        NOT_ASSESSED, NO_UNEXPECTED_SCRIPT_DETECTED, UNEXPECTED_SCRIPT_DETECTED
    }

    /** Bounded script metadata only; never retain source or draft characters. */
    public static final class Observation {
        public final Status status;
        public final Set<UnicodeScript> unexpected;
        private Observation(Status status, EnumSet<UnicodeScript> unexpected) {
            this.status = status;
            this.unexpected = Collections.unmodifiableSet(unexpected.clone());
        }
        public boolean needsReview() { return status == Status.UNEXPECTED_SCRIPT_DETECTED; }
    }

    private static EnumSet<UnicodeScript> expected(String language) {
        String q = FastText.foldWords(language);
        // Only supported named targets or unambiguous BCP-47 base tags.
        // Leave Latin/unknown/ambiguous targets unassessed.
        String base = q.contains("-") ? q.substring(0, q.indexOf('-')) : q;
        // An explicitly requested writing system (for example ar-Latn)
        // falls outside this native-script checker.
        if (q.matches(".*-[a-z]{4}(?:-|$).*")) return EnumSet.noneOf(UnicodeScript.class);
        switch (base) {
            case "arabe": case "ar": case "urdu": case "ur":
                return EnumSet.of(UnicodeScript.ARABIC);
            case "japones": case "ja":
                return EnumSet.of(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA);
            case "chino": case "mandarin": case "zh":
                return EnumSet.of(UnicodeScript.HAN);
            case "coreano": case "ko":
                return EnumSet.of(UnicodeScript.HANGUL, UnicodeScript.HAN);
            case "ruso": case "ru": case "ucraniano": case "uk":
                return EnumSet.of(UnicodeScript.CYRILLIC);
            case "griego": case "el":
                return EnumSet.of(UnicodeScript.GREEK);
            case "hebreo": case "he":
                return EnumSet.of(UnicodeScript.HEBREW);
            case "hindi": case "hi":
                return EnumSet.of(UnicodeScript.DEVANAGARI);
            default: return EnumSet.noneOf(UnicodeScript.class);
        }
    }

    public static Observation observe(TranslationRequest request, String draft) {
        EnumSet<UnicodeScript> found = EnumSet.noneOf(UnicodeScript.class);
        if (request == null || draft == null || draft.trim().isEmpty() || draft.length() > 4000)
            return new Observation(Status.NOT_ASSESSED, found);
        EnumSet<UnicodeScript> allowed = expected(request.target);
        if (allowed.isEmpty()) return new Observation(Status.NOT_ASSESSED, found);
        // Latin names/brands/abbreviations and romanization are too ambiguous
        // for this narrow checker to adjudicate. Digits and punctuation are
        // excluded from letter runs independent of their script.
        EnumSet<UnicodeScript> nativeScripts = allowed.clone();
        allowed.add(UnicodeScript.LATIN);
        boolean nativeSeen = false;
        String source = Normalizer.normalize(request.source, Normalizer.Form.NFC);
        String text = Normalizer.normalize(draft, Normalizer.Form.NFC);
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            UnicodeScript script = UnicodeScript.of(cp);
            if (Character.isLetter(cp) && nativeScripts.contains(script)) nativeSeen = true;
            if (!Character.isLetter(cp) || allowed.contains(script)
                    || script == UnicodeScript.COMMON || script == UnicodeScript.INHERITED
                    || script == UnicodeScript.UNKNOWN) {
                i += Character.charCount(cp);
                continue;
            }
            int start = i;
            i += Character.charCount(cp);
            while (i < text.length()) {
                int next = text.codePointAt(i);
                if (!(Character.isLetter(next) && UnicodeScript.of(next) == script) && !mark(next)) break;
                i += Character.charCount(next);
            }
            if (!literalInSource(source, text.substring(start, i))) found.add(script);
        }
        return new Observation(!found.isEmpty() ? Status.UNEXPECTED_SCRIPT_DETECTED
                : nativeSeen ? Status.NO_UNEXPECTED_SCRIPT_DETECTED : Status.NOT_ASSESSED, found);
    }

    private static boolean mark(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static boolean word(int cp) { return Character.isLetterOrDigit(cp) || mark(cp); }

    private static boolean literalInSource(String source, String literal) {
        for (int at = source.indexOf(literal); at >= 0; at = source.indexOf(literal, at + 1)) {
            int end = at + literal.length();
            if ((at == 0 || !word(source.codePointBefore(at)))
                    && (end == source.length() || !word(source.codePointAt(end)))) return true;
        }
        return false;
    }

    /**
     * A repaired candidate resolves this particular script issue only when it
     * has expected-script letters and no unexpected foreign-script run.
     * This says nothing about completeness or meaning; Latin-only retries
     * cannot accidentally count as a repaired Arabic/Japanese translation.
     */
    public static boolean resolvesScriptIssue(TranslationRequest request, String initial, String candidate) {
        return observe(request, initial).needsReview()
                && observe(request, candidate).status == Status.NO_UNEXPECTED_SCRIPT_DETECTED;
    }
    /** A bounded request for model review, not a certified corrected translation. */
    public static String reviewInstruction(TranslationRequest request, String draft) {
        if (!observe(request, draft).needsReview()) return null;
        return "Revisa exclusivamente la traducción literal: apareció una escritura ajena al idioma destino que no estaba en la fuente. "
                + "Conserva nombres, cifras y préstamos explícitos; no mezcles otras escrituras ni inventes u omitas contenido.";
    }
}
