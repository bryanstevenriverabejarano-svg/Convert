package salve.core.agent;

import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** A bounded replay uses the same invocation identity, never a new operation. */
final class AgentReceiptRecovery {
    private AgentReceiptRecovery() { }

    interface Call<T> { T execute() throws IOException; }

    /** The host cannot tell whether an external action completed. */
    static class Unconfirmed extends IOException {
        Unconfirmed() { super("No se pudo confirmar el recibo de la herramienta."); }
    }

    /** A response was received but not an admissible receipt: do not resend it blindly. */
    static final class NonReceipt extends Unconfirmed { }

    static <T> T once(Call<T> sameRequest, BooleanSupplier stopped) throws IOException {
        check(stopped);
        try {
            T receipt = sameRequest.execute();
            check(stopped);
            return receipt;
        } catch (NonReceipt knownResponse) {
            throw knownResponse;
        } catch (javax.net.ssl.SSLException invalidSecureTransport) {
            throw new NonReceipt();
        } catch (IOException lostReceipt) {
            check(stopped);
            // Durable bridge receipts are keyed by this exact request's Idempotency-Key.
            // Retry once, even if the first request had already executed. No new UUID.
            try {
                T receipt = sameRequest.execute();
                check(stopped);
                return receipt;
            } catch (IOException stillUnknown) {
                check(stopped);
                throw new Unconfirmed();
            }
        }
    }

    private static void check(BooleanSupplier stopped) {
        if (Thread.currentThread().isInterrupted() || stopped.getAsBoolean())
            throw new CancellationException();
    }
}
