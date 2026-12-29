package salve.core.memory;

import com.google.gson.Gson;
import org.junit.Test;
import salve.data.db.RecuerdoDao;
import salve.data.db.RecuerdoEntity;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

public class MemoryContextualSearchTest {
    private static RecuerdoEntity row(int id, long date, int salience, String tags) {
        RecuerdoEntity record = new RecuerdoEntity();
        record.id=id; record.timestamp=date; record.frase="cobre registro " + id;
        record.intensidad=salience; record.etiquetas=tags;
        return record;
    }
    private static final class Corpus {
        final List<RecuerdoEntity> rows = new ArrayList<>();
        int reads, oldReads;
        final RecuerdoDao dao=(RecuerdoDao)Proxy.newProxyInstance(RecuerdoDao.class.getClassLoader(),
                new Class<?>[]{RecuerdoDao.class}, (proxy, method, args) -> {
                    boolean older=method.getName().equals("buscarIndiceAntiguos");
                    if (!older && !method.getName().equals("buscarIndice"))
                        throw new UnsupportedOperationException(method.getName());
                    reads++;
                    if (older) oldReads++;
                    Comparator<RecuerdoEntity> cmp=older
                        ? Comparator.comparingLong((RecuerdoEntity r)->r.timestamp>0?r.timestamp:Long.MAX_VALUE).thenComparingInt(r->r.id)
                        : Comparator.comparingLong((RecuerdoEntity r)->r.timestamp).thenComparingInt(r->r.id).reversed();
                    return rows.stream().sorted(cmp).limit((Integer)args[2]).collect(Collectors.toList());
                });
        Corpus() {
            rows.add(row(1,1,10,"[]"));
            for(int i=2;i<=61;i++) rows.add(row(i,i,1,"[]"));
            rows.add(row(62,0,10,"[]"));
        }
        MemorySearchService.Result search(MemorySalience.When when, MemorySearchService.Strategy strategy, EpisodeOrigin origin) {
            MemorySearchQuery q=MemorySearchQuery.parse("cobre");
            return new MemorySearchService(dao).searchWithRecovery("cobre",q,true,4,null,when,strategy,origin);
        }
    }
    @Test public void sharedCueCanAdmitOlderSalientEvidenceWithoutChangingLaboratoryBaseline() {
        Corpus baseline=new Corpus();
        assertFalse(baseline.search(MemorySalience.When.ANY,MemorySearchService.Strategy.BASELINE,null)
                .records.stream().anyMatch(r->r.id==1));
        assertEquals(0,baseline.oldReads);
        Corpus live=new Corpus();
        MemorySearchService.Result result=live.search(MemorySalience.When.ANY,MemorySearchService.Strategy.CONTEXTUAL,null);
        assertFalse(result.failed);
        assertEquals(1,result.records.get(0).id);
        assertEquals(1,live.oldReads);
        assertTrue(live.reads<=MemorySearchService.MAX_SEARCHES);
        assertEquals(62,live.rows.size());
    }
    @Test public void explicitOldAndRecentCuesHaveDifferentAdmissionAndUnknownDatesAreNotAncient() {
        Corpus old=new Corpus();
        MemorySearchService.Result result=old.search(MemorySalience.When.OLD,MemorySearchService.Strategy.CONTEXTUAL,null);
        assertEquals(1,result.records.get(0).id);
        assertTrue(old.oldReads>0);
        assertFalse(result.records.stream().anyMatch(r->r.id==62));
        Corpus recent=new Corpus();
        MemorySearchService.Result fresh=recent.search(MemorySalience.When.RECENT,MemorySearchService.Strategy.CONTEXTUAL,null);
        assertEquals(61,fresh.records.get(0).id);
        assertEquals(0,recent.oldReads);
    }
    @Test public void currentEpisodeAndNonPersonalResearchCannotEnterOlderCandidates() {
        Corpus live=new Corpus();
        EpisodeOrigin current=EpisodeOrigin.dispatch(false);
        live.rows.get(0).etiquetas=new Gson().toJson(current.tags(Collections.emptyList()));
        live.rows.get(1).etiquetas="[\"fuentes_externas\"]";
        MemorySearchService.Result r=live.search(MemorySalience.When.OLD,MemorySearchService.Strategy.CONTEXTUAL,current);
        assertFalse(r.failed);
        assertFalse(r.records.stream().anyMatch(x->x.id==1||x.id==2));
        assertEquals(3,r.records.get(0).id);
    }
    @Test public void smallResultDoesNotPayForComplementaryPage() {
        Corpus live=new Corpus();
        live.rows.clear();
        live.rows.add(row(1,1,1,"[]"));
        assertEquals(1,live.search(MemorySalience.When.ANY,MemorySearchService.Strategy.CONTEXTUAL,null).records.size());
        assertEquals(0,live.oldReads);
    }

    @Test public void saturatedDisjointQueriesStayWithinCandidateAndReadBudgets() {
        int[] reads={0}, nextId={1};
        RecuerdoDao dao=(RecuerdoDao)Proxy.newProxyInstance(RecuerdoDao.class.getClassLoader(),
                new Class<?>[]{RecuerdoDao.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("buscarIndice") && !method.getName().equals("buscarIndiceAntiguos"))
                        throw new UnsupportedOperationException(method.getName());
                    reads[0]++;
                    List<RecuerdoEntity> out=new ArrayList<>();
                    for(int i=0;i<(Integer)args[2];i++) {
                        int id=nextId[0]++;
                        if(reads[0]==1 && i==1) id=1;
                        RecuerdoEntity r=row(id,id,1,"[]");
                        r.frase="movil ordenador coche foto referencia " + id;
                        out.add(r);
                    }
                    return out;
                });
        String input="movil ordenador coche foto";
        MemorySearchQuery query=MemorySearchQuery.parse(input);
        assertTrue(query.hasExpansion());
        MemorySearchService.Result r=new MemorySearchService(dao).searchWithRecovery(input,query,true,4,null,
                MemorySalience.When.ANY,MemorySearchService.Strategy.CONTEXTUAL,null);
        assertFalse(r.failed);
        assertEquals(4,r.records.size());
        assertTrue(reads[0]<=MemorySearchService.MAX_SEARCHES);
        assertTrue(nextId[0]-1>MemorySearchService.MAX_CANDIDATES);
    }
}
