package salve.core.devicecontrol;

/** In-memory, single-use human review for a specific operation. Never persisted. */
public final class ScreenActionReceipt {
    public enum Operation { EXACT_CLICK, FOCUSED_WRITE, NODE_CLICK, POINT_CLICK, TARGET_CLICK, TARGET_WRITE }
    public static final class Binding {
        public final Operation operation;
        public final String packageName, target, payload;
        public final int x, y;
        public Binding(Operation operation, String packageName, String target, String payload, int x, int y) {
            if (operation == null || packageName == null || packageName.isEmpty()
                    || target == null || payload == null || payload.length() > ScreenSnapshotGuard.MAX_TEXT_LENGTH
                    || target.length() > 2000)
                throw new IllegalArgumentException("Invalid action binding");
            this.operation = operation; this.packageName = packageName; this.target = target;
            this.payload = payload; this.x = x; this.y = y;
        }
        public boolean sameSpec(Binding other) {
            return other != null && operation == other.operation && packageName.equals(other.packageName)
                    && target.equals(other.target) && payload.equals(other.payload) && x == other.x && y == other.y;
        }
    }

    private Binding approved;
    private long owner, at;
    public synchronized void approve(Binding binding, long owner, long at) {
        this.approved = binding; this.owner = owner; this.at = at;
    }
    public synchronized boolean consume(Binding presented, Binding actual, long currentOwner, long now) {
        Binding previous = approved;
        approved = null;
        return previous != null && previous == presented && previous.sameSpec(actual)
                && owner == currentOwner && now >= at && now - at <= ConfirmationContextGuard.TTL_MILLIS;
    }
    public synchronized void invalidate() { approved = null; }
}
