package salve.core.identity;
/** One confirmation is valid only in the same live verified session. */
public final class PrivateConfirmation {
    private PrivateConfirmation() {}
    public static boolean current(long expected,long verifiedGeneration,boolean foreground) {
        return foreground && expected>=0 && expected==verifiedGeneration;
    }
}
