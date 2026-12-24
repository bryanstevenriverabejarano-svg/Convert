package salve.core.reports;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.Test;
import salve.core.mind.CodeReviewCycle;

public class ReportLibraryTest {
    private static File pdf(File dir, long stamp) throws Exception {
        File f = new File(dir, "informe-" + stamp + ".pdf");
        Files.write(f.toPath(), new byte[]{'%', 'P', 'D', 'F'});
        return f;
    }

    @Test public void eachKindOfReportGetsATitleAndCategory() {
        File f = new File("informe-1.pdf");
        ReportLibrary.Entry code = ReportLibrary.describe(f,
                CodeReviewCycle.report(java.util.Arrays.asList("PARCHE · salve/core/SalveLLM.java (+1 / -1)\nCAMBIO: x"), 3, 10, "2026-11-01"), 1);
        assertEquals(ReportLibrary.Category.CODE, code.category);
        assertTrue(code.title.startsWith("Revisión de mi propio código"));
        assertTrue(code.preview.startsWith("Resumen: 1 archivo revisado"));

        ReportLibrary.Entry chat = ReportLibrary.describe(f, SelfReport.compose("Ideas para mis dibujos", "Propongo trazar más lento."), 1);
        assertEquals(ReportLibrary.Category.CHAT, chat.category);
        assertEquals("Ideas para mis dibujos", chat.title);
        assertEquals("Propongo trazar más lento.", chat.preview);

        ReportLibrary.Entry research = ReportLibrary.describe(f, "INFORME AUTÓNOMO DE SALVE\nCategoría: Investigación autónoma\n"
                + "Estado: hipótesis\n\nANÁLISIS DE SALVE\nLos pulpos tienen tres corazones.", 1);
        assertEquals(ReportLibrary.Category.RESEARCH, research.category);
        assertEquals("Los pulpos tienen tres corazones.", research.preview);
        assertEquals(ReportLibrary.Category.SLEEP, ReportLibrary.describe(f,
                "INFORME AUTÓNOMO DE SALVE\nCategoría: Sueño y práctica autónoma\nx", 1).category);
        ReportLibrary.Entry task = ReportLibrary.describe(f, "INFORME DE SALVE: Dibujo\n\nFuente: Registro", 1);
        assertEquals(ReportLibrary.Category.JOURNAL, task.category);
        assertEquals("Tarea: Dibujo", task.title);
    }

    @Test public void listsNewestFirstFiltersAndKeepsOldReportsWithoutCard() throws Exception {
        File dir = Files.createTempDirectory("biblioteca").toFile();
        File old = pdf(dir, 1_700_000_000_000L); // de antes de las fichas
        File newer = pdf(dir, 1_800_000_000_000L);
        ReportLibrary.writeMeta(ReportLibrary.describe(newer, SelfReport.compose("Revisión de mi propio código", "x"), 1_800_000_000_000L));
        List<ReportLibrary.Entry> all = ReportLibrary.list(dir, null);
        assertEquals(2, all.size());
        assertEquals(newer, all.get(0).pdf);
        assertEquals("Revisión de mi propio código", all.get(0).title);
        assertEquals("Informe", all.get(1).title);
        assertEquals(1_700_000_000_000L, all.get(1).createdAt);
        assertEquals(1, ReportLibrary.list(dir, ReportLibrary.Category.CODE).size());
        assertTrue(ReportLibrary.delete(all.get(0)));
        assertFalse(newer.exists());
        assertFalse(ReportLibrary.metaFile(newer).exists());
        assertEquals(1, ReportLibrary.list(dir, null).size());
        assertTrue(ReportLibrary.list(new File(dir, "no-existe"), null).isEmpty());
        assertTrue(old.exists());
    }

    @Test public void understandsHowBryanAsksToOpenThem() {
        assertEquals(ReportLibrary.TAB_EXECUTION, ReportLibrary.openRequest("Registro de ejecución ábrelo"));
        assertEquals(ReportLibrary.TAB_EXECUTION, ReportLibrary.openRequest("Abre el registro de ejecución"));
        assertEquals(ReportLibrary.TAB_LIBRARY, ReportLibrary.openRequest("Abre tu biblioteca"));
        assertEquals(ReportLibrary.TAB_LIBRARY, ReportLibrary.openRequest("muéstrame tus informes"));
        assertEquals(ReportLibrary.TAB_LIBRARY, ReportLibrary.openRequest("Salve, biblioteca de informes, ábrela por favor"));
        assertEquals(ReportLibrary.TAB_LIBRARY, ReportLibrary.openRequest("tus pdf"));
        assertNull(ReportLibrary.openRequest("¿qué dice tu último informe sobre la memoria?"));
        assertNull(ReportLibrary.openRequest("hazme un informe pdf de tu código"));
        assertNull(ReportLibrary.openRequest(null));
    }
    @Test public void publicationIsUniqueAndKeepsPreviousReportsOnFailureOrCancellation() throws Exception {
        File dir = Files.createTempDirectory("atomic-report").toFile();
        File source = new File(dir, "provisional.pdf");
        Files.write(source.toPath(), "%PDF-1.4".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String id = "11111111-1111-1111-1111-111111111111";
        String body = SelfReport.compose("Informe anterior", "x");
        File first = ReportLibrary.publish(dir, source, body, () -> true, () -> id,
                e -> "{\"title\":\"Informe anterior\",\"state\":\"confirmed\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(1, ReportLibrary.list(dir, null).size());
        byte[] before = Files.readAllBytes(first.toPath());
        assertThrows(java.io.IOException.class, () -> ReportLibrary.publish(dir, source, body, () -> true, () -> id, e -> new byte[]{1}));
        assertThrows(java.io.IOException.class, () -> ReportLibrary.publish(dir, source, body, () -> true,
                () -> "22222222-2222-2222-2222-222222222222", e -> { throw new java.io.IOException("disk"); }));
        java.util.concurrent.atomic.AtomicInteger checks = new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(java.io.IOException.class, () -> ReportLibrary.publish(dir, source, body, () -> checks.incrementAndGet() < 3,
                () -> "33333333-3333-3333-3333-333333333333", e -> new byte[]{1}));
        assertArrayEquals(before, Files.readAllBytes(first.toPath()));
        assertEquals(1, ReportLibrary.list(dir, null).size());
        assertEquals(0, dir.listFiles(f -> f.getName().endsWith(".part")).length);
    }

    @Test public void oversizedAndUncommittedCardsAreNotListed() throws Exception {
        File dir = Files.createTempDirectory("broken-report").toFile();
        File pending = new File(dir, "informe-v2-11111111-1111-1111-1111-111111111111.pdf");
        Files.write(pending.toPath(), new byte[]{'%', 'P', 'D', 'F','-'});
        assertTrue(ReportLibrary.list(dir, null).isEmpty());
        Files.write(ReportLibrary.metaFile(pending).toPath(), new byte[20_000]);
        assertTrue(ReportLibrary.list(dir, null).isEmpty());
    }


    @Test public void malformedCardAndUnconfirmedDeleteRemainDenied() throws Exception {
        File dir = Files.createTempDirectory("report-integrity").toFile();
        File pdf = new File(dir,"informe-v2-11111111-1111-1111-1111-111111111111.pdf");
        Files.write(pdf.toPath(), new byte[]{'%', 'P', 'D', 'F','-'});
        File meta = ReportLibrary.metaFile(pdf);
        Files.write(meta.toPath(), "{\"title\":true,\"state\":\"confirmed\",\"created\":\"12\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNull(ReportLibrary.read(pdf));
        assertTrue(meta.delete()); assertTrue(meta.mkdir());
        Files.write(new File(meta,"sentinel").toPath(), new byte[]{1});
        assertFalse(ReportLibrary.delete(ReportLibrary.describe(pdf,"x",1)));
        assertTrue(pdf.isFile());
        assertTrue(new File(meta,"sentinel").isFile());
        assertNull(ReportLibrary.openRequest("«abre tu biblioteca»"));
    }

}
