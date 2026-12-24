package salve.core.conversation;
/** Owner checkpoint is only opened after verification. Guest state is volatile and revoked at each identity generation. */
public final class ConversationPrivacyScope {
    private final java.util.function.Supplier<ConversationSession> ownerFactory;
    private ConversationSession owner, guest = new ConversationSession();
    private long generation = Long.MIN_VALUE;
    private boolean verified;
    public ConversationPrivacyScope(java.util.function.Supplier<ConversationSession> ownerFactory) { this.ownerFactory = ownerFactory; }
    public synchronized boolean changed(boolean verified, long generation) {
        return this.verified != verified || this.generation != generation;
    }
    public synchronized ConversationSession select(boolean verified, long generation) {
        if (changed(verified, generation)) {
            guest.close();
            if (owner != null) { owner.close(); owner = null; }
            guest = new ConversationSession(); this.generation = generation; this.verified = verified;
        }
        if (verified) {
            if (owner == null || owner.isClosed()) owner = ownerFactory.get();
            owner.loadSaved(); return owner;
        }
        return guest;
    }
    public synchronized void close() { guest.close(); if (owner != null) owner.close(); }
}
