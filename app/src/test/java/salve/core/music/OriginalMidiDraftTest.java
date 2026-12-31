package salve.core.music;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.midi.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OriginalMidiDraftTest {
    private static final List<OriginalMidiDraft.Instrument> PARTS=Arrays.asList(
            new OriginalMidiDraft.Instrument(0,0),new OriginalMidiDraft.Instrument(1,11));
    private static OriginalMidiDraft.Note note(int tick,int duration,int channel,int pitch,int velocity) {
        return new OriginalMidiDraft.Note(tick,duration,channel,pitch,velocity);
    }
    private static OriginalMidiDraft.Draft example() {
        // Isolated synthetic intervals exercising VLQ and polyphony, not a recognisable melody.
        return OriginalMidiDraft.propose(120,PARTS,Arrays.asList(
                note(0,480,0,60,80),note(0,240,1,73,55),note(960,120,0,60,65)));
    }
    @Test public void actualSmfIsReadableByIndependentMidiParser() throws Exception {
        OriginalMidiDraft.Draft d=example();
        byte[] bytes=OriginalMidiDraft.encode(d,OriginalMidiDraft.approve(d,d.reviewSha256,true,7,()->7));
        MidiFileFormat format=MidiSystem.getMidiFileFormat(new ByteArrayInputStream(bytes));
        assertEquals(0,format.getType());assertEquals(480,format.getResolution());
        Sequence sequence=MidiSystem.getSequence(new ByteArrayInputStream(bytes));
        assertEquals(1,sequence.getTracks().length);assertEquals(1080,sequence.getTickLength());
        assertEquals(1_125_000,sequence.getMicrosecondLength());
        int on=0,off=0,program=0,tempo=0;
        for(int i=0;i<sequence.getTracks()[0].size();i++) {
            MidiMessage m=sequence.getTracks()[0].get(i).getMessage();
            if(m instanceof ShortMessage) {
                int command=((ShortMessage)m).getCommand();
                if(command==ShortMessage.NOTE_ON)on++;
                if(command==ShortMessage.NOTE_OFF)off++;
                if(command==ShortMessage.PROGRAM_CHANGE)program++;
            } else if(m instanceof MetaMessage&&((MetaMessage)m).getType()==0x51)tempo++;
        }
        assertEquals(3,on);assertEquals(3,off);assertEquals(2,program);assertEquals(1,tempo);
    }

    @Test public void approvalBoundToExactDraftAndCurrentOwnerAndOneUse() {
        OriginalMidiDraft.Draft d=example(),other=example();
        AtomicLong owner=new AtomicLong(9);
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.encode(d,null));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.approve(d,d.reviewSha256,false,9,owner::get));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.approve(d,"wrong",true,9,owner::get));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.approve(d,d.reviewSha256,true,0,owner::get));
        OriginalMidiDraft.Approval grant=OriginalMidiDraft.approve(d,d.reviewSha256,true,9,owner::get);
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.encode(other,grant));
        assertTrue(OriginalMidiDraft.encode(d,grant).length>20);
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.encode(d,grant));
        OriginalMidiDraft.Approval revoked=OriginalMidiDraft.approve(d,d.reviewSha256,true,9,owner::get);
        owner.set(10);
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.encode(d,revoked));
    }

    @Test public void canonicalDigestChangesOnEditAndDraftDoesNotKeepMutableList() {
        List<OriginalMidiDraft.Note> source=new ArrayList<>(example().notes);
        OriginalMidiDraft.Draft d=OriginalMidiDraft.propose(120,PARTS,source);
        Collections.reverse(source);
        assertEquals(d.reviewSha256,OriginalMidiDraft.propose(120,PARTS,source).reviewSha256);
        assertNotEquals(d.reviewSha256,OriginalMidiDraft.propose(121,PARTS,source).reviewSha256);
        source.clear();assertEquals(3,d.notes.size());
        assertThrows(UnsupportedOperationException.class,()->d.notes.clear());
    }

    @Test public void invalidRangesChannelsTimingAndPolyphonyFailClosed() {
        for(OriginalMidiDraft.Note n:Arrays.asList(note(-1,1,0,60,80),note(0,0,0,60,80),
                note(OriginalMidiDraft.MAX_TICKS-1,2,0,60,80),note(0,1,4,60,80),
                note(0,1,0,128,80),note(0,1,0,60,0)))
            assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.propose(120,PARTS,Collections.singletonList(n)));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.propose(0,PARTS,example().notes));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.propose(120,
                Collections.singletonList(new OriginalMidiDraft.Instrument(9,0)),example().notes));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.propose(120,PARTS,
                Arrays.asList(note(0,480,0,60,70),note(240,480,0,60,70))));
        List<OriginalMidiDraft.Note> chord=new ArrayList<>();
        for(int i=0;i<9;i++)chord.add(note(0,240,0,30+i,80));
        assertThrows(IllegalArgumentException.class,()->OriginalMidiDraft.propose(120,PARTS,chord));
        assertNotNull(OriginalMidiDraft.propose(120,PARTS,Arrays.asList(
                note(0,240,0,60,70),note(240,240,0,60,70))));
    }
}
