package salve.avatar;

import java.text.Normalizer;
import java.util.Locale;

/** Small persistent design recipe; it does not contain generated images or executable code. */
public final class AvatarDesignSpec {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} _'’-]{0,47}");

    public enum Palette {
        ORIGINAL(0), TURQUOISE(0xFF15CCC8), LAVENDER(0xFF9A86E8), ROSE(0xFFE19CAD), BLUE(0xFF609EE8), AMBER(0xFFE1B36C);
        public final int color;
        Palette(int color) { this.color = color; }
    }
    public enum Pattern { NONE, STARS, STRIPES }
    public static final String CORE_ID = "00000000-0000-0000-0000-000000000003";
    public static AvatarDesignSpec core() { return new AvatarDesignSpec(CORE_ID, "Núcleo", "core", Palette.ORIGINAL, Pattern.NONE); }
    public static final String KURO_ID = "00000000-0000-0000-0000-000000000001";
    public static final String SHIRO_ID = "00000000-0000-0000-0000-000000000002";
    public static boolean isBundled(String id) { return CORE_ID.equals(id) || ORIGINAL_ID.equals(id) || KURO_ID.equals(id) || SHIRO_ID.equals(id); }
    public static AvatarDesignSpec kuro() { return new AvatarDesignSpec(KURO_ID, "Kuro", "kuro", Palette.ORIGINAL, Pattern.NONE); }
    public static AvatarDesignSpec shiro() { return new AvatarDesignSpec(SHIRO_ID, "Shiro", "shiro", Palette.ORIGINAL, Pattern.NONE); }
    public static final String ORIGINAL_ID = "original";
    public final String id, name, template;
    /** Zero preserves the template's original colors. Other colors apply only to validated clothing masks. */
    public final int color;
    public final Palette palette;
    public final Pattern pattern;

    public AvatarDesignSpec(String id, String name, String template, Palette palette, Pattern pattern) {
        if (id == null || !(id.equals(ORIGINAL_ID) || REGEX_1.matcher(id).matches()))
            throw new IllegalArgumentException("Identificador de diseño no válido.");
        this.name = validateName(name);
        AvatarDesignCatalog.template(template);
        if (palette == null || pattern == null) throw new IllegalArgumentException("Falta el color o el patrón.");
        if (id.equals(ORIGINAL_ID) && (!template.equals("original_dress") || palette != Palette.ORIGINAL || pattern != Pattern.NONE))
            throw new IllegalArgumentException("El diseño original se conserva intacto.");
        if ((template.equals("core") || template.equals("kuro") || template.equals("shiro")) && (palette != Palette.ORIGINAL || pattern != Pattern.NONE))
            throw new IllegalArgumentException("Núcleo, Kuro y Shiro conservan los colores y patrones de sus ilustraciones.");
        this.id = id; this.template = template; this.palette = palette; this.pattern = pattern; color = palette.color;
    }
    public static AvatarDesignSpec original() {
        return new AvatarDesignSpec(ORIGINAL_ID, "Vestido original", "original_dress", Palette.ORIGINAL, Pattern.NONE);
    }
    public static String validateName(String name) {
        if (name == null) throw new IllegalArgumentException("Pon un nombre al diseño.");
        String value = Normalizer.normalize(name.trim(), Normalizer.Form.NFC);
        if (!REGEX_2.matcher(value).matches())
            throw new IllegalArgumentException("El nombre debe tener de 1 a 48 letras, números o espacios.");
        return value;
    }
    static String normalizedName(String name) { return validateName(name).toLowerCase(Locale.ROOT); }
}
