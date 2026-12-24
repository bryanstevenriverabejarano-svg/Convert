package salve.core.cognition;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import salve.core.devicecontrol.AppActionCommand;
import salve.core.text.FastText;
import salve.core.voice.MusicControlCommand;
import salve.core.voice.ScreenReadCommand;

/**
 * Aprender de las correcciones de Bryan: si dice algo que Salve no hace («entra en me gusta») y
 * enseguida lo repite de otra forma que sí funciona («pon mis me gusta»), Salve apunta que la primera
 * frase significa lo mismo. La próxima vez la entiende a la primera, con cualquier modelo.
 *
 * <p>Límites: solo acciones sencillas y reversibles (música que suena, leer la pantalla, sus me
 * gusta); solo si la corrección llega en menos de un minuto y comparte alguna palabra con lo que dijo
 * antes; como mucho 100 frases. «Olvida las frases que aprendiste» lo borra todo.</p>
 */
public final class LearnedPhrases {
    public interface Store { String load(); void save(String data); }

    static final int MAX = 100;
    static final long WINDOW_MS = 60_000L;
    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9 ]");
    private static final Pattern FORGET = Pattern.compile(
            "^(?:salve )?(?:olvida|borra) (?:las |todas las )?(?:frases|expresiones|correcciones) (?:que )?(?:has )?(?:aprendid[oa]s?|aprendiste)$");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "salve", "porfa", "favor", "ahora", "puedes", "podrias", "quiero", "dime", "esto", "esta", "este",
            "pon", "ponme", "lee", "leeme", "dale", "que", "las", "los", "una", "unos", "mis", "tus"));

    private final Store store;
    private final LinkedHashMap<String, String> learned = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) { return size() > MAX; }
    };
    private String pending;
    private long pendingAt;

    public LearnedPhrases(Store store) {
        this.store = store;
        String data = store == null ? null : store.load();
        if (data != null) for (String line : data.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0 && tab < line.length() - 1) learned.put(line.substring(0, tab), line.substring(tab + 1));
        }
    }

    /** La frase equivalente que aprendió para esto, o null. */
    public synchronized String lookup(String input) {
        String key = key(input);
        return key.isEmpty() ? null : learned.get(key);
    }

    /** Este mensaje no lo resolvió ninguna acción directa: si el siguiente lo corrige, se aprende. */
    public synchronized void unresolved(String input, long now) {
        String key = key(input);
        if (key.isEmpty() || key.split(" ").length > 10) { pending = null; return; }
        pending = key; pendingAt = now;
    }

    /**
     * Este mensaje sí se hizo con {@code phrase}. Si corrige al anterior, se aprende.
     * @return la frase anterior que ahora significa lo mismo, o null si no se aprendió nada.
     */
    public synchronized String resolved(String input, String phrase, long now) {
        String before = pending;
        pending = null;
        String key = key(input);
        if (before == null || key.isEmpty() || before.equals(key) || now - pendingAt > WINDOW_MS || now < pendingAt) return null;
        if (!learnable(phrase) || !shareContentWord(before, key)) return null;
        learned.put(before, phrase);
        persist();
        return before;
    }

    public static boolean isForgetCommand(String input) { return FORGET.matcher(key(input)).matches(); }

    public synchronized int forgetAll() {
        int n = learned.size();
        learned.clear();
        pending = null;
        persist();
        return n;
    }

    /** Solo lo sencillo y reversible: nunca llamadas, mensajes, ajustes ni destinos libres. */
    static boolean learnable(String phrase) {
        if (phrase == null) return false;
        if (MusicControlCommand.parse(phrase) != null || ScreenReadCommand.matches(phrase)) return true;
        AppActionCommand action = AppActionCommand.parse(phrase);
        return action != null && action.type == AppActionCommand.Type.LIKED;
    }

    static boolean shareContentWord(String a, String b) {
        Set<String> words = new HashSet<>();
        for (String w : a.split(" ")) if (w.length() >= 4 && !STOP.contains(w)) words.add(stem(w));
        for (String w : b.split(" ")) if (w.length() >= 4 && !STOP.contains(w) && words.contains(stem(w))) return true;
        return false;
    }

    private static String stem(String w) { return w.length() > 5 ? w.substring(0, 5) : w; }

    static String key(String value) {
        if (value == null) return "";
        return FastText.collapseSpaces(NON_WORD.matcher(FastText.stripMarks(Normalizer.normalize(
                value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim()
                .replaceFirst("^(?:oye |hola )?salve ", "");
    }

    private void persist() {
        if (store == null) return;
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> e : learned.entrySet())
            out.append(e.getKey()).append('\t').append(e.getValue().replace('\n', ' ').replace('\t', ' ')).append('\n');
        store.save(out.toString());
    }
}
