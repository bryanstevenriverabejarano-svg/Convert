package salve.work;

import java.util.EnumMap;
import java.util.UUID;

/** An explicit, process-local one-shot authorization; never restore grants from disk. */
public final class BackgroundGrantGate {
    public enum Task { DREAM, PLAY, FOCUSED_SLEEP }
    static final long MAX_AGE_MS = 15 * 60 * 1000L;
    private static final class Grant {
        final String token=UUID.randomUUID().toString();
        final long owner, issued;
        boolean claimed;
        Grant(long owner,long issued){this.owner=owner;this.issued=issued;}
    }
    private final EnumMap<Task,Grant> grants=new EnumMap<>(Task.class);
    public synchronized String issue(Task task,boolean ownerVerified,long owner,long now){
        if(!ownerVerified || owner<0 || now<0)return null;
        Grant grant=new Grant(owner,now);grants.put(task,grant);return grant.token;
    }
    public synchronized boolean current(Task task,String token,boolean ownerVerified,long owner,long now,boolean paused){
        Grant grant=grants.get(task);
        if(grant==null || token==null || !grant.token.equals(token))return false;
        if(!ownerVerified || paused || grant.owner!=owner || now<grant.issued || now-grant.issued>MAX_AGE_MS){
            grants.remove(task);return false;
        }
        return true;
    }
    public synchronized boolean claim(Task task,String token,boolean ownerVerified,long owner,long now,boolean paused){
        if(!current(task,token,ownerVerified,owner,now,paused))return false;
        Grant grant=grants.get(task);
        if(grant.claimed)return false;
        grant.claimed=true;return true;
    }
    public synchronized void finish(Task task,String token){
        Grant grant=grants.get(task);if(grant!=null && grant.token.equals(token))grants.remove(task);
    }
    public synchronized void revoke(Task task){grants.remove(task);}
    public synchronized void revokeAll(){grants.clear();}
}
