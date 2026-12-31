package salve.core.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Experimental derived retrieval strength. Never a truth score, a memory write or a skill certificate. */
public final class RecallStrength {
    static final long HOUR=3600000L, DAY=24*HOUR, MIN_GAP=6*HOUR;
    static final double MAX_BONUS=.08;
    static final int MAX_BASE=8, MAX_NEAR=32, MAX_EXTRA=2;
    final long revision,lastSeq,lastVerified;
    final int spaced,contexts,failures;
    RecallStrength(long rev){this(rev,0,0,0,0,0);}
    RecallStrength(long rev,long seq,long time,int spaced,int contexts,int failures){
        if(rev<0||seq<0||time<0||spaced<0||spaced>255||failures<0||failures>255||(spaced==0&&(time!=0||contexts!=0))||(spaced>0&&(time<=0||contexts==0)))throw new IllegalArgumentException("Invalid practice state");
        revision=rev;lastSeq=seq;lastVerified=time;this.spaced=spaced;this.contexts=contexts;this.failures=failures;
    }
    /** Only controller-attested feedback for an exact live source version may create learning evidence. */
    RecallStrength receive(long sequence,long sourceRevision,long now,int contextBucket,boolean verified,boolean sourceCurrent,boolean success){
        if(!verified||!sourceCurrent||sourceRevision!=revision||sequence<=lastSeq||now<=0||now<lastVerified||contextBucket<0||contextBucket>=32)return this;
        if(!success)return new RecallStrength(revision,sequence,lastVerified,spaced,contexts,Math.min(255,failures+1));
        if(lastVerified>0&&now-lastVerified<MIN_GAP)return new RecallStrength(revision,sequence,lastVerified,spaced,contexts,failures);
        return new RecallStrength(revision,sequence,now,Math.min(255,spaced+1),contexts|(1<<contextBucket),Math.max(0,failures-1));
    }
    double bonus(long now,int bucket){
        if(spaced==0||now<lastVerified||bucket<0||bucket>=32)return 0;
        double diversity=Math.min(4,Integer.bitCount(contexts))/4.0;
        double durable=.05*(1-Math.exp(-spaced/5.0))*(.4+.6*diversity);
        double recent=.03*Math.exp(-(double)(now-lastVerified)/(30.0*DAY))*((contexts&(1<<bucket))!=0?1:.25);
        return Math.min(MAX_BONUS,durable+recent)/(1+.25*failures);
    }
    static final class Candidate {
        final long id,revision;final double similarity;final RecallStrength practice;
        Candidate(long id,long rev,double sim,RecallStrength p){if(id<=0||rev<0||!Double.isFinite(sim)||sim<-1.00001||sim>1.00001)throw new IllegalArgumentException("Invalid candidate");this.id=id;revision=rev;similarity=sim;practice=p;}
        double bonus(long now,int bucket){return practice!=null&&practice.revision==revision?practice.bonus(now,bucket):0;}
    }
    /** Preserve every original baseline candidate. Additional associative candidates occupy only separate bounded slots. */
    static List<Long> protectedUnion(List<Candidate> base,List<Candidate> nearby,long now,int contextBucket,int maxExtra){
        if(base==null||nearby==null||base.size()>MAX_BASE||nearby.size()>MAX_NEAR||maxExtra<0||maxExtra>MAX_EXTRA||contextBucket<0||contextBucket>=32)throw new IllegalArgumentException("Invalid candidate budget");
        ArrayList<Long> out=new ArrayList<>();Set<Long> seen=new HashSet<>();double top=-2;
        for(Candidate c:base){if(c==null||!seen.add(c.id))throw new IllegalArgumentException("Duplicate baseline candidate");out.add(c.id);top=Math.max(top,c.similarity);}
        if(base.isEmpty()||maxExtra==0)return Collections.unmodifiableList(out);
        ArrayList<Candidate> extra=new ArrayList<>();for(Candidate c:nearby){if(c==null||seen.contains(c.id)||c.bonus(now,contextBucket)<=0||c.similarity<top-.18)continue;extra.add(c);}
        extra.sort(Comparator.comparingDouble((Candidate c)->c.bonus(now,contextBucket)).reversed().thenComparing(Comparator.comparingDouble((Candidate c)->c.similarity).reversed()).thenComparingLong(c->c.id));
        int added=0;for(Candidate c:extra){if(added>=maxExtra)break;if(seen.add(c.id)){out.add(c.id);added++;}}
        return Collections.unmodifiableList(out);
    }
}
