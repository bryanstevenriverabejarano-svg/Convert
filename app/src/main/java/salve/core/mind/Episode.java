package salve.core.mind;

import salve.core.memory.MemoryProvenance;
import salve.data.db.RecuerdoEntity;

/** Una experiencia registrada (normalmente un recuerdo de Room) que los ciclos pueden citar. */
public final class Episode {
    public final String id;
    public final String text;
    public final long at;
    /** Controller metadata, not content or proof of the statement itself. */
    public enum AuthorProvenance { LEGACY_UNSPECIFIED, VERIFIED_OWNER, UNVERIFIED_USER, OTHER }
    private final AuthorProvenance authorProvenance;

    public Episode(String id, String text, long at) {
        this(id, text, at, AuthorProvenance.LEGACY_UNSPECIFIED);
    }

    private Episode(String id, String text, long at, AuthorProvenance authorProvenance) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Episodio sin identificador.");
        this.id = id.trim();
        this.text = text == null ? "" : text;
        this.at = at;
        this.authorProvenance = authorProvenance;
    }

    public AuthorProvenance authorProvenance() { return authorProvenance; }

    /** Keep id, timestamp and text byte-for-byte compatible with the existing citation digest. */
    public static Episode fromStoredMemory(RecuerdoEntity row) {
        if (row == null || row.frase == null || row.frase.trim().isEmpty()) return null;
        String kind = MemoryProvenance.kind(row);
        if ("configuracion_sistema".equals(kind)) return null;
        AuthorProvenance provenance = MemoryProvenance.isFictionArtifact(row) || !"declaracion_usuario".equals(kind) ? AuthorProvenance.OTHER
                : MemoryProvenance.isVerifiedOwnerDeclaration(row) ? AuthorProvenance.VERIFIED_OWNER
                : AuthorProvenance.UNVERIFIED_USER;
        return new Episode(memoryId(row.id), "[" + kind + "] " + row.frase, row.timestamp, provenance);
    }

    /** Identificador estable con el mismo formato que usa la memoria conversacional. */
    public static String memoryId(long recordId) { return "recuerdos:" + recordId; }

    /** Devuelve el número de recuerdo o -1 si el identificador no procede de la tabla de recuerdos. */
    public long memoryNumber() {
        if (!id.startsWith("recuerdos:")) return -1;
        try { return Long.parseLong(id.substring("recuerdos:".length())); }
        catch (NumberFormatException e) { return -1; }
    }
}
