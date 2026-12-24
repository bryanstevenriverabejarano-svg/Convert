package salve.core.trace;
import org.junit.Test;
import static org.junit.Assert.*;
public class PerformanceMetricTest {
    @Test public void acceptsTypedMetricsAndDropsUnknownSuffix() {
        assertEquals("primera palabra en 1,5 s · 10 palabras", PerformanceMetric.metricText("VELOCIDAD",
                "primera palabra en 1,5 s · 10 palabras · MARKER_PRIVADO"));
        assertEquals("Inferencia 1 (primera): 2.0 s", PerformanceMetric.metricText("RENDIMIENTO DEL MODELO",
                "Inferencia 1 (primera): 2.0 s · MARKER_PRIVADO"));
        assertNull(PerformanceMetric.metricText("TIEMPO DEL TURNO", "MARKER_PRIVADO"));
        String nativeStats = "Inferencia 2 (tras 1 recibo(s)): 1.0 s · NPU Hexagon: leyó 25 tokens (+12 ya en caché) en 0.1 s; escribió 7 en 0.9 s";
        assertEquals(nativeStats, PerformanceMetric.metricText("RENDIMIENTO DEL MODELO", nativeStats + " MARKER_PRIVADO"));
        String total = "1 inferencia(s): modelo 2.0 s, herramientas y resto 0.1 s, total 2.1 s";
        assertEquals(total, PerformanceMetric.metricText("TIEMPO DEL TURNO", total));
    }
}
