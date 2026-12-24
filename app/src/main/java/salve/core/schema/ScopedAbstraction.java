package salve.core.schema;
import java.util.function.BooleanSupplier;
/** A model proposal may be stored only while the original authorized turn still owns it. */
public final class ScopedAbstraction {
    private ScopedAbstraction() {}
    @FunctionalInterface public interface Generator { String generate(String prompt) throws Exception; }
    @FunctionalInterface public interface CommitGate { boolean commit(BooleanSupplier mutation); }
    public static ConceptStore.Concept run(ConceptStore store, String concept, String context,
            boolean useModel, Generator model, BooleanSupplier current, CommitGate gate) {
        if (!current.getAsBoolean()) return null;
        ConceptStore.Concept known = store.find(concept);
        if (known != null) return current.getAsBoolean() ? known : null;
        if (useModel) {
            ConceptStore.Concept candidate = null;
            try {
                String raw = model.generate(ConceptStore.prompt(concept,context));
                if (!current.getAsBoolean()) return null;
                candidate = ConceptStore.parse(concept,raw,"hipótesis de conversación");
            } catch (Exception unavailable) { /* no verified result */ }
            if (candidate != null) {
                ConceptStore.Concept proposal = candidate;
                return current.getAsBoolean() && gate.commit(() -> store.putConfirmed(proposal))
                        && current.getAsBoolean() ? proposal : null;
            }
        }
        if (current.getAsBoolean()) gate.commit(() -> store.queueConfirmed(concept));
        return null;
    }
}
