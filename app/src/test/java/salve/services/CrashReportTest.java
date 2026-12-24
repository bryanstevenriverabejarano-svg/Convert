package salve.services;

import static org.junit.Assert.*;
import org.junit.Test;

/** El informe de un cierre por señal dice lo medido y marca como probable lo que deduce. */
public class CrashReportTest {
    @Test public void aKillWhileHoldingAThirdOfTheRamPointsAtMemory() {
        String text = DiagnosticSummary.signalDetail(9, 100, 4166, 11264, true);
        assertTrue(text, text.startsWith("Señal 9 (SIGKILL: terminación por señal; causa raíz no establecida); Salve estaba en pantalla."));
        assertTrue(text, text.contains("Ocupaba 4166 MB de 11264 MB del teléfono (37 %)."));
        assertFalse(text, text.contains("Probable: Android la cerró para recuperar memoria"));
        assertTrue(text, text.contains("causa raíz no establecida"));
        assertTrue(DiagnosticSummary.signalDetail(9, 100, 4166, 11264, false).contains("no distinguir ese caso"));
    }

    @Test public void aSmallProcessKilledInBackgroundIsNotBlamedOnMemory() {
        String text = DiagnosticSummary.signalDetail(9, 400, 300, 11264, true);
        assertTrue(text, text.contains("estaba en segundo plano"));
        assertTrue(text, text.contains("no prueba falta de memoria"));
        assertTrue(DiagnosticSummary.signalDetail(9, 125, 300, 11264, true).contains("servicio en primer plano"));
    }

    @Test public void diagnosticNeverCopiesPrivateExceptionContent() {
        IllegalArgumentException outer = new IllegalArgumentException("MARCADOR PRIVADO FICTICIO",
                new IllegalStateException("OTRO MARCADOR PRIVADO"));
        outer.setStackTrace(new StackTraceElement[]{new StackTraceElement("MARCADOR", "MARCADOR", "MARCADOR", 1)});
        String summary = DiagnosticSummary.describe(outer);
        assertTrue(summary.contains("IllegalArgumentException"));
        assertTrue(summary.contains("profundidad de pila: 1"));
        assertFalse(summary.contains("MARCADOR"));
        assertFalse(summary.contains("OTRO"));
    }

    @Test public void otherSignalsAreNamedWithoutGuessingACause() {
        assertTrue(DiagnosticSummary.signalDetail(6, 100, 4000, 11264, true).contains("SIGABRT: señal de aborto"));
        assertTrue(DiagnosticSummary.signalDetail(11, 100, 4000, 11264, true).contains("SIGSEGV"));
        assertFalse(DiagnosticSummary.signalDetail(11, 100, 4000, 11264, true).contains("Probable"));
        assertTrue(DiagnosticSummary.signalDetail(31, 100, 10, 0, true).contains("señal poco habitual"));
        assertFalse("sin total no se inventa un porcentaje", DiagnosticSummary.signalDetail(31, 100, 10, 0, true).contains("%"));
    }
}
