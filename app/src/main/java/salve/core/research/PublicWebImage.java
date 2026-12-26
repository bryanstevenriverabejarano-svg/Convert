package salve.core.research;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.NetworkResourcePolicy;

/** Data-only raster candidates from actually fetched public HTML; never executes markup. */
public final class PublicWebImage {
    public static final int MAX_BYTES = 1_000_000;
    private static final Pattern IMG = Pattern.compile("(?is)<img\\b");
    private static final Pattern SRC = attribute("src");
    private static final Pattern LAZY = attribute("data-src");
    private static final Pattern ALT = attribute("alt");
    private static final Pattern SRCSET = attribute("srcset"), LAZY_SET = attribute("data-srcset");
    private static final Pattern WIDTH_OPTION = Pattern.compile("^([^\\s]+)\\s+(\\d{2,4})w$");
    private static final Pattern WIDTH = attribute("width"), HEIGHT = attribute("height");
    private static final Pattern EXECUTABLE = Pattern.compile("(?is)<(script|style|noscript)\\b[^>]*>.*?(?:</\\1\\s*>|\\z)|<!--.*?(?:-->|\\z)");
    private static final Pattern MAIN_START = Pattern.compile("(?is)<(main|article)\\b[^>]{0,4096}>");
    private static final Pattern NAVIGATION = Pattern.compile("(?is)<(nav|footer|aside)\\b[^>]*>.*?(?:</\\1\\s*>|\\z)");
    private static final Pattern PAGE_CHROME = Pattern.compile("(?is)<header\\b[^>]*>.*?(?:</header\\s*>|\\z)");
    private static final Pattern SECRET = Pattern.compile("(?i)(?:token|auth|session|signature|credential|secret|password|api[-_]?key|access[-_]?key|x-amz-|x-goog-|expires)");
    private static final Pattern DECOR = Pattern.compile("(?iu)\\b(?:logo|icon|icono|avatar|favicon|tracker|pixel|banner|advertisement|publicidad)\\b");
    public final String pageUrl, imageUrl, alt;

    private PublicWebImage(String pageUrl, String imageUrl, String alt) {
        this.pageUrl = pageUrl; this.imageUrl = imageUrl; this.alt = alt;
    }
    private static Pattern attribute(String name) {
        return Pattern.compile("(?is)(?:^|\\s)" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'<>]+))");
    }
    private static String attr(Pattern pattern, String tag) {
        Matcher m = pattern.matcher(tag);
        if (!m.find()) return "";
        for (int i = 1; i <= 3; i++) if (m.group(i) != null)
            return m.group(i).replace("&amp;", "&").replace("&quot;", "\"").trim();
        return "";
    }
    private static boolean tiny(String value) {
        try { return value.matches("\\d{1,5}") && Integer.parseInt(value) < 128; }
        catch (NumberFormatException invalid) { return true; }
    }

    /** Public HTTPS only. No userinfo, local addresses, signed/private access parameters, or non-raster suffixes. */
    public static String publicRasterUrl(String raw) {
        if (raw == null || raw.length() > 900) return null;
        NetworkResourcePolicy.Validation checked = NetworkResourcePolicy.validateKnowledgeUrl(raw);
        if (!checked.allowed) return null;
        try {
            URI uri = URI.create(checked.normalizedUrl);
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            if (path.endsWith(".svg") || path.endsWith(".gif") || path.endsWith(".pdf") || path.endsWith(".ico")) return null;
            if (uri.getRawQuery() != null) for (String part : uri.getRawQuery().split("&", -1)) {
                String name = URLDecoder.decode(part.split("=", 2)[0], StandardCharsets.UTF_8.name());
                if (SECRET.matcher(name).find() || name.matches("(?i)key|sig|jwt|code")) return null;
            }
            String u = checked.normalizedUrl;
            int fragment = u.indexOf('#');
            return fragment >= 0 ? u.substring(0, fragment) : u;
        } catch (Exception invalid) { return null; }
    }

    public static List<PublicWebImage> extract(String html, String pageUrl) {
        if (html == null || html.length() > NetworkResourcePolicy.MAX_KNOWLEDGE_BYTES
                || pageUrl == null || !NetworkResourcePolicy.validateKnowledgeUrl(pageUrl).allowed)
            return Collections.emptyList();
        String cleaned = articleContent(EXECUTABLE.matcher(html).replaceAll(" "));
        List<PublicWebImage> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher matcher = IMG.matcher(cleaned);
        int examined = 0, cursor = 0;
        while (out.size() < 12 && examined++ < 128 && cursor < cleaned.length() && matcher.find(cursor)) {
            int from = matcher.end(), end = cleaned.indexOf('>', from);
            if (end < 0 || end - from > 4096) {
                cursor = Math.min(cleaned.length(), from + 4096);
                continue;
            }
            cursor = end + 1;
            String tag = cleaned.substring(from, end);
            String alt = attr(ALT, tag);
            if (alt.isEmpty() || alt.length() > 200 || DECOR.matcher(alt).find()
                    || tiny(attr(WIDTH, tag)) || tiny(attr(HEIGHT, tag))) continue;
            String src = boundedThumbnail(attr(SRCSET, tag), pageUrl);
            if (src == null) src = boundedThumbnail(attr(LAZY_SET, tag), pageUrl);
            if (src == null) src = attr(SRC, tag);
            if (src.isEmpty() || src.startsWith("data:")) src = attr(LAZY, tag);
            if (src.isEmpty()) continue;
            try {
                String image = publicRasterUrl(URI.create(pageUrl).resolve(src).toString());
                if (image != null && seen.add(image)) out.add(new PublicWebImage(pageUrl, image, alt));
            } catch (IllegalArgumentException invalid) { /* untrusted HTML */ }
        }
        return Collections.unmodifiableList(out);
    }

    /** Prefer the actual content region, not global-navigation thumbnails that can fill the limit first. */
    private static String articleContent(String html) {
        Matcher region = MAIN_START.matcher(html);
        if (region.find()) {
            String tag = region.group(1).toLowerCase(Locale.ROOT);
            int end = html.toLowerCase(Locale.ROOT).indexOf("</" + tag, region.end());
            if (end > region.end()) return NAVIGATION.matcher(html.substring(region.end(), end)).replaceAll(" ");
        }
        // Some public pages do not declare a main region. Avoid the most common navigation blocks.
        return NAVIGATION.matcher(PAGE_CHROME.matcher(html).replaceAll(" ")).replaceAll(" ");
    }

    /** Prefer a responsive raster no larger than 1024 pixels over a multi-megabyte original. */
    private static String boundedThumbnail(String set, String page) {
        if (set.isEmpty() || set.length() > 900) return null;
        String best = null;
        int widest = 0, inspected = 0;
        for (String part : set.split(",")) {
            if (++inspected > 8) break;
            Matcher choice = WIDTH_OPTION.matcher(part.trim());
            if (!choice.matches()) continue;
            int width = Integer.parseInt(choice.group(2));
            if (width < 256 || width > 1024 || width <= widest) continue;
            try {
                String url = publicRasterUrl(URI.create(page).resolve(choice.group(1)).toString());
                if (url != null) { widest = width; best = url; }
            } catch (IllegalArgumentException invalid) { }
        }
        return best;
    }

    /** Validate the declared format and actual magic before decoding on Android. */
    public static boolean validRaster(String type, byte[] bytes) {
        if (type == null || bytes == null || bytes.length < 12 || bytes.length > MAX_BYTES) return false;
        String t = type.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        if (t.equals("image/png")) return (bytes[0] & 255) == 137 && bytes[1] == 80 && bytes[2] == 78
                && bytes[3] == 71 && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10;
        if (t.equals("image/jpeg")) return (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255;
        return t.equals("image/webp") && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F'
                && bytes[3] == 'F' && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    public static final class Raster {
        public final String pageUrl, imageUrl, contentType;
        public final byte[] bytes;
        public Raster(String pageUrl, String imageUrl, String type, byte[] bytes) {
            if (!validRaster(type, bytes)) throw new IllegalArgumentException("Invalid raster");
            this.pageUrl = pageUrl; this.imageUrl = imageUrl; this.contentType = type;
            this.bytes = bytes;
        }
    }
}
