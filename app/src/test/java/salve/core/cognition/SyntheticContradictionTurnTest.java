package salve.core.cognition;

import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;

/** Model-independent regression for receipt provenance in the actual cognitive loop. */
public class SyntheticContradictionTurnTest {
    private static final String REQUEST = "En un caso inventado una nota dice que Julia es capitana y otra que Julia no es capitana. ¿Se contradicen? Explica.";
    private static final String CALL = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"logic.compare\",\"arguments\":{}}}";

    @Test public void visibleReceiptDoesNotCertifyAnIncorrectGeneratedExplanation() {
        AtomicInteger calls = new AtomicInteger();
        Map<String, CognitiveTurn.Tool> offered = Collections.singletonMap(
                SyntheticContradictionCheck.TOOL, new CognitiveTurn.Tool(SyntheticContradictionCheck.DESCRIPTION,
                        args -> {
                            calls.incrementAndGet();
                            CognitiveReply.fields(args);
                            return new CognitiveTurn.Receipt(SyntheticContradictionCheck.verifiedReceipt(REQUEST));
                        }));
        CognitiveTurn.Outcome result = CognitiveTurn.run((receipts, repair, remaining) ->
                ModelResult.success(receipts.size() == 0 ? CALL
                        : "{\"mode\":\"respond\",\"message\":\"Las dos notas son ciertas.\",\"action\":null}", 1),
                offered, () -> false, SyntheticContradictionCheck.TOOL);
        assertEquals(1, calls.get());
        assertTrue(result.result.isSuccess());
        String display = result.result.getText();
        assertTrue(display.contains("Incompatibles si describen la misma situación y momento"));
        assertTrue(display.contains("Explicación del modelo (sin verificación adicional):"));
        assertTrue(display.endsWith("Las dos notas son ciertas."));
    }
}
