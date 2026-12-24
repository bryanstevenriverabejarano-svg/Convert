package salve.core.voice;

/** Exact affirmative local diagnostic commands. Free-form speech is never a diagnostic action. */
public enum VoiceLabIntent {
    NONE, START, FINISH;
    public static VoiceLabIntent parse(String normalized) {
        if (normalized == null) return NONE;
        if (normalized.matches("(salve )?(inicia|iniciar|empieza|comienza|haz) (el |un |una )?(examen de voz|prueba de voz|voicelab|voice lab)")) return START;
        if (normalized.matches("(salve )?(termina|finaliza|deten|acaba|dame|genera|descarga|guarda|exporta) (el |un )?(examen de voz|prueba de voz|voicelab|voice lab|informe de voz|informe del examen de voz)")) return FINISH;
        return NONE;
    }
}
