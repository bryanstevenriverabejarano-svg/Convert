package salve.core.devicecontrol;

/** A bounded, process-local proposal. Grant is not an Android permission or approval of another item. */
public final class PanelProposalGate {
    private static final long MAX_AGE_MS=60_000L;
    public static final class Proposal {
        final long owner, issued;
        final String purpose;
        private Proposal(long owner,long issued,String purpose){this.owner=owner;this.issued=issued;this.purpose=purpose;}
    }
    private Proposal active;
    public synchronized Proposal begin(long owner,long now,String purpose){
        active=null;
        if(owner<0||now<0||purpose==null||purpose.isEmpty())return null;
        return active=new Proposal(owner,now,purpose);
    }
    public synchronized boolean current(Proposal p,long owner,long now,String purpose,boolean visible){
        if(p==null||p!=active)return false;
        if(!visible||owner!=p.owner||!p.purpose.equals(purpose)||now<p.issued||now-p.issued>MAX_AGE_MS){active=null;return false;}
        return true;
    }
    public synchronized boolean consume(Proposal p,long owner,long now,String purpose,boolean visible){
        if(!current(p,owner,now,purpose,visible))return false;
        active=null;return true;
    }
    public synchronized void cancel(Proposal p){if(p==active)active=null;}
    public synchronized void clear(){active=null;}
}
