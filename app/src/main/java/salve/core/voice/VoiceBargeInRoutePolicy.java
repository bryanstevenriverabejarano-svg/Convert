package salve.core.voice;

/** Pure denial policy: only one explicitly identified communication output, never a list of connected devices. */
final class VoiceBargeInRoutePolicy {
    private VoiceBargeInRoutePolicy() { }

    static boolean exactlyOneSupported(int[] types) {
        if (types == null || types.length != 1) return false;
        switch (types[0]) {
            case 3: // TYPE_WIRED_HEADSET
            case 4: // TYPE_WIRED_HEADPHONES
            case 7: // TYPE_BLUETOOTH_SCO
            case 22: // TYPE_USB_HEADSET
            case 23: // TYPE_HEARING_AID
            case 26: // TYPE_BLE_HEADSET
                return true;
            default:
                return false;
        }
    }
}
