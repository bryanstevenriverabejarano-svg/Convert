package salve.core.reports;

import static org.junit.Assert.*;

import org.junit.Test;

public class SelfReportTest {
    public static final String BRYAN = "Salve, quiero que examines tu propio código fuente real. Primero identifica qué "
            + "herramientas tienes para acceder a tu repositorio. Después, revisa cómo funcionan tu memoria, tu LLM y "
            + "tu sistema de autonomía. Busca posibles mejoras sin duplicar funciones existentes. Indícame los archivos "
            + "y métodos que has inspeccionado, qué problemas has comprobado y qué cambios propones. Finalmente, redacta "
            + "un informe PDF y guárdalo en tu biblioteca de informes. Si no puedes acceder a algún archivo, dímelo "
            + "claramente y no inventes resultados.";

    @Test public void bryansRequestAsksForAReport() {
        assertTrue(SelfReport.requested(BRYAN));
        assertTrue(SelfReport.requested("hazme un informe de lo que has aprendido"));
        assertTrue(SelfReport.requested("guárdalo en pdf"));
    }

    @Test public void mentioningAReportIsNotAskingForOne() {
        assertFalse(SelfReport.requested("¿qué decía el informe del tiempo?"));
        assertFalse(SelfReport.requested("hola Salve"));
        assertFalse(SelfReport.requested("¿Qué es un PDF?"));
        assertFalse(SelfReport.requested("No generes un PDF."));
        assertTrue(SelfReport.requested("Crea un PDF con un informe."));
        assertFalse(SelfReport.requested("Crea un informe en Word."));
        assertFalse(SelfReport.requested("Haz un informe en Excel."));
        assertFalse(SelfReport.requested(null));
    }

    @Test public void hypotheticalQuestionMustNotWriteAFile() {
        assertFalse(SelfReport.requested("Salve, cuando prepares un informe con una fotografia y un dibujo propio, como distinguirias la evidencia de tu interpretacion? Una frase."));
        assertFalse(SelfReport.requested("¿Cómo preparar un informe PDF?"));
        assertFalse(SelfReport.requested("Si generas un PDF, ¿cuál sería el tamaño?"));
        assertTrue(SelfReport.requested("Salve, prepara un informe con fotografías."));
        assertTrue(SelfReport.requested("¿Podrías crear un PDF con mi informe?"));
        assertTrue(SelfReport.requested("Quiero que prepares un informe sobre el dibujo."));
        assertTrue(SelfReport.requested("Finalmente, redacta un informe PDF."));
    }

    @Test public void composedReportSaysItIsUnverified() {
        String body = SelfReport.compose("Mi memoria", "Propuesta: unificar índices.");
        assertTrue(body.startsWith("INFORME DE SALVE\nMi memoria"));
        assertTrue(body.contains("sin implementar ni verificar"));
        assertTrue(body.endsWith("Propuesta: unificar índices."));
        assertTrue(SelfReport.compose("  ", "x").contains("Informe de Salve"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void oversizedReportIsRejectedInsteadOfSilentlyTruncated() {
        SelfReport.compose("t","x".repeat(12001));
    }

    @Test(expected = IllegalArgumentException.class)
    public void emptyReportIsRejected() { SelfReport.compose("t", "   "); }
}
