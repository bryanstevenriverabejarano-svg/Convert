package salve.avatar;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Las versiones del cuerpo de Salve, en orden de evolución. La primera es la actual; las anteriores se
 * conservan intactas en el Vestuario como registro de cómo ha ido cambiando.
 * Cada versión es una carpeta de assets avatar/&lt;id&gt;/ con base.png, manifest.json y su capa astral.
 */
public final class AvatarBodyVersions {
    public static final class Version {
        public final String id, name, approved, note;
        Version(String id, String name, String approved, String note) {
            this.id = id; this.name = name; this.approved = approved; this.note = note;
        }
    }

    public static final String CURRENT = "realistic";
    public static final String V1 = "realistic_v1";
    public static final String PREVIEW = "realistic_adult_preview";
    public static final String BABEL = "realistic_babel_20270101";
    public static final String BABEL_LOOK = "realistic_babel_look01_20270101";
    /** Variantes del Vestuario que comparten las animaciones de la actual y solo cambian su base. */
    public static final String TILTED = "realistic_inclinada", OPEN = "realistic_abierto", OCT26 = "realistic_2610";
    private static final List<Version> ALL = Collections.unmodifiableList(Arrays.asList(
            new Version(CURRENT, "Salve actual", "27 oct 2026",
                    "Traje blanco de una pieza con el pecho cubierto y la cabeza recta, colas y líneas cian que recorren su cuerpo desde el núcleo del cuello; anda, gira, baila, duerme y se despierta."),
            new Version(PREVIEW, "Salve adulta · prueba visual", "31 dic 2026",
                    "Prototipo reversible: frontal y giro renovados, marcha lenta y posturas. Aún no están calibrados el parpadeo ni la boca; conserva el despertar original."),
            new Version(TILTED, "Salve · cabeza inclinada", "27 oct 2026",
                    "La misma de pecho cubierto, sonriendo con la cabeza ladeada; mismas animaciones."),
            new Version(OPEN, "Salve · escote abierto", "27 oct 2026",
                    "La misma Salve con el escote abierto; mismas animaciones."),
            new Version(OCT26, "Salve del 26 de octubre", "26 oct 2026",
                    "La base de las 32 ilustraciones, con las bocas H1–H3 dibujadas; mismas animaciones."),
            new Version(V1, "Salve v1", "12 oct 2026",
                    "Su primer cuerpo realista: traje blanco y circuitos azules, con pasos, baile y posturas propios."),
            new Version(BABEL, "Salve · Babel nueva", "1 ene 2027",
                    "Frontal y ocho vistas anteriores preservadas. Conserva los gestos y el sueño originales."),
            new Version(BABEL_LOOK, "Salve · Babel definitiva", "1 ene 2027",
                    "Melena fluida 01, audífonos compactos, ocho ángulos. Conserva las antiguas animaciones de gestos y sueño; animación facial aún sin calibrar.")));

    private static final String PREFS = "salve_avatar_body", KEY = "version";
    private static volatile String selected;
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private AvatarBodyVersions() { }

    public static List<Version> all() { return ALL; }

    public static Version find(String id) {
        for (Version v : ALL) if (v.id.equals(id)) return v;
        return null;
    }

    /** Carpeta del cuerpo que se dibuja ahora (la actual si no se eligió otra o si la guardada ya no existe). */
    public static String selected(Context context) {
        String value = selected;
        if (value == null) {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String saved = prefs.getString(KEY, CURRENT);
            boolean migrated = prefs.getBoolean("babel_preview_migrated", false);
            boolean newLookMigrated = prefs.getBoolean("babel_look01_migrated", false);
            value = resolveLookVersion(resolveInitialVersion(saved, migrated), newLookMigrated);
            if (!migrated || !newLookMigrated) prefs.edit().putString(KEY, value).putBoolean("babel_preview_migrated", true).putBoolean("babel_look01_migrated", true).apply();
            selected = value;
        }
        return value;
    }

    static String resolveInitialVersion(String saved, boolean migrated) {
        if (!migrated && PREVIEW.equals(saved)) return BABEL;
        return find(saved) == null ? CURRENT : saved;
    }

    static String resolveLookVersion(String saved, boolean migrated) {
        return !migrated && BABEL.equals(saved) ? BABEL_LOOK : saved;
    }

    public static void select(Context context, String id) {
        if (find(id) == null) throw new IllegalArgumentException("Esa versión de Salve no existe.");
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY, id).putBoolean("babel_preview_migrated", true).putBoolean("babel_look01_migrated", true).apply();
        selected = id;
        for (Runnable listener : LISTENERS) listener.run();
    }

    public static void addListener(Runnable listener) { if (!LISTENERS.contains(listener)) LISTENERS.add(listener); }
    public static void removeListener(Runnable listener) { LISTENERS.remove(listener); }
}
