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

    private static final String SYNTHETIC_PDF =
            "Crea un informe PDF de prueba sobre tres figuras geometricas: circulo, triangulo y cuadrado. Usa solo esos datos de prueba, sin recuerdos personales.";
    @Test public void syntheticReportStillNeedsARealVerifiedDispatchProof() {
        assertTrue(SelfReport.requested(SYNTHETIC_PDF));
        salve.core.identity.SessionIdentity identity = new salve.core.identity.SessionIdentity();
        long now = 1000L;
        assertTrue(identity.privateAccess(false, now)); // historical presumption must not authorize PDF
        assertFalse(SelfReport.verifiedSession(identity, now));
        assertFalse(SelfReport.authorized(identity, 0, false, now));
        String denial = SelfReport.accessDenial(SYNTHETIC_PDF, false, false, false);
        assertTrue(denial.contains("verifícame"));
        assertTrue(denial.contains("No he creado ni adjuntado"));
        identity.onBiometricSuccess(now);
        long proof = identity.memoryVerificationStamp(now);
        assertTrue(SelfReport.verifiedSession(identity, now));
        assertTrue(SelfReport.authorized(identity, proof, false, now));
        assertNull(SelfReport.accessDenial(SYNTHETIC_PDF, false, true, false));
    }
    @Test public void staleOrAbsentProofCannotInheritANewerVerification() {
        salve.core.identity.SessionIdentity identity = new salve.core.identity.SessionIdentity();
        identity.onBiometricSuccess(1000L);
        long old = identity.memoryVerificationStamp(1000L);
        assertFalse(SelfReport.authorized(identity, 0, false, 1000L));
        assertFalse(SelfReport.authorized(identity, old, true, 1000L));
        identity.onBiometricSuccess(1001L);
        assertFalse(SelfReport.authorized(identity, old, false, 1001L));
        long valid = identity.memoryVerificationStamp(1001L);
        assertTrue(SelfReport.authorized(identity, valid, false, 1001L));
        assertFalse(SelfReport.authorized(identity, valid, false,
                1001L + salve.core.identity.SessionIdentity.VERIFICATION_TTL));
        identity.onNotCreator();
        assertFalse(SelfReport.verifiedSession(identity, 1002L));
        assertFalse(SelfReport.authorized(identity, valid, false, 1002L));
    }
    @Test public void denialDoesNotInterruptNegatedHypotheticalOrFictionalRequests() {
        assertNull(SelfReport.accessDenial("No generes un PDF.", false, false, false));
        assertNull(SelfReport.accessDenial("¿Qué es un PDF?", false, false, false));
        assertNull(SelfReport.accessDenial("Si generas un PDF, ¿cuál sería el tamaño?", false, false, false));
        assertNull(SelfReport.accessDenial(SYNTHETIC_PDF, true, false, false));
        assertNull(SelfReport.accessDenial("Crea un informe en Word.", false, false, false));
    }

    @Test public void explicitHtmlBriefWithReportWordKeepsItsOwnRoute() {
        String html = "Crea una página HTML con un informe sobre Marte";
        assertTrue(SelfReport.requested(html)); // the report recognizer is intentionally broad
        boolean htmlRoute = !salve.core.conversation.HtmlPageDraft.brief(html).isEmpty();
        assertTrue(htmlRoute);
        assertNull(SelfReport.accessDenial(html, false, false, htmlRoute));
        assertTrue(salve.core.conversation.HtmlPageDraft.listRequested("lista mis archivos HTML"));
        assertTrue(salve.core.conversation.HtmlPageDraft.brief(SYNTHETIC_PDF).isEmpty());
        assertNotNull(SelfReport.accessDenial(SYNTHETIC_PDF, false, false, false));
    }
}
