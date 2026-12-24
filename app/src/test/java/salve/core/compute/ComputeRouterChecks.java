package salve.core.compute;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import salve.core.ModelResult;

/** Executable contract checks without Android, network, models or external test dependencies. */
public final class ComputeRouterChecks {
    private static final ComputeNode A = new ComputeNode("a", "PC", "https://pc.example:8443", "x".repeat(40));
    private static final ComputeNode B = new ComputeNode("b", "GPU", "https://gpu.example", "y".repeat(40));
    private static class Transport implements ComputeRouter.Transport {
        int probes, generations; String selected, output = "remoto";
        boolean failHealth, failGenerate, cancel; int slotsA = 1, slotsB = 2, capacity = 48000;
        Runnable onGenerate = () -> {};
        public ComputeRouter.Health health(ComputeNode n, BooleanSupplier stopped) throws IOException {
            probes++;
            if (failHealth) throw new IOException();
            return new ComputeRouter.Health("modelo", n.id.equals("a") ? slotsA : slotsB, capacity, 2048);
        }
        public String generate(ComputeNode n, ComputeRouter.Health health, String id, String role, String prompt,
                BooleanSupplier stopped) throws IOException {
            generations++; selected = n.id; UUID.fromString(id);
            onGenerate.run();
            if (cancel) throw new CancellationException();
            if (failGenerate) throw new IOException();
            return output;
        }
    }
    private static class Case {
        Transport transport = new Transport(); long now; int local;
        AtomicBoolean stopped = new AtomicBoolean();
        ComputeRouter router = new ComputeRouter(transport, () -> now);
        ModelResult run(boolean enabled, String role, String prompt, ComputeNode... nodes) {
            return router.generate(Arrays.asList(nodes), enabled, role, prompt, stopped::get,
                    () -> { local++; return ModelResult.success("local", 0).withProvider("Gemma local"); });
        }
    }
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
    public static void main(String[] args) { run(); System.out.println("Compute router and response origin: all checks passed"); }
    private static void wantedOnNode() {
        // Un trabajo corto que normalmente se queda en el teléfono va al nodo si quien llama lo pide…
        Case c = new Case();
        ModelResult r = c.router.generateOnNode(Arrays.asList(A, B), "PLANIFICADOR", "parche corto", c.stopped::get,
                () -> { c.local++; return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "sin nodo", 0); });
        check(r.isSuccess() && r.getProvider().startsWith("Nodo GPU") && c.local == 0 && c.transport.generations == 1, "wanted work goes to the freest node");
        // …y si no hay nodo utilizable devuelve lo que diga quien llama, sin inventar una respuesta.
        Case d = new Case(); d.transport.failHealth = true;
        ModelResult none = d.router.generateOnNode(Arrays.asList(A), "PLANIFICADOR", "parche corto", d.stopped::get,
                () -> { d.local++; return ModelResult.failure(ModelResult.Status.UNAVAILABLE, "sin nodo", 0); });
        check(!none.isSuccess() && d.local == 1 && d.transport.generations == 0, "no usable node reports unavailable");
        // Los límites siguen: un rol desconocido o un prompt enorme no salen del teléfono.
        Case e = new Case();
        e.router.generateOnNode(Arrays.asList(A), "ROL_INVENTADO", "x", e.stopped::get, () -> { e.local++; return ModelResult.success("local", 0); });
        e.router.generateOnNode(Arrays.asList(A), "PLANIFICADOR", "x".repeat(ComputeRouter.MAX_PROMPT_CHARS + 1), e.stopped::get,
                () -> { e.local++; return ModelResult.success("local", 0); });
        check(e.local == 2 && e.transport.probes == 0, "wanted work keeps role and size limits");
    }

    private static void responseOrigin() {
        Case c = new Case();
        check("Móvil".equals(c.run(true, "CONVERSACIONAL", "hola", A).responseOrigin()), "ordinary local route");
        check("Móvil".equals(c.run(true, "NARRADOR", "cuento").responseOrigin()), "empty registry is ordinary local");
        ModelResult node = c.run(true, "NARRADOR", "cuento", A);
        check("Nodo PC / modelo".equals(node.responseOrigin()), "confirmed node");
        c.transport.failGenerate = true;
        ModelResult fallback = c.run(true, "NARRADOR", "cuento", A);
        check("Móvil (nodo no disponible)".equals(fallback.responseOrigin()), "fallback is tied to response");
        check("Móvil (nodo no disponible)".equals(fallback.withDisplayText("respuesta").responseOrigin()), "display text keeps route");
        check("Nodo PC / modelo".equals(node.responseOrigin()), "later fallback cannot mutate a previous response");
        check(ModelResult.success("texto del controlador", 0).responseOrigin() == null, "unverified provider stays unknown");
        check(ModelResult.failure(ModelResult.Status.ERROR, "error", 0).withPhoneFallback().responseOrigin() == null,
                "failed fallback never claims a response");
        check("Gemini Flash".equals(ModelResult.success("ok", 0).withProvider("Gemini Flash").responseOrigin()), "cloud is not the phone");
    }

    public static void run() {
        wantedOnNode();
        responseOrigin();
        Case c = new Case();
        check(c.run(false, "NARRADOR", "cuento", A).getText().equals("local") && c.transport.probes == 0, "disabled is offline");
        c = new Case(); c.run(true, "CONVERSACIONAL", "hola", A);
        check(c.local == 1 && c.transport.probes == 0, "short chat stays local");
        c = new Case(); c.run(true, "NARRADOR", "cuento");
        check(c.local == 1 && c.transport.probes == 0, "no nodes falls back");
        c = new Case(); ModelResult r = c.run(true, "NARRADOR", "cuento", A, B);
        check(c.local == 0 && "b".equals(c.transport.selected) && r.getProvider().contains("GPU"), "select free capacity and attribute result");
        c = new Case(); c.transport.slotsA = 0; c.transport.slotsB = 0; c.run(true, "REFLEXION", "recuerdos", A, B);
        check(c.local == 1 && c.transport.generations == 0, "busy nodes never run");
        c = new Case(); c.transport.capacity = 2; c.run(true, "NARRADOR", "cuento", A);
        check(c.local == 1 && c.transport.generations == 0, "capacity mismatch");
        c = new Case(); c.transport.failHealth = true; c.run(true, "NARRADOR", "cuento", A);
        check(c.local == 1 && c.transport.generations == 0, "unavailable health");
        c = new Case(); c.transport.failGenerate = true; c.run(true, "NARRADOR", "cuento", A, B);
        check(c.local == 1 && c.transport.generations == 1, "one remote generation then local on error");
        c = new Case(); c.transport.failHealth = true; c.run(true, "NARRADOR", "cuento", A); c.transport.failHealth = false;
        c.run(true, "NARRADOR", "cuento", A); check(c.transport.probes == 1, "circuit open avoids repeated timeout");
        c.now = 60001; c.run(true, "NARRADOR", "cuento", A); check(c.transport.generations == 1, "circuit recovers");
        c = new Case(); c.stopped.set(true); r = c.run(true, "NARRADOR", "cuento", A);
        check(c.transport.probes == 0 && c.local == 0 && r.getStatus() == ModelResult.Status.CANCELLED, "cancel before starts nothing");
        c = new Case(); c.transport.cancel = true; r = c.run(true, "NARRADOR", "cuento", A);
        check(c.local == 0 && r.getStatus() == ModelResult.Status.CANCELLED, "cancel during does not fallback");
        c = new Case(); c.transport.onGenerate = () -> {}; AtomicBoolean revoked = c.stopped;
        c.transport.onGenerate = () -> revoked.set(true); r = c.run(true, "NARRADOR", "cuento", A);
        check(c.local == 0 && r.getStatus() == ModelResult.Status.CANCELLED, "revoked result discarded");
        c = new Case(); c.transport.output = " "; c.run(true, "SINTETIZADOR", "texto", A);
        check(c.local == 1, "empty output fails over");
        c = new Case(); c.transport.output = "x".repeat(64001); c.run(true, "SINTETIZADOR", "texto", A);
        check(c.local == 1, "oversized output fails over");
        c = new Case(); c.run(true, "CONVERSACIONAL", "x".repeat(6000), A);
        check(c.local == 0 && c.transport.generations == 1, "long context delegates");
        c = new Case(); c.run(true, "NARRADOR", "x".repeat(48001), A);
        check(c.local == 1 && c.transport.probes == 0, "oversized input never sent");
        for (String invalid : Arrays.asList("http://host", "https://user:pass@host", "https://host/path", "https://host?q=x", "https://host#f", "https://host:0")) {
            try { ComputeNode.endpoint(invalid); throw new AssertionError("accepted " + invalid); }
            catch (IllegalArgumentException expected) { }
        }
        check(ComputeNode.endpoint("https://192.168.1.10:8443/").equals("https://192.168.1.10:8443"), "explicit LAN TLS node allowed");
        c = new Case(); c.run(true, "shell", "code", A);
        check(c.local == 1 && c.transport.probes == 0, "unknown role never delegated");
    }
}
