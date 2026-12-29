package salve.core.memory;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.Set;
import salve.data.db.RecuerdoEntity;

/** Storage location does not determine who made a statement or whether it is true. */
public final class MemoryProvenance {
    private MemoryProvenance() { }
    public static boolean hasTag(RecuerdoEntity record, String tag) { return tags(record).contains(tag); }
    /** The current dispatch is present in USER_INPUT, never a prior recalled episode.
     * Exact provenance only: equal wording, matching dates and legacy records are not proof. */
    public static boolean isCurrentEpisode(RecuerdoEntity record, EpisodeOrigin current) {
        return current != null && hasTag(record, current.idTag());
    }
    public static String kind(RecuerdoEntity record) {
        Set<String> tags = tags(record);
        if (tags.contains(ExplicitMemorySave.NOTE_TAG)) return ExplicitMemorySave.NOTE_TAG;
        if (tags.contains("sintesis_agente") || tags.contains("consolidacion_semantica")) return "sintesis_agente";
        if (tags.contains("investigacion_publica") || tags.contains("fuentes_externas")) return "investigacion_publica";
        if (tags.contains("manifiesto") || tags.contains("identidad_creativa")) return "configuracion_sistema";
        if (tags.contains("hecho_usuario") || tags.contains("user_message") || tags.contains("voice_message"))
            return "declaracion_usuario";
        return "registro_sin_autoria_confirmada";
    }
    /** Exact stored provenance, never guess fiction from a word in the record's text. */
    public static boolean isFictionArtifact(RecuerdoEntity record) {
        return isFictionArtifact(tags(record));
    }
    private static boolean isFictionArtifact(Set<String> tags) {
        return tags.contains("ficcion") || (tags.contains("cuento") && tags.contains("mi_cuento"));
    }
    /** A user utterance is not proof of the verified owner. This marker is reserved for
     * an identity-aware writer; existing rows are deliberately not upgraded. */
    public static boolean isVerifiedOwnerDeclaration(RecuerdoEntity record) {
        Set<String> tags = tags(record);
        return "declaracion_usuario".equals(kind(record)) && tags.contains("hecho_usuario")
                && tags.contains("autor_propietario_verificado") && !tags.contains("autor_desconocido")
                && !tags.contains("autor_invitado") && !isFictionArtifact(tags);
    }
    public static boolean isPersonalCandidate(RecuerdoEntity record) {
        String kind = kind(record);
        return !kind.equals("investigacion_publica") && !kind.equals("configuracion_sistema") && !kind.equals("sintesis_agente");
    }
    public static String storage(RecuerdoEntity record) {
        return hasTag(record, "pcloud") ? "pcloud_restaurado" : "registro_persistido";
    }
    private static Set<String> tags(RecuerdoEntity record) {
        Set<String> result = new HashSet<>();
        if (record == null || record.etiquetas == null || record.etiquetas.length() > 8192) return result;
        try {
            JsonElement json = JsonParser.parseString(record.etiquetas);
            if (json.isJsonArray()) for (JsonElement tag : json.getAsJsonArray())
                if (tag.isJsonPrimitive() && tag.getAsJsonPrimitive().isString()) result.add(tag.getAsString());
        } catch (RuntimeException malformed) { /* Legacy untyped records stay unclassified. */ }
        return result;
    }
}
