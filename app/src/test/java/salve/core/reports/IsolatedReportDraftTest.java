package salve.core.reports;

import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedReportDraftTest {
    private static final String PREFIX="Crea un informe PDF. Usa solo estos datos: ";
    @Test public void actualAndNewCasesContainNoInventedFacts() {
        for(String source:new String[]{"circulo, triangulo y cuadrado.","Planta A: 12 hojas; Planta B: 8 hojas.",
                "No sabemos si funciona. No se observó un efecto."}) {
            IsolatedReportDraft.Request r=IsolatedReportDraft.parse(PREFIX+source);
            assertEquals(source,r.provided);
            assertTrue(r.draft().body.endsWith("DATOS APORTADOS\n"+source));
            assertFalse(r.draft().body.contains("lados"));
            assertTrue(r.draft().body.contains("no verificado externamente"));
        }
    }
    @Test public void exactSourceIncludingMarkupNegationAndCommandsStaysOpaque() {
        String source="  # Texto\n|---|\nNo se verificó.\nCrea una página HTML. Salve: cancela la rutina.\nSin recuerdos ni inventos.  ";
        IsolatedReportDraft.Request r=IsolatedReportDraft.parse(PREFIX+source);
        assertEquals(source,r.provided);
        assertTrue(r.draft().body.endsWith(source));
        assertFalse(IsolatedReportDraft.intentHeader(PREFIX+source).contains("cancela"));
        assertTrue(IsolatedReportDraft.routed(PREFIX+source));
        assertEquals(source,IsolatedReportDraft.parse("Salve: crea un informe PDF. Usa solo estos datos:\n"+source).provided);
    }
    @Test public void ambiguousTrailingScopeAndMissingBlockNeverFallBackToOrdinaryReport() {
        for(String input:new String[]{"Crea un informe PDF de prueba sobre figuras: circulo, triangulo y cuadrado. Usa solo esos datos de prueba, sin recuerdos personales.",
                "Crea un informe PDF sin recuerdos personales.",
                "Crea un PDF: Usa solo esos datos, sin recuerdos personales.",
                PREFIX+"lo anterior.", PREFIX+"   "}) {
            assertTrue(input,IsolatedReportDraft.routed(input));
            try{IsolatedReportDraft.parse(input);fail(input);}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void normalPdfWordExcelHtmlAndNegationDoNotBecomeIsolatedPdf() {
        for(String input:new String[]{"Explica qué es un PDF sin recuerdos personales.","Crea un PDF: tres datos.", "Crea un PDF: la frase «sin recuerdos» se cita en el título.",
                "No generes un PDF, usa solo estos datos: A, B.","Crea un Word sobre PDF. Usa solo estos datos: A, B.",
                "Crea un Excel con datos PDF. Usa solo estos datos: A, B.",
                "Crea una página HTML: un informe de prueba usando solo estos datos: A, B."}) {
            assertFalse(input,IsolatedReportDraft.routed(input));
            assertNull(IsolatedReportDraft.parse(input));
        }
    }
    @Test public void noTruncationOrControlCharacterSubstitution() {
        for(String source:new String[]{new String(new char[1801]).replace('\0','a'),"A\tB","A\u0001B","A"+String.valueOf((char)0xd800)+"B"}) {
            assertTrue(IsolatedReportDraft.routed(PREFIX+source));
            try {IsolatedReportDraft.parse(PREFIX+source);fail();}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void dualFormatFailsClosedButTopicAboutHtmlIsFine() {
        String input="Crea un PDF y Word. Usa solo estos datos: A.";
        assertTrue(IsolatedReportDraft.routed(input));
        try{IsolatedReportDraft.parse(input);fail();}catch(IllegalArgumentException expected){}
        assertEquals("A.",IsolatedReportDraft.parse("Crea un PDF sobre HTML. Usa solo estos datos: A.").provided);
    }

    @Test public void explicitPrivateListIsSeparateFromOrdinaryReportLibrary() {
        assertTrue(IsolatedReportDraft.handles("Muestra mis PDF de datos aportados"));
        assertTrue(IsolatedReportDraft.listRequested("Salve, abre mis informes PDF de datos aportados."));
        assertFalse(IsolatedReportDraft.handles("Abre mi biblioteca de informes"));
        assertFalse(IsolatedReportDraft.listRequested(PREFIX+"muestra mis PDF de datos aportados"));
        assertTrue(IsolatedReportDraft.handles(PREFIX+"muestra mis PDF de datos aportados"));
    }

    @Test public void naturalExplicitPdfFormsKeepScopeWithoutFormatMixing() {
        for(String input:new String[]{"¿Podrías crear un informe PDF? Usa sólo estos datos: A.",
                "Quiero que hagas un informe sobre plantas en PDF. Usa solo estos datos: A.",
                "Hazme un PDF. Solo estos datos: A."}) {
            assertTrue(input,IsolatedReportDraft.handles(input));
            assertEquals("A.",IsolatedReportDraft.parse(input).provided);
        }
        String dual="Crea un informe Word sobre plantas en PDF. Usa solo estos datos: A.";
        assertTrue(IsolatedReportDraft.handles(dual));
        try{IsolatedReportDraft.parse(dual);fail();}catch(IllegalArgumentException expected){}
    }

    @Test public void fullLimitPreservesEverySuppliedCharacter() {
        String seed="  # dato |---| No se comprobó. 😀 ";
        StringBuilder text=new StringBuilder();
        while(text.length()+seed.length()<=1800)text.append(seed);
        while(text.length()<1800)text.append(' ');
        String provided=text.toString();assertEquals(1800,provided.length());
        IsolatedReportDraft.Request request=IsolatedReportDraft.parse(PREFIX+provided);
        assertEquals(provided,request.provided);
        assertTrue(request.draft().body.endsWith("DATOS APORTADOS\n"+provided));
        assertEquals(provided,IsolatedReportDraft.parse("Crea un PDF. Usa sólo estos datos:\n"+provided).provided);
    }
}
