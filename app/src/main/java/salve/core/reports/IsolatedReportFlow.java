package salve.core.reports;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.BiFunction;

/** One pending literal draft, same verified owner proof, monotonic expiry, one-shot save.
 * No filesystem, model, history, source retrieval or permissions on its own. */
public final class IsolatedReportFlow<T> {
    private static final long TTL_MS=180000L;
    public enum Result { DENIED, CANCELLED, NO_DRAFT, WRITE_FAILED, SAVED, SAVED_NOT_PUBLISHED }
    private final LongSupplier proof, elapsed;
    private IsolatedReportDraft.Draft pending;
    private long ownerStamp, expires;
    public IsolatedReportFlow(LongSupplier proof,LongSupplier elapsed){this.proof=proof;this.elapsed=elapsed;}
    public IsolatedReportDraft.Draft prepare(IsolatedReportDraft.Request request,long dispatchStamp) {
        pending=null;
        if(request==null||dispatchStamp<=0||proof.getAsLong()!=dispatchStamp)return null;
        IsolatedReportDraft.Draft draft=request.draft();
        if(proof.getAsLong()!=dispatchStamp)return null;
        ownerStamp=dispatchStamp; expires=elapsed.getAsLong()+TTL_MS;pending=draft;
        return draft;
    }
    public void clear(){pending=null;}
    public void discard(String id) { if(pending!=null&&pending.id.equals(id))pending=null; }
    public Result confirm(String id,BiFunction<IsolatedReportDraft.Draft,BooleanSupplier,T> write,
                          Consumer<T> publish) {
        IsolatedReportDraft.Draft draft=pending;
        if(draft==null||!draft.id.equals(id))return Result.NO_DRAFT;
        pending=null;
        final long stamp=ownerStamp, deadline=expires;
        BooleanSupplier current=()->stamp>0&&proof.getAsLong()==stamp&&elapsed.getAsLong()<=deadline;
        if(!current.getAsBoolean())return Result.CANCELLED;
        T receipt;
        try { receipt=write.apply(draft,current); }
        catch(RuntimeException failed){return Result.WRITE_FAILED;}
        if(!current.getAsBoolean())return Result.CANCELLED;
        if(receipt==null)return Result.WRITE_FAILED;
        try {publish.accept(receipt);}
        catch(RuntimeException unavailable){return Result.SAVED_NOT_PUBLISHED;}
        return Result.SAVED;
    }
    public long ownerStamp(){return ownerStamp;}
}
