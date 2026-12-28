package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;

public class PaintedMilestoneRecordsTest {
    private static String key(char c){return "savedv1"+new String(new char[64]).replace('\0',c);}
    @Test public void typedColorHitoReopensAndDoesNotReplaceExistingMilestones(){
        MilestonesTest.Mem store=new MilestonesTest.Mem();
        Milestones m=new Milestones(store,()->100L);
        assertTrue(m.saveArchivedDrawing("dibujo previo","previo",key('a'),"guarda este dibujo").created);
        assertTrue(m.saveArchivedColoredDrawing("manzana (coloreado)","observedpreview",key('b'),"guarda este dibujo").created);
        assertFalse(m.saveArchivedColoredDrawing("manzana (coloreado)","observedpreview",key('b'),"guarda este dibujo").created);
        Milestones reopened=new Milestones(store,()->200L);
        assertEquals(2,reopened.all().size());
        assertEquals(key('a'),reopened.findDrawing("enséñame tu primer dibujo").archiveKey);
        assertTrue(Milestones.asksToShowDrawing("enséñame tu primer dibujo de color"));
        assertEquals(key('b'),reopened.findDrawing("enséñame tu primer dibujo de color").archiveKey);
        assertTrue(reopened.findDrawing("muéstrame tu dibujo coloreado").note.contains("versión coloreada"));
    }

    @Test public void unverifiedPersistedRecordCannotBeAnnounced(){
        SelfModelJournal.Store discard=new SelfModelJournal.Store(){
            @Override public String read(){return null;}
            @Override public void write(String json){}
        };
        Milestones m=new Milestones(discard,()->100L);
        assertNull(m.saveArchivedColoredDrawing("manzana","preview",key('a'),"guarda este dibujo"));
        assertTrue(m.all().isEmpty());
    }
}
