package salve.data.db;

/** Minimal read-only lexical projection: no duplicate binary payload or unrelated fields. */
public final class RecuerdoLexicalRow {
    public int id;
    public long timestamp;
    public String frase, etiquetas;
}
