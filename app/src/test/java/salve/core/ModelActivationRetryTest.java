package salve.core;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

/** Reintentar la carga dejando que Android libere memoria, sin reintentar lo cancelado. */
public class ModelActivationRetryTest {
    private static ModelResult fail() { return ModelResult.failure(ModelResult.Status.ERROR, "sin memoria", 0L); }
    private static ModelResult ok() { return ModelResult.success("Hola", 1L); }

    @Test public void retriesUntilItLoads() {
        AtomicInteger tries = new AtomicInteger();
        List<Long> pauses = new ArrayList<>();
        ModelResult r = ModelActivationRetry.run(() -> tries.incrementAndGet() < 3 ? fail() : ok(),
                4, 6000, () -> false, pauses::add);
        assertTrue(r.isSuccess());
        assertEquals(3, tries.get());
        assertEquals("pausa antes de cada reintento", 2, pauses.size());
    }

    @Test public void givesUpAfterTheLastAttemptAndKeepsTheReason() {
        AtomicInteger tries = new AtomicInteger();
        ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet(); return fail(); },
                4, 1, () -> false, ms -> { });
        assertFalse(r.isSuccess());
        assertEquals(4, tries.get());
        assertEquals("sin memoria", r.getError());
    }

    @Test public void aSlowModelIsNotRetried() {
        // Lo que pasó con el Qwen 9B: «comprobando una respuesta» varios minutos, reintento tras reintento.
        AtomicInteger tries = new AtomicInteger();
        ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet();
                return ModelResult.failure(ModelResult.Status.ERROR, "El modelo local agotó el tiempo de respuesta", 0L); },
                4, 1, () -> false, ms -> { });
        assertEquals("un fallo que no es de memoria no se repite", 1, tries.get());
        assertFalse(r.isSuccess());
        assertTrue(ModelActivationRetry.memoryProblem(ModelResult.failure(ModelResult.Status.ERROR,
                "RAM insuficiente para Qwen 3.5 4B sin censura.", 0L)));
        assertTrue(ModelActivationRetry.memoryProblem(ModelResult.failure(ModelResult.Status.ERROR,
                "No se pudo reservar memoria para el contexto GGUF", 0L)));
    }

    @Test public void neverRetriesWhatBryanCancelled() {
        AtomicInteger tries = new AtomicInteger();
        ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet();
                return ModelResult.failure(ModelResult.Status.CANCELLED, "pausado", 0L); },
                4, 1, () -> false, ms -> { });
        assertEquals(ModelResult.Status.CANCELLED, r.getStatus());
        assertEquals(1, tries.get());
        AtomicInteger later = new AtomicInteger();
        ModelResult cancelled = ModelActivationRetry.run(() -> { later.incrementAndGet(); return fail(); },
                4, 1, () -> later.get() >= 2, ms -> { });
        assertEquals("se para en cuanto se cancela", 2, later.get());
        assertEquals(ModelResult.Status.CANCELLED, cancelled.getStatus());
    }

    @Test public void alreadyCancelledNeverStartsTheFirstLoad() {
        AtomicInteger tries = new AtomicInteger();
        ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet(); return ok(); },
                4, 1, () -> true, ms -> org.junit.Assert.fail("no debe esperar"));
        assertEquals(ModelResult.Status.CANCELLED, r.getStatus());
        assertEquals(0, tries.get());
    }

    @Test public void cancellationInBackoffNeverStartsAnotherLoad() {
        AtomicInteger tries = new AtomicInteger();
        AtomicBoolean stopped = new AtomicBoolean();
        ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet(); return fail(); },
                4, 1, stopped::get, ms -> stopped.set(true));
        assertEquals(ModelResult.Status.CANCELLED, r.getStatus());
        assertEquals(1, tries.get());
    }

    @Test public void interruptionInBackoffReportsCancellationAndPreservesInterruptFlag() {
        AtomicInteger tries = new AtomicInteger();
        try {
            ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet(); return fail(); },
                    4, 1, () -> false, ms -> { throw new InterruptedException(); });
            assertEquals(ModelResult.Status.CANCELLED, r.getStatus());
            assertEquals(1, tries.get());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // no contaminar los demás tests
        }
    }

    @Test public void alreadyInterruptedNeverStartsTheFirstLoad() {
        AtomicInteger tries = new AtomicInteger();
        Thread.currentThread().interrupt();
        try {
            ModelResult r = ModelActivationRetry.run(() -> { tries.incrementAndGet(); return ok(); },
                    4, 1, () -> false, ms -> org.junit.Assert.fail("no debe esperar"));
            assertEquals(ModelResult.Status.CANCELLED, r.getStatus());
            assertEquals(0, tries.get());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test public void successfulActivationRemainsSuccessfulWhenCancellationRacesWithCompletion() {
        AtomicBoolean stopped = new AtomicBoolean();
        ModelResult result = ModelActivationRetry.run(() -> { stopped.set(true); return ok(); },
                4, 1, stopped::get, ms -> org.junit.Assert.fail("no debe esperar"));
        assertTrue("la activación ya terminó; no se afirma que se revirtió", result.isSuccess());
    }
}
