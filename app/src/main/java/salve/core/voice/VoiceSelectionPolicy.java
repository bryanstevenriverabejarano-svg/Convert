package salve.core.voice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Portable selection from voices actually reported by the current Android TTS engine.
 * Region is an accent preference; Android does not expose a reliable gender field.
 */
public final class VoiceSelectionPolicy {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[A-Z]{2}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*smtf\\d\\d.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*(?<!fe)male.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*smtm\\d\\d.*");

    public static final class Choice {
        public final String name, language, country;
        public final boolean network, installed;
        public final int quality, latency;
        public Choice(String name, String language, String country, boolean network, boolean installed, int quality, int latency) {
            this.name = name; this.language = language; this.country = country;
            this.network = network; this.installed = installed; this.quality = quality; this.latency = latency;
        }
        public String label() { return name + " · " + language + (country.isEmpty() ? "" : "-" + country)
                + (network ? " · necesita red" : " · sin red"); }
    }
    private VoiceSelectionPolicy() {}
    public static List<Choice> available(List<Choice> voices, boolean allowNetwork) {
        List<Choice> result = new ArrayList<>();
        if (voices != null) for (Choice voice : voices) {
            if (voice != null && voice.name != null && voice.language != null && voice.country != null
                    && voice.installed && "es".equalsIgnoreCase(voice.language) && (allowNetwork || !voice.network)) result.add(voice);
        }
        // Automatic selection still prefers installed offline speech when network is allowed.
        // A user's explicit, eligible voice choice takes precedence in select().
        result.sort(Comparator.comparing((Choice v) -> v.network)
                .thenComparingInt(v -> femininePriority(v.name))
                .thenComparingInt(v -> regionPriority(v.country))
                .thenComparing(Comparator.comparingInt((Choice v) -> v.quality).reversed())
                .thenComparingInt(v -> v.latency).thenComparing(v -> v.name));
        return result;
    }
    public static Choice select(List<Choice> voices, VoiceProfile profile) {
        if (profile == null) return null;
        List<Choice> choices = available(voices, profile.allowNetwork);
        for (Choice voice : choices) if (voice.name.equals(profile.voiceName)) return voice;
        return choices.isEmpty() ? null : choices.get(0);
    }

    /** Recheck a fresh engine descriptor before use: names alone do not prove offline eligibility. */
    public static boolean matchesSelected(Choice selected, Choice current, VoiceProfile profile) {
        return selected != null && current != null && profile != null
                && selected.name != null && selected.name.equals(current.name)
                && "es".equalsIgnoreCase(selected.language) && "es".equalsIgnoreCase(current.language)
                && selected.country != null && current.country != null
                && selected.country.equalsIgnoreCase(current.country)
                && selected.installed && current.installed
                && selected.network == current.network && (profile.allowNetwork || !current.network);
    }

    /** Match recognition to the selected Spanish voice; default to Mexican Spanish. */
    public static String recognitionLanguageTag(Choice selected) {
        if (selected == null || !"es".equalsIgnoreCase(selected.language) || selected.country == null) {
            return "es-MX";
        }
        String country = selected.country.toUpperCase(Locale.ROOT);
        if (REGEX_1.matcher(country).matches() || "419".equals(country)) return "es-" + country;
        return "es-MX";
    }

    /**
     * Idioma para reconocer al que habla: el del móvil si está en español (es-ES, es-MX…), porque su
     * paquete sin red es el que suele estar instalado; si no, el que corresponde a la voz de Salve.
     */
    public static String speakerLanguageTag(Locale device, String voiceTag) {
        if (device != null && "es".equalsIgnoreCase(device.getLanguage())) {
            String country = device.getCountry() == null ? "" : device.getCountry().toUpperCase(Locale.ROOT);
            return REGEX_1.matcher(country).matches() ? "es-" + country : "es-ES";
        }
        return voiceTag != null && voiceTag.matches("es-(?:[A-Z]{2}|419)") ? voiceTag : "es-ES";
    }

    /**
     * Salve tiene voz femenina. Android no informa del género, pero algunos motores lo ponen en el
     * nombre: «…#female_1…» / «…#male_1…» (Google) o «SMTf00» / «SMTm00» (Samsung). Las que lo dicen
     * van primero; las masculinas, al final; el resto, en medio. Una voz elegida por Bryan siempre manda.
     */
    static int femininePriority(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.contains("female") || n.contains("femenin") || REGEX_2.matcher(n).matches()) return 0;
        if (REGEX_3.matcher(n).matches() || n.contains("masculin") || REGEX_4.matcher(n).matches()) return 2;
        return 1;
    }

    private static int regionPriority(String country) {
        switch (country.toUpperCase(Locale.ROOT)) {
            case "MX": return 0;
            case "US": return 1;
            case "419":
            case "AR": case "BO": case "CL": case "CO": case "CR": case "CU":
            case "DO": case "EC": case "GT": case "HN": case "NI": case "PA":
            case "PE": case "PR": case "PY": case "SV": case "UY": case "VE":
                return 2;
            case "": return 3;
            case "ES": return 4;
            default: return 5;
        }
    }
}
