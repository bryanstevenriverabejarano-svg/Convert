package salve.core.memory;

/** Verified-owner screenshots are permitted only on the visible focused map.
 * A background/expired/unverified window must remain protected. */
public final class MapPrivateWindowPolicy {
    private MapPrivateWindowPolicy() {}
    public static boolean shouldSecure(boolean verified, boolean resumed, boolean focused, boolean viewPresent) {
        return !(verified && resumed && focused && viewPresent);
    }
}
