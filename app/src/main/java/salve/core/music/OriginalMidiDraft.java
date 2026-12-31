package salve.core.music;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** Bounded, pure Standard MIDI File encoder. No file, network, playback, or reference-song inputs. */
public final class OriginalMidiDraft {
    public static final int PPQ=480, MAX_TICKS=PPQ*128, MAX_NOTES=512, MAX_CHANNELS=4, MAX_POLYPHONY=16;
    private OriginalMidiDraft() {}

    public static final class Instrument {
        public final int channel, program;
        public Instrument(int channel,int program) { this.channel=channel; this.program=program; }
    }
    public static final class Note {
        public final int tick,duration,channel,pitch,velocity;
        public Note(int tick,int duration,int channel,int pitch,int velocity) {
            this.tick=tick; this.duration=duration; this.channel=channel; this.pitch=pitch; this.velocity=velocity;
        }
    }

    /** Immutable typed score; no encoded musical file is made at proposal time. */
    public static final class Draft {
        public final int bpm, endTick;
        public final List<Instrument> instruments;
        public final List<Note> notes;
        public final String reviewSha256;
        private Draft(int bpm,int endTick,List<Instrument> instruments,List<Note> notes) {
            this.bpm=bpm; this.endTick=endTick;
            this.instruments=Collections.unmodifiableList(instruments);
            this.notes=Collections.unmodifiableList(notes);
            this.reviewSha256=digest(canonical(this));
        }
    }

    public static Draft propose(int bpm,List<Instrument> instruments,List<Note> notes) {
        if(bpm<40||bpm>240||instruments==null||instruments.isEmpty()||instruments.size()>MAX_CHANNELS
                ||notes==null||notes.isEmpty()||notes.size()>MAX_NOTES) throw invalid("Presupuesto de partitura.");
        Map<Integer,Integer> programs=new HashMap<>();
        List<Instrument> parts=new ArrayList<>(instruments);
        for(Instrument i:parts)
            if(i==null||i.channel<0||i.channel>15||i.channel==9||i.program<0||i.program>127
                    ||programs.put(i.channel,i.program)!=null) throw invalid("Canal o instrumento inválido.");
        parts.sort(Comparator.comparingInt(i->i.channel));
        List<Note> score=new ArrayList<>(notes);
        int end=0;
        List<Event> events=new ArrayList<>();
        for(Note n:score) {
            if(n==null||n.tick<0||n.tick>=MAX_TICKS||n.duration<=0||n.duration>MAX_TICKS-n.tick
                    ||!programs.containsKey(n.channel)||n.pitch<0||n.pitch>127||n.velocity<1||n.velocity>127)
                throw invalid("Nota o intervalo inválido.");
            end=Math.max(end,n.tick+n.duration);
            events.add(new Event(n.tick,true,n));
            events.add(new Event(n.tick+n.duration,false,n));
        }
        // End a note before retriggering at the same tick.
        events.sort(EVENT_ORDER);
        boolean[][] active=new boolean[16][128];
        int total=0; int[] perChannel=new int[16];
        for(Event e:events) {
            Note n=e.note;
            if(e.on) {
                if(active[n.channel][n.pitch]||++total>MAX_POLYPHONY||++perChannel[n.channel]>8)
                    throw invalid("Solapamiento o polifonía excesivos.");
                active[n.channel][n.pitch]=true;
            } else {
                if(!active[n.channel][n.pitch]) throw invalid("Nota sin inicio.");
                active[n.channel][n.pitch]=false; total--; perChannel[n.channel]--;
            }
        }
        if(total!=0) throw invalid("Notas sin cierre.");
        score.sort(Comparator.comparingInt((Note n)->n.tick).thenComparingInt(n->n.channel)
                .thenComparingInt(n->n.pitch).thenComparingInt(n->n.duration).thenComparingInt(n->n.velocity));
        return new Draft(bpm,end,parts,score);
    }

    /** A one-use review grant, bound to the exact immutable draft and verified owner's epoch.
     * The future UI must supply the actual owner stamp and an explicit human confirmation.
     * This pure encoder grants no authentication and must not be exposed as a model tool. */
    public static final class Approval {
        private final Draft draft;
        private final long ownerStamp;
        private final LongSupplier currentOwnerStamp;
        private final AtomicBoolean used=new AtomicBoolean();
        private Approval(Draft d,long stamp,LongSupplier current) {
            draft=d;ownerStamp=stamp;currentOwnerStamp=current;
        }
    }
    public static Approval approve(Draft draft,String reviewedSha256,boolean explicitlyConfirmed,
                                   long ownerStamp,LongSupplier currentVerifiedOwnerStamp) {
        if(draft==null||!explicitlyConfirmed||ownerStamp<=0||currentVerifiedOwnerStamp==null
                ||!draft.reviewSha256.equals(reviewedSha256)||currentVerifiedOwnerStamp.getAsLong()!=ownerStamp)
            throw invalid("Confirmación del propietario o revisión inválida.");
        return new Approval(draft,ownerStamp,currentVerifiedOwnerStamp);
    }

    /** Produces bytes only after reviewing and approving this draft. Caller handles authenticated file save. */
    public static byte[] encode(Draft draft,Approval approval) {
        if(draft==null||approval==null||approval.draft!=draft||!approval.used.compareAndSet(false,true)
                ||approval.currentOwnerStamp.getAsLong()!=approval.ownerStamp)
            throw invalid("Autorización ausente, revocada o consumida.");
        byte[] midi=smf(draft);
        if(approval.currentOwnerStamp.getAsLong()!=approval.ownerStamp)
            throw invalid("La autorización cambió.");
        return midi;
    }

    private static final class Event {
        final int tick; final boolean on; final Note note;
        Event(int tick,boolean on,Note note) {this.tick=tick;this.on=on;this.note=note;}
    }
    private static final Comparator<Event> EVENT_ORDER=Comparator.comparingInt((Event e)->e.tick)
            .thenComparingInt(e->e.on?1:0).thenComparingInt(e->e.note.channel).thenComparingInt(e->e.note.pitch);

    private static byte[] canonical(Draft d) {
        try {
            ByteArrayOutputStream raw=new ByteArrayOutputStream();
            DataOutputStream out=new DataOutputStream(raw);
            out.writeUTF("salve-original-midi-v1");out.writeInt(PPQ);out.writeInt(d.bpm);out.writeInt(d.instruments.size());
            for(Instrument i:d.instruments){out.writeInt(i.channel);out.writeInt(i.program);}
            out.writeInt(d.notes.size());
            for(Note n:d.notes){out.writeInt(n.tick);out.writeInt(n.duration);out.writeInt(n.channel);out.writeInt(n.pitch);out.writeInt(n.velocity);}
            out.flush();return raw.toByteArray();
        } catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    private static byte[] smf(Draft draft) {
        try {
            ByteArrayOutputStream track=new ByteArrayOutputStream();
            int micros=Math.round(60_000_000f/draft.bpm);
            track.write(0);track.write(0xff);track.write(0x51);track.write(3);
            track.write(micros>>16&255);track.write(micros>>8&255);track.write(micros&255);
            for(Instrument i:draft.instruments){track.write(0);track.write(0xc0|i.channel);track.write(i.program);}
            List<Event> events=new ArrayList<>();
            for(Note n:draft.notes){events.add(new Event(n.tick,true,n));events.add(new Event(n.tick+n.duration,false,n));}
            events.sort(EVENT_ORDER);
            int last=0;
            for(Event e:events) {
                vlq(track,e.tick-last);last=e.tick;
                track.write((e.on?0x90:0x80)|e.note.channel);track.write(e.note.pitch);track.write(e.on?e.note.velocity:0);
            }
            track.write(0);track.write(0xff);track.write(0x2f);track.write(0);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            DataOutputStream out=new DataOutputStream(bytes);
            out.writeBytes("MThd");out.writeInt(6);out.writeShort(0);out.writeShort(1);out.writeShort(PPQ);
            out.writeBytes("MTrk");out.writeInt(track.size());track.writeTo(out);out.flush();
            return bytes.toByteArray();
        } catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    private static void vlq(ByteArrayOutputStream out,int delta) {
        int packed=delta&127;
        while((delta>>>=7)!=0) packed=(packed<<8)|(delta&127)|128;
        while(true){out.write(packed&255);if((packed&128)==0)break;packed>>>=8;}
    }
    private static String digest(byte[] raw) {
        try {
            StringBuilder result=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(raw))result.append(String.format(Locale.ROOT,"%02x",b&255));
            return result.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException(reason);}
}
