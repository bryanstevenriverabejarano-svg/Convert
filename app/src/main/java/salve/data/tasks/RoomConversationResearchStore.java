package salve.data.tasks;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import com.google.gson.Gson;
import salve.core.tasks.ResearchReceipt;
import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoEntity;
import salve.data.db.SyncEventEntity;
import salve.data.sync.CloudMemoryImporter;

/** Ordinary chat research joins the same indexed memory and optional cloud outbox as tasks. */
public final class RoomConversationResearchStore {
    public static final String TAG = "busqueda_conversacional";
    private final MemoriaDatabase db;
    private final BooleanSupplier syncEnabled;
    public RoomConversationResearchStore(MemoriaDatabase db, BooleanSupplier syncEnabled) {
        this.db = db; this.syncEnabled = syncEnabled;
    }

    public boolean archive(String turnId, String question, ResearchReceipt receipt, long now,
                           BooleanSupplier stopped) {
        if (!TaskStoreGuards.canonicalTurn(turnId) || now <= 0)
            throw new IllegalArgumentException("Identificador o fecha de investigación inválidos");
        if (question == null || question.trim().isEmpty() || question.length() > 2048)
            throw new IllegalArgumentException("Tema inválido");
        ConversationResearchEvidence frozen=ConversationResearchEvidence.snapshot(question,receipt);
        String tag = "research-turn:" + turnId;
        String expectedText = "Investigación pública solicitada: " + question.trim()
                + "\nResultado " + frozen.status + " (síntesis o extractos, no hecho personal confirmado):\n"
                + frozen.answer;
        try {
            return db.runInTransaction(() -> {
                check(stopped);
                RecuerdoEntity existing=db.recuerdoDao().ultimoPorEtiqueta(tag);
                if(existing!=null) {
                    check(stopped);
                    // A legacy row without proof or a conflicting receipt is not a confirmed retry.
                    return frozen.metadata.equals(existing.binario)
                            && expectedText.equals(existing.frase) && existing.timestamp > 0
                            && salve.data.db.StoredMemoryTags.contains(existing.etiquetas,TAG)
                            && salve.data.db.StoredMemoryTags.contains(existing.etiquetas,"investigacion_publica")
                            && salve.data.db.StoredMemoryTags.contains(existing.etiquetas,"fuentes_externas")
                            && salve.data.db.StoredMemoryTags.contains(existing.etiquetas,frozen.tag);
                }
                RecuerdoEntity memory = new RecuerdoEntity();
                memory.frase = expectedText;
                // This typed envelope is local metadata, not decoded as legacy binary text
                // and not included in the cloud payload. The digest permits exact retry checks.
                memory.binario=frozen.metadata;
                memory.emocion = "no evaluada"; memory.intensidad = 5; memory.timestamp = now;
                memory.etiquetas = new Gson().toJson(Arrays.asList("investigacion_publica", "fuentes_externas", TAG, tag, frozen.tag));
                db.recuerdoDao().insertRecuerdo(memory);
                if (syncEnabled.getAsBoolean()) {
                    // Preserve the local outbox intent, unbound to a destination/grant.
                    // Cloud07 holds unbound events locally; no automatic consent is inferred.
                    SyncEventEntity event = new SyncEventEntity();
                    event.payload = CloudMemoryImporter.serialize(memory); event.createdAt = now;
                    db.syncEventDao().insert(event);
                }
                check(stopped); // Cancelled output rolls back memory and outbox together.
                return true;
            });
        } catch (CancellationException cancelled) { return false; }
    }

    public RecuerdoEntity latest() { return db.recuerdoDao().ultimoPorEtiqueta(TAG); }

    private static void check(BooleanSupplier stopped) {
        if (Thread.currentThread().isInterrupted() || stopped.getAsBoolean()) throw new CancellationException();
    }
}
