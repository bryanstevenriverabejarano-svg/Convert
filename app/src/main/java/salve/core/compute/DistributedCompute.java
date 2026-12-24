package salve.core.compute;

import android.content.Context;
import android.os.Looper;
import salve.core.ModelResult;
import java.util.List;
import java.util.function.Supplier;

/** App-owned orchestration; a node receives only the current prompt, never the memory database. */
public final class DistributedCompute {
    private final ComputeNodeStore store;
    private final ComputeRouter router;
    private final ComputeHttpTransport transport;
    public DistributedCompute(Context context) {
        store = new ComputeNodeStore(context);
        transport = new ComputeHttpTransport(context);
        router = new ComputeRouter(transport, () -> System.nanoTime() / 1_000_000L);
    }
    public boolean enabled() { return store.enabled(); }
    public void setEnabled(boolean enabled) { store.setEnabled(enabled); }
    public String status() { return enabled() ? (!store.registryReadable() ? "Registro de nodos inaccesible; conservado" : router.status()) : "Nodos desactivados"; }
    /**
     * Solo en un nodo, o nada: sin satélites ni modelo del teléfono. Para trabajos que se plantean de otra
     * forma si hay un modelo grande disponible (una ventana de código mayor, por ejemplo); quien llama
     * decide qué hacer si no lo hay.
     */
    public ModelResult generateOnNode(String prompt, String role) {
        ModelResult none = ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Sin nodo utilizable", 0);
        if (!enabled() || Looper.myLooper() == Looper.getMainLooper()) return none;
        long revision = store.revision();
        java.util.function.BooleanSupplier stopped =
                () -> Thread.currentThread().isInterrupted() || !store.enabled() || store.revision() != revision;
        try { return router.generateOnNode(store.loadActive(), role, prompt, stopped, () -> none); }
        catch (IllegalStateException inaccessible) { return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "Registro de nodos inaccesible", 0); }
    }

    public ModelResult generate(String prompt, String role, Supplier<ModelResult> local) {
        if (!enabled() || Looper.myLooper() == Looper.getMainLooper()) return local.get();
        long revision = store.revision();
        List<ComputeNode> nodes;
        try { nodes = store.loadActive(); } catch (IllegalStateException inaccessible) { return local.get().withPhoneFallback(); }
        java.util.function.BooleanSupplier stopped =
                () -> Thread.currentThread().isInterrupted() || !store.enabled() || store.revision() != revision;
        // Solo nodos registrados; el respaldo nunca deriva tareas a un satélite experimental.
        return router.generate(nodes, true, role, prompt, stopped, local);
    }
}
