package salve.core.evaluation;
import java.util.*;

/** Isolated protocol model, no Room, cloud or production callers. */
public final class ShadowSourceProtocol {
    enum Kind { UPSERT, DELETE, SUPERSEDED }
    enum Status { READY, MORE, GAP, SOURCE_CHANGED, RESTORING, CANCELLED, INVALID }
    static final class Watermark {
        final String epoch; final long sequence; final boolean restoreComplete;
        Watermark(String e,long s,boolean complete){if(e==null||e.isEmpty()||s<0)throw new IllegalArgumentException();epoch=e;sequence=s;restoreComplete=complete;}
    }
    static final class Change {
        final long seq,id; final Kind kind; final String fingerprint;
        Change(long s,long id,Kind k,String fp){if(s<1||id<1||k==null|| (k==Kind.UPSERT&&(fp==null||!fp.matches("[0-9a-f]{64}")))||(k!=Kind.UPSERT&&fp!=null))throw new IllegalArgumentException();seq=s;this.id=id;kind=k;fingerprint=fp;}
    }
    static final class Plan {
        final Status status; final Watermark target; final List<Change> operations;
        Plan(Status s,Watermark w,List<Change> ops){status=s;target=w;operations=Collections.unmodifiableList(new ArrayList<>(ops));}
    }
    static Plan plan(Watermark checkpoint,Watermark source,List<Change> ordered,boolean cancelled){
        if(checkpoint==null||source==null||ordered==null||ordered.size()>256)return new Plan(Status.INVALID,checkpoint,Collections.emptyList());
        if(cancelled)return new Plan(Status.CANCELLED,checkpoint,Collections.emptyList());
        if(!source.epoch.equals(checkpoint.epoch)||source.sequence<checkpoint.sequence)return new Plan(Status.SOURCE_CHANGED,checkpoint,Collections.emptyList());
        if(!source.restoreComplete)return new Plan(Status.RESTORING,checkpoint,Collections.emptyList());
        long n=checkpoint.sequence;List<Change> steps=new ArrayList<>();
        for(Change c:ordered){
            if(c==null||c.seq<=n||c.seq>source.sequence||n==Long.MAX_VALUE||c.seq!=n+1)return new Plan(Status.GAP,checkpoint,Collections.emptyList());
            if(c.kind!=Kind.SUPERSEDED)steps.add(c);n=c.seq;
        }
        if(ordered.isEmpty()&&n<source.sequence)return new Plan(Status.GAP,checkpoint,Collections.emptyList());
        return new Plan(n==source.sequence?Status.READY:Status.MORE,new Watermark(source.epoch,n,true),steps);
    }
    /** Never serve claims based on an incomplete or changed mirror; this is not a memory deletion. */
    static boolean canReadCandidates(Watermark checkpoint,Watermark live,boolean pending,boolean indexIntegrity,boolean authorized){
        return checkpoint!=null&&live!=null&&authorized&&indexIntegrity&&!pending&&live.restoreComplete&&checkpoint.restoreComplete&&checkpoint.epoch.equals(live.epoch)&&checkpoint.sequence==live.sequence;
    }
    /** Exact candidate read-back must be checked against the selected event and watermark before publication. */
    static boolean matchesCurrent(Change selected,Change reread,Watermark captured,Watermark live,boolean authorized){
        return selected!=null&&reread!=null&&selected.kind==Kind.UPSERT&&reread.kind==Kind.UPSERT&&selected.id==reread.id&&selected.seq==reread.seq&&selected.fingerprint.equals(reread.fingerprint)&&canReadCandidates(captured,live,false,true,authorized);
    }
}

