package salve.data.tasks;

import java.util.UUID;

/** Reject malformed local worker tokens/timestamps without creating or advancing work. */
final class TaskStoreGuards {
    private TaskStoreGuards() {}
    static boolean owner(String value) {
        if (value == null || value.length() > 128 || value.trim().isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || Character.isWhitespace(c)) return false;
        }
        return true;
    }
    static boolean leaseInput(String value, long now, long duration) {
        return owner(value) && now > 0 && duration > 0 && now <= Long.MAX_VALUE - duration;
    }
    static boolean canonicalTurn(String value) {
        if (value == null || value.length() != 36) return false;
        try { return UUID.fromString(value).toString().equals(value); }
        catch (IllegalArgumentException invalid) { return false; }
    }
}
