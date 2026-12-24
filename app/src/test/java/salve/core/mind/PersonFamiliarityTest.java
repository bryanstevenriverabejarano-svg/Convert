package salve.core.mind;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class PersonFamiliarityTest {
    private static final long DAY = 86_400_000L;

    static final class Mem implements SelfModelJournal.Store {
        String json;
        @Override public String read() { return json; }
        @Override public void write(String j) { json = j; }
    }

    @Test public void whoYouTalkToEveryDayWeighsMoreThanSomeoneNamedOnce() {
        AtomicLong now = new AtomicLong(1_800_000_000_000L);
        PersonFamiliarity p = new PersonFamiliarity(new Mem(), now::get);
        for (int i = 0; i < 40; i++) p.saw("Bryan Steven Rivera Bejarano");
        p.sawIn("Hoy he visto a Vivina", Arrays.asList("Vivina Rivera", "Juan"));
        assertTrue(p.weight("Bryan") > p.weight("Vivina"));
        assertEquals(0, p.weight("Juan"), 0);
        assertEquals(40, p.mentions("bryan"));
        assertEquals(Arrays.asList("Bryan"), p.closest(3));
    }

    @Test public void someoneNotSeenForMonthsFades() {
        AtomicLong now = new AtomicLong(1_800_000_000_000L);
        PersonFamiliarity p = new PersonFamiliarity(new Mem(), now::get);
        for (int i = 0; i < 30; i++) p.saw("Juan");
        double fresh = p.weight("Juan");
        now.addAndGet(120 * DAY);
        assertTrue(p.weight("Juan") < fresh);
        assertTrue("sigue sin olvidarlo del todo", p.weight("Juan") > 0);
    }

    @Test public void namesCountOnlyAsWholeWords() {
        PersonFamiliarity p = new PersonFamiliarity(new Mem(), () -> 1L);
        assertEquals(0, p.sawIn("Ana Bryanna estuvo", Arrays.asList("Bryan")));
        assertEquals(1, p.sawIn("Ayer con Brýan", Arrays.asList("Bryan")));
    }

    @Test public void survivesRestartAndMergesTheCloudCopy() {
        Mem store = new Mem();
        PersonFamiliarity a = new PersonFamiliarity(store, () -> 5L);
        a.saw("Bryan");
        a.saw("Bryan");
        assertEquals(2, new PersonFamiliarity(store, () -> 6L).mentions("Bryan"));

        PersonFamiliarity reinstalled = new PersonFamiliarity(new Mem(), () -> 9L);
        reinstalled.saw("Bryan");
        assertTrue(reinstalled.mergeFrom(a.json()));
        assertEquals(2, reinstalled.mentions("Bryan"));
        assertFalse("idempotente", reinstalled.mergeFrom(a.json()));
        assertFalse(reinstalled.mergeFrom("{roto"));
    }
    @Test public void rejectsMalformedFutureAndCrossIdentityRecords() {
        PersonFamiliarity p=new PersonFamiliarity(new Mem(),()->100L);
        assertFalse(p.mergeFrom("{\"zeta\":{\"name\":\"Zeta\",\"mentions\":-2,\"lastAt\":10}}"));
        assertFalse(p.mergeFrom("{\"zeta\":{\"name\":\"Zeta\",\"mentions\":3,\"lastAt\":1000}}"));
        assertFalse(p.mergeFrom("{\"zeta\":{\"name\":\"Otra\",\"mentions\":3,\"lastAt\":10}}"));
        assertEquals(0,p.mentions("Zeta"));
    }
    @Test public void existingInvalidAndUnreadableFamiliarityIsReadOnly() {
        for(String invalid:new String[]{"{broken","null","{\"schema\":2}","{\"zeta\":{\"name\":\"Zeta\",\"mentions\":3,\"lastAt\":999}}"}){
            Mem mem=new Mem();mem.json=invalid;PersonFamiliarity p=new PersonFamiliarity(mem,()->100L);p.saw("Zeta");
            assertEquals(0,p.sawIn("Zeta",Arrays.asList("Zeta")));assertFalse(p.mergeFrom("{}"));assertEquals(invalid,mem.json);assertNull(p.json());assertTrue(p.weights().isEmpty());
        }
        final int[] writes={0};SelfModelJournal.Store unreadable=new SelfModelJournal.Store(){public String read()throws Exception{throw new java.io.IOException();}public void write(String json){writes[0]++;}};
        PersonFamiliarity p=new PersonFamiliarity(unreadable,()->100L);p.saw("Zeta");assertEquals(0,writes[0]);assertNull(p.json());
    }
    @Test public void rollbackAndFailedCommitDoNotReplaceFamiliarity() {
        Mem mem=new Mem();AtomicLong clock=new AtomicLong(100);PersonFamiliarity p=new PersonFamiliarity(mem,clock::get);p.saw("Zeta");String before=mem.json;clock.set(99);
        p.saw("Zeta");assertEquals(0,p.sawIn("Zeta",Arrays.asList("Zeta")));assertFalse(p.mergeFrom(before));assertNull(p.json());assertEquals(before,mem.json);assertTrue(p.weights().isEmpty());
        clock.set(101);assertEquals(1,p.mentions("Zeta"));
        SelfModelJournal.Store refusing=new SelfModelJournal.Store(){public String read(){return before;}public void write(String json)throws Exception{throw new java.io.IOException();}};
        PersonFamiliarity failed=new PersonFamiliarity(refusing,clock::get);assertEquals(0,failed.sawIn("Zeta",Arrays.asList("Zeta")));assertNull(failed.json());
    }
}
