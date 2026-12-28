package salve.core.reports;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** One transient UI selection, bound to the exact verified-owner epoch and expiry. No authority
 * can be gained by constructing a ticket; the UI's current proof must still match. */
public final class IllustratedReportGate {
    private static final long TTL_MS=180000L;
    private final BooleanSupplier active;
    private final LongSupplier proof,elapsed;
    private final AtomicLong generation=new AtomicLong();
    public IllustratedReportGate(BooleanSupplier active,LongSupplier proof,LongSupplier elapsed){
        this.active=active;this.proof=proof;this.elapsed=elapsed;
    }
    public Ticket begin(long dispatched){
        long serial=generation.incrementAndGet();
        if(dispatched<=0||!active.getAsBoolean()||proof.getAsLong()!=dispatched)return null;
        return new Ticket(dispatched,serial,elapsed.getAsLong()+TTL_MS);
    }
    public void cancel(){generation.incrementAndGet();}
    public final class Ticket implements BooleanSupplier {
        private final long stamp,serial,deadline;
        private Ticket(long stamp,long serial,long deadline){this.stamp=stamp;this.serial=serial;this.deadline=deadline;}
        @Override public boolean getAsBoolean(){
            return active.getAsBoolean()&&generation.get()==serial&&proof.getAsLong()==stamp&&elapsed.getAsLong()<=deadline;
        }
    }
}
