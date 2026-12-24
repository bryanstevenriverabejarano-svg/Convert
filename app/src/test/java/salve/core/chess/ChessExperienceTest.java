package salve.core.chess;

import java.util.Random;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChessExperienceTest {
    private static ChessGame game(String... moves) {
        ChessGame g=ChessGame.start(); for(String m:moves) g=g.play(m); return g;
    }
    private static ChessExperience.Receipt record(ChessGame g,int first,long at) {
        return ChessExperience.record(UUID.randomUUID().toString(),at,first,g);
    }
    @Test public void archiveRoundTripRetainsMovesAndDetectsDuplicates() {
        ChessExperience.Archive a=new ChessExperience.Archive();
        ChessExperience.Receipt r=record(game("e2e4","d7d5","e4d5"),0,42);
        assertTrue(a.add(r)); assertFalse(a.add(r));
        ChessExperience.Archive loaded=ChessExperience.Archive.decode(a.encode());
        assertEquals(1,loaded.size());
        assertEquals(r.saved,loaded.recent().get(0).replay().save());
        assertEquals(r.remotePath(),ChessExperience.fromRemote(r.encode(),r.remotePath()).remotePath());
        try { ChessExperience.fromRemote(r.encode().replace("e4d5","e4e6"),r.remotePath()); fail(); }
        catch(IllegalArgumentException expected) {}
    }
    @Test public void actualEpisodesBiasFutureMoveAndRecallRealReplyOnly() {
        ChessExperience.Archive a=new ChessExperience.Archive();
        ChessGame g=game("e2e4","d7d5","e4d5","h7h6","g1f3");
        for(int i=1;i<=3;i++) a.add(record(g,0,i));
        ChessExperience.Memory m=ChessExperience.Archive.decode(a.encode()).memory();
        assertTrue(m.report.hypothesis());
        assertEquals(3,m.report.exposedLost);
        assertEquals(3,m.report.other);
        ChessGame before=game("e2e4");
        ChessExperience.Recall recall=m.recall(before,"d7d5",true);
        assertEquals(3,recall.examples); assertEquals(3,recall.losses);
        assertEquals("e4d5",recall.reply); assertTrue(recall.score<0);
        ChessLearning learner=new ChessLearning();
        Random greedy=new Random(1) { public double nextDouble(){ return .99; } };
        assertNotEquals("d7d5",learner.choose(before,greedy,m));
        assertEquals(0,learner.observations());
        assertTrue(m.report.text().contains("no causalidad"));
    }
    @Test public void importedPrefixNeverBecomesNewDecisions() {
        ChessExperience.Archive a=new ChessExperience.Archive();
        for(int i=1;i<=3;i++) a.add(record(game("e2e4","d7d5","e4d5","h7h6","g1f3"),3,i));
        ChessExperience.Memory m=a.memory();
        assertEquals(0,m.report.exposedLost);
        assertFalse(m.report.hypothesis());
        assertEquals(0,m.recall(game("e2e4"),"d7d5",true).examples);
    }
    @Test public void corruptReplayIsQuarantinedAndValidSiblingRemainsUsable() {
        ChessExperience.Receipt good = record(game("e2e4", "d7d5", "e4d5"), 0, 42);
        String bad = "{\"schema\":1,\"id\":\"12345678-1234-1234-1234-123456789abc\",\"at\":1000,\"first\":0,\"game\":\"SALVE-CHESS-1\\ninvalid\"}";
        ChessExperience.Archive archived = ChessExperience.Archive.decode("[" + bad + "," + good.encode() + "]");
        assertEquals(1, archived.size());
        assertEquals(1, archived.rejectedCount());
        assertEquals(1, archived.report().analyzed);
        assertEquals(1, ChessExperience.Archive.decode(archived.encode()).rejectedCount());
        assertThrows(IllegalArgumentException.class, () -> record(game("e2e4"), 0, Long.MAX_VALUE));
    }

    @Test public void boundedArchiveAndStrictRemotePaths() {
        ChessExperience.Archive a=new ChessExperience.Archive();
        ChessGame g=game("e2e4","d7d5");
        for(int i=1;i<=70;i++) assertTrue(a.add(record(g,0,i)));
        assertEquals(64,a.size()); assertEquals(7,a.recent().get(0).at);
        assertTrue(a.encode().length() < ChessExperience.MAX_ARCHIVE_CHARS);
        assertFalse(ChessExperience.recognized("/Salve/mind/chess-games/../../anything.json"));
        assertEquals(64,ChessExperience.Archive.decode(a.encode()).size());
    }
}
