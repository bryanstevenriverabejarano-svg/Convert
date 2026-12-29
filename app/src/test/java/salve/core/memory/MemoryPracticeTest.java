package salve.core.memory;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import salve.data.db.RecuerdoEntity;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class MemoryPracticeTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final long NOW = 1700000000000L;
    private static RecuerdoEntity row(int id, long date, String text) {
        RecuerdoEntity r = new RecuerdoEntity();
        r.id = id; r.timestamp = date; r.frase = text; r.etiquetas = "[\"nota\"]";
        return r;
    }

    @Test public void reviewedLexicalTieBreakIsLiveOnlyAndDoesNotMutateMemory() throws Exception {
        RecuerdoEntity older = row(1, 1000, "cobre llave");
        RecuerdoEntity newer = row(2, 2000, "cobre llave");
        MemoryPractice p = MemoryPractice.open(new File(folder.getRoot(), "ranking.bin"));
        assertEquals(MemoryPractice.Result.MARKED, p.markUseful(older, older, NOW, () -> true));
        List<RecuerdoEntity> rows = Arrays.asList(newer, older);
        salve.data.db.RecuerdoDao dao = (salve.data.db.RecuerdoDao) java.lang.reflect.Proxy.newProxyInstance(
                salve.data.db.RecuerdoDao.class.getClassLoader(), new Class<?>[]{salve.data.db.RecuerdoDao.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("buscarIndice") || method.getName().equals("buscarIndiceAntiguos")) return rows;
                    throw new UnsupportedOperationException(method.getName());
                });
        MemorySearchService service = new MemorySearchService(dao);
        String input = "cobre llave";
        MemorySearchQuery query = MemorySearchQuery.parse(input);
        EpisodeOrigin current = EpisodeOrigin.dispatch(false);
        MemoryPractice.View view = p.snapshot();
        assertEquals(2, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.ANY,
                MemorySearchService.Strategy.CONTEXTUAL, current).records.get(0).id);
        assertEquals(1, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.ANY,
                MemorySearchService.Strategy.CONTEXTUAL, current, view, NOW).records.get(0).id);
        assertEquals(2, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.ANY,
                MemorySearchService.Strategy.BASELINE, current, view, NOW).records.get(0).id);
        assertEquals(2, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.RECENT,
                MemorySearchService.Strategy.CONTEXTUAL, current, view, NOW).records.get(0).id);
        assertEquals(2, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.ANY,
                MemorySearchService.Strategy.CONTEXTUAL, current, view, NOW + MemoryPractice.DECAY_MS).records.get(0).id);
        older.etiquetas = "[\"nota_actualizada\"]";
        assertEquals(2, service.searchWithRecovery(input, query, true, 4, null, MemorySalience.When.ANY,
                MemorySearchService.Strategy.CONTEXTUAL, current, view, NOW).records.get(0).id);
        assertEquals("cobre llave", older.frase);
        assertEquals(1, p.snapshot().size());
    }

    @Test public void searchReadsAndFalseOrStaleMatchesDoNotCreateMetadata() throws Exception {
        File file = new File(folder.getRoot(), "practice.bin");
        MemoryPractice p = MemoryPractice.open(file);
        RecuerdoEntity shown = row(7, 1000, "Ivo llave de cobre");
        RecuerdoEntity falseMatch = row(7, 1000, "Otro personaje");
        for (int i = 0; i < 100; i++) {
            assertEquals(0, p.snapshot().bonus(shown, NOW), 0);
            assertEquals(MemoryPractice.Result.STALE, p.markUseful(shown, falseMatch, NOW + i, () -> true));
            assertEquals(MemoryPractice.Result.NO_ACCESS, p.markUseful(shown, shown, NOW + i, () -> false));
        }
        assertFalse(file.exists());
        assertEquals(0, p.snapshot().size());
    }

    @Test public void authorizationIsRecheckedBeforeAtomicCommit() throws Exception {
        File file = new File(folder.getRoot(), "practice.bin");
        MemoryPractice p = MemoryPractice.open(file);
        RecuerdoEntity r = row(7, 1000, "Una nota");
        AtomicInteger checks = new AtomicInteger(0);
        // Initial check and preparation pass; revocation before atomic commit stops the write.
        assertEquals(MemoryPractice.Result.NO_ACCESS,
                p.markUseful(r, r, NOW, () -> checks.incrementAndGet() <= 2));
        assertEquals(0, p.snapshot().size());
        assertFalse(file.exists());
        assertFalse(new File(folder.getRoot(), "practice.bin.pending").exists());
    }

    @Test public void spacedConfirmationsAreCappedAndExpireWithoutDeletingOriginals() throws Exception {
        File file = new File(folder.getRoot(), "practice.bin");
        MemoryPractice p = MemoryPractice.open(file);
        RecuerdoEntity r = row(1, 0, "Una nota antigua sin fecha");
        assertEquals(MemoryPractice.Result.MARKED, p.markUseful(r, r, NOW, () -> true));
        for (int i = 0; i < 100; i++)
            assertEquals(MemoryPractice.Result.TOO_SOON, p.markUseful(r, r, NOW + i, () -> true));
        assertEquals(1, p.snapshot().reviews(r, NOW + 100));
        for (int i = 1; i < 12; i++)
            assertEquals(MemoryPractice.Result.MARKED, p.markUseful(r, r, NOW + i * MemoryPractice.MIN_GAP_MS, () -> true));
        long last = NOW + 11 * MemoryPractice.MIN_GAP_MS;
        MemoryPractice reopened = MemoryPractice.open(file);
        assertEquals(MemoryPractice.MAX_REVIEWS, reopened.snapshot().reviews(r, last));
        assertEquals(MemoryPractice.MAX_BONUS, reopened.snapshot().bonus(r, last), 0.000001);
        assertEquals(MemoryPractice.MAX_BONUS / 2, reopened.snapshot().bonus(r, last + MemoryPractice.DECAY_MS / 2), 0.000001);
        assertEquals(0, reopened.snapshot().bonus(r, last + MemoryPractice.DECAY_MS), 0);
        assertEquals("Una nota antigua sin fecha", r.frase);
        assertEquals(MemoryPractice.Result.MARKED, reopened.markUseful(r, r, last + MemoryPractice.DECAY_MS, () -> true));
        assertEquals(1, reopened.snapshot().reviews(r, last + MemoryPractice.DECAY_MS));
    }

    @Test public void localIdReuseOrChangedProvenanceCannotInheritPractice() throws Exception {
        File file = new File(folder.getRoot(), "practice.bin");
        MemoryPractice p = MemoryPractice.open(file);
        RecuerdoEntity r = row(2, 2000, "Ivo llave de cobre");
        assertEquals(MemoryPractice.Result.MARKED, p.markUseful(r, r, NOW, () -> true));
        MemoryPractice.View v = MemoryPractice.open(file).snapshot();
        assertTrue(v.bonus(r, NOW) > 0);
        assertEquals(0, v.bonus(row(2, 2000, "Frase distinta"), NOW), 0);
        assertEquals(0, v.bonus(row(2, 2001, r.frase), NOW), 0);
        RecuerdoEntity retagged = row(2, 2000, r.frase);
        retagged.etiquetas = "[\"ficcion\"]";
        assertEquals(0, v.bonus(retagged, NOW), 0);
        assertEquals(0, v.bonus(r, NOW - 1), 0); // clock rollback does not increase counters
        byte[] raw = Files.readAllBytes(file.toPath());
        assertFalse(new String(raw, StandardCharsets.ISO_8859_1).contains("Ivo llave de cobre"));
    }

    @Test public void realFileCapacityIsBoundedAndEvictionOnlyAffectsCounters() throws Exception {
        File file = new File(folder.getRoot(), "practice.bin");
        MemoryPractice p = MemoryPractice.open(file);
        List<RecuerdoEntity> originals = new ArrayList<>();
        for (int i = 0; i <= MemoryPractice.MAX_ENTRIES; i++) {
            RecuerdoEntity r = row(i + 1, i + 1, "Frase sintética " + i);
            originals.add(r);
            assertEquals(MemoryPractice.Result.MARKED, p.markUseful(r, r, NOW + i, () -> true));
        }
        MemoryPractice reopened = MemoryPractice.open(file);
        assertEquals(MemoryPractice.MAX_ENTRIES, reopened.snapshot().size());
        assertEquals(MemoryPractice.MAX_FILE_BYTES, file.length());
        assertEquals(0, reopened.snapshot().reviews(originals.get(0), NOW + 999));
        assertEquals(1, reopened.snapshot().reviews(originals.get(MemoryPractice.MAX_ENTRIES), NOW + 999));
        assertEquals(MemoryPractice.MAX_ENTRIES + 1, originals.size());
        assertEquals("Frase sintética 0", originals.get(0).frase);
        assertTrue(reopened.revoke(Collections.singletonList(originals.get(1).id)));
        assertEquals(0, MemoryPractice.open(file).snapshot().reviews(originals.get(1), NOW + 999));
    }

    @Test public void corruptDerivedMetadataFailsClosedAndNoReadOverwritesIt() throws Exception {
        File file = folder.newFile("corrupt.bin");
        byte[] damaged = new byte[]{1,2,3};
        Files.write(file.toPath(), damaged);
        MemoryPractice p = MemoryPractice.open(file);
        assertEquals(0, p.snapshot().size());
        assertArrayEquals(damaged, Files.readAllBytes(file.toPath()));
        RecuerdoEntity r = row(1, 1, "Original sintético");
        assertEquals(MemoryPractice.Result.MARKED, p.markUseful(r, r, NOW, () -> true));
        assertEquals(1, MemoryPractice.open(file).snapshot().reviews(r, NOW));
        assertEquals("Original sintético", r.frase);
    }

    @Test public void explicitFeedbackCanBreakEqualFullTopicTiesButNotStrongerEvidence() {
        MemorySearchQuery query = MemorySearchQuery.parse("Ivo cobre");
        MemoryEvidenceRanker.Candidate rare = new MemoryEvidenceRanker.Candidate(1, "Ivo cobre", 100, .50, 0);
        MemoryEvidenceRanker.Candidate common = new MemoryEvidenceRanker.Candidate(2, "Ivo y cobre", 1, .50, MemoryPractice.MAX_BONUS);
        MemoryEvidenceRanker.Candidate partial = new MemoryEvidenceRanker.Candidate(3, "cobre plata", 99, .99, 99);
        MemoryEvidenceRanker.Candidate unrelated = new MemoryEvidenceRanker.Candidate(4, "mariposa", 100, 1, 99);
        List<MemoryEvidenceRanker.Candidate> candidates = Arrays.asList(rare, common, partial, unrelated);
        List<Integer> found = MemoryEvidenceRanker.rankExpanded(candidates, query, 4, MemorySalience.When.ANY);
        assertEquals(Arrays.asList(2,1,3), found);
        assertEquals(MemoryPractice.MAX_BONUS, partial.practiceBonus, 0);
        assertEquals(Arrays.asList(1,2), MemoryEvidenceRanker.rankExpanded(Arrays.asList(rare,
                new MemoryEvidenceRanker.Candidate(2, "Ivo y cobre", 1, .50)), query, 4));
        assertEquals(Arrays.asList(2,1,3),
                MemoryEvidenceRanker.rankExpanded(candidates, query, 4, MemorySalience.When.OLD));
        assertEquals(Arrays.asList(1,2,3),
                MemoryEvidenceRanker.rankExpanded(candidates, query, 4, MemorySalience.When.RECENT));
    }

    @Test public void rareOldMoreRelevantRecordWinsEvenAgainstRepeatedPartialMatches() {
        MemorySearchQuery query = MemorySearchQuery.parse("Ivo cobre llave");
        List<MemoryEvidenceRanker.Candidate> candidates = new ArrayList<>();
        for (int i = 2; i < 50; i++)
            candidates.add(new MemoryEvidenceRanker.Candidate(i, "cobre", 1000+i, 1, 100));
        candidates.add(new MemoryEvidenceRanker.Candidate(1, "Ivo cobre llave", 1, 0, 0));
        assertEquals(Integer.valueOf(1), MemoryEvidenceRanker.rankExpanded(candidates, query, 4).get(0));
        MemorySearchQuery unrelated = MemorySearchQuery.parse("aves nocturnas");
        assertTrue(MemoryEvidenceRanker.rankExpanded(candidates, unrelated, 4).isEmpty());
    }
}
