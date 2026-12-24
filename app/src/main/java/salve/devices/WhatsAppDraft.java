package salve.devices;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** An explicit draft destination. It never resolves a contact or sends a message. */
public final class WhatsAppDraft {
    private static final java.util.regex.Pattern E164 = java.util.regex.Pattern.compile("\\+[1-9][0-9]{6,14}");
    private static final java.util.regex.Pattern LOCAL = java.util.regex.Pattern.compile("[0-9]{3,15}");

    private final String phone;
    private final String message;

    private WhatsAppDraft(String phone, String message) {
        this.phone = phone;
        this.message = message;
    }

    public static WhatsAppDraft create(String phoneInput, String message) {
        String phone = singleNumberOrNull(phoneInput);
        if (phone == null || !E164.matcher(phone).matches()) {
            throw new IllegalArgumentException("Escribe el número internacional con + y código de país, sin extensiones.");
        }
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Escribe el texto del borrador.");
        }
        if (message.length() > 4_000) {
            throw new IllegalArgumentException("El borrador admite hasta 4000 caracteres.");
        }
        // Preview and encoded draft must be the same text; never silently
        // replace malformed UTF-16 or allow bidi controls to spoof the preview.
        if (message.codePoints().anyMatch(c -> (c >= 0xD800 && c <= 0xDFFF)
                || (c >= 0x202A && c <= 0x202E) || (c >= 0x2066 && c <= 0x2069)
                || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')))
            throw new IllegalArgumentException("El borrador contiene caracteres no válidos.");
        return new WhatsAppDraft(phone, message);
    }

    /**
     * Número de la agenda en formato internacional si ya lo trae (+34…, 0034…); null si es local.
     * Los números locales se convierten con el país del móvil en la pantalla, no aquí.
     */
    public static String internationalOrNull(String number) {
        String clean = singleNumberOrNull(number);
        if (clean == null) return null;
        if (clean.startsWith("00")) clean = "+" + clean.substring(2);
        return E164.matcher(clean).matches() ? clean : null;
    }

    /** Only a single, syntactically local subscriber number may reach Android's country conversion. */
    public static String localNumberOrNull(String number) {
        String clean = singleNumberOrNull(number);
        return clean != null && !clean.startsWith("00") && LOCAL.matcher(clean).matches() ? clean : null;
    }

    /** Accept digits and ordinary formatting; reject alternatives, extensions, and post-dial syntax.
     *  In particular, never strip slash, dot, comma, semicolon, #, * or letters. */
    public static String singleNumberOrNull(String number) {
        if (number == null || number.length() > 64
                || number.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT)) return null;
        String text = number.trim();
        if (text.isEmpty()) return null;
        StringBuilder digits = new StringBuilder();
        int opened = 0, insideDigits = 0;
        boolean inside = false, separator = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                digits.append(c); if (inside) insideDigits++; separator = false;
            } else if (c == '+' && i == 0) {
                digits.append(c);
            } else if (c == '(' && !inside && opened == 0) {
                inside = true; opened++; insideDigits = 0; separator = false;
            } else if (c == ')' && inside && insideDigits > 0) {
                inside = false; separator = false;
            } else if ((c == ' ' || c == '-') && !inside && !separator && digits.length() > 0
                    && digits.charAt(digits.length() - 1) != '+') {
                separator = true;
            } else return null;
        }
        if (inside || separator || digits.length() == 0) return null;
        String clean = digits.toString();
        int length = clean.startsWith("+") ? clean.length() - 1 : clean.length();
        return length >= 3 && length <= 17 ? clean : null;
    }

    public String getPhone() { return phone; }
    public String getMessage() { return message; }

    public String getUrl() {
        try {
            return "https://wa.me/" + phone.substring(1) + "?text="
                    + URLEncoder.encode(message, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
