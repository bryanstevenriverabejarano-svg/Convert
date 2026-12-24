package salve.core.conversation;

/** Limita respuestas conservando, cuando es posible, frases completas. */
public final class ResponseLimiter {
    private ResponseLimiter() {}

    public static String limit(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) return text;
        if (maxChars < 4) {
            int safe = Math.max(0, maxChars);
            if (safe > 0 && Character.isHighSurrogate(text.charAt(safe - 1))) safe--;
            return text.substring(0, safe);
        }

        int searchFrom = Math.max(0, maxChars / 2);
        int boundary = -1;
        for (int i = maxChars - 2; i >= searchFrom; i--) {
            char c = text.charAt(i);
            if (c == '.' && i > 0 && Character.isDigit(text.charAt(i-1))) continue;
            if (c == '.' || c == '!' || c == '?' || c == '\n') {
                boundary = i + 1;
                break;
            }
        }
        if (boundary < 0) {
            boundary = text.lastIndexOf(' ', maxChars - 1);
        }
        if (boundary <= 0) boundary = maxChars - 1;
        if (boundary > 0 && Character.isHighSurrogate(text.charAt(boundary-1))) boundary--;
        return text.substring(0, boundary).trim() + "…";
    }
}
