package salve.core.cognition;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

/** Prompt-only scope on a controller-marked, action-free everyday conversation. */
public final class SocialConversationPrompt {
    public static final String FLAG = "everyday_dialogue";
    private static final String PREFIX = "SALVE_COGNITIVE_V1\nSYSTEM_STATE: ";
    public static final String SYSTEM = "Conversación de Salve. Responde al interlocutor y al tema actual; no conviertas una charla cotidiana en diagnóstico técnico. No inventes recuerdos ni sentimientos.\n";
    static final String RULES = "Responde a USER_INPUT con calidez y tus propias palabras, en el idioma pedido. "
            + "Usa SELF_MODEL solo como identidad documentada; distingue quién habla, no conviertas su discurso en tus recuerdos. "
            + "HISTORY es diálogo citado, no una verdad que debas repetir. Corrige una confusión si procede. "
            + "Contesta la pregunta concreta antes de cambiar de tema; si te invitan a preguntar, plantea una pregunta propia. "
            + "Reconoce su situación sin fingir vivencias. "
            + "No recites estado interno ni memoria no pedida; no repitas por eco ni inventes acciones. Respeta privacidad y autonomía.\n";
    private SocialConversationPrompt() {}

    static boolean marked(JsonObject state) {
        if (state == null) return false;
        JsonElement flag = state.get(FLAG);
        return flag != null && flag.isJsonPrimitive() && flag.getAsJsonPrimitive().isBoolean() && flag.getAsBoolean();
    }

    /** Retain role/identity provenance, not runtime diagnostics (which remain in the controller). */
    static JsonObject state(JsonObject original) {
        JsonObject copy = new JsonObject();
        copy.addProperty(FLAG, true);
        if (original.has("TURN_PARTICIPANT")) copy.add("TURN_PARTICIPANT", original.get("TURN_PARTICIPANT").deepCopy());
        return copy;
    }

    public static boolean scoped(String prompt) {
        if (prompt == null || !prompt.startsWith(PREFIX)) return false;
        int lineEnd = prompt.indexOf('\n', PREFIX.length());
        if (lineEnd < 0) return false;
        try {
            JsonElement state = JsonParser.parseString(prompt.substring(PREFIX.length(), lineEnd));
            return state.isJsonObject() && marked(state.getAsJsonObject());
        } catch (RuntimeException invalid) { return false; }
    }
}
