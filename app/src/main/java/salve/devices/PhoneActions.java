package salve.devices;

import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import salve.core.devicecontrol.AppActionCommand;
import salve.core.devicecontrol.AppNameMatcher;

/** Acciones visibles en otras apps del propio móvil. No envían nada ni llaman sin confirmación. */
public final class PhoneActions {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^0-9+]");

    public static final String MAPS = "com.google.android.apps.maps";
    public static final String SPOTIFY = "com.spotify.music";
    private static final int MAX_CONTACTS = 6;

    private PhoneActions() { }

    /** Ruta en Google Maps; si no está, cualquier app de mapas; si no, la web de Maps. */
    public static boolean navigate(Context context, String destination) {
        String q = Uri.encode(destination);
        Intent maps = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + q)).setPackage(MAPS);
        Intent anyMap = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + q));
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + q));
        return start(context, maps) || start(context, anyMap) || start(context, web);
    }

    public enum MusicResult {
        MEDIA_REQUESTED, SEARCH_OPENED, FAILED;
        public String message() {
            switch (this) {
                case MEDIA_REQUESTED: return "Envié la petición a Spotify; no hay confirmación de reproducción.";
                case SEARCH_OPENED: return "Solicité abrir la búsqueda/lista en Spotify; no pedí reproducirla después.";
                default: return "No pude solicitar la música a Spotify.";
            }
        }
    }

    /** Compatibility route: transport-only, safe while driving. */
    public static boolean playMusic(Context context, String query) {
        salve.core.voice.MusicSearchContext.clear();
        return MusicController.playFromSearch(context, query, null);
    }

    public static MusicResult requestMusic(Context context, String query) {
        if (playMusic(context, query)) return MusicResult.MEDIA_REQUESTED;
        return searchMusic(context, query) ? MusicResult.SEARCH_OPENED : MusicResult.FAILED;
    }

    /** ¿Está instalada esta app? (Spotify y Maps están declarados en las consultas del manifest). */
    public static boolean isInstalled(Context context, String packageName) {
        try { context.getPackageManager().getPackageInfo(packageName, 0); return true; }
        catch (PackageManager.NameNotFoundException absent) { return false; }
    }

    public static boolean playPlaylist(Context context, String name) {
        salve.core.voice.MusicSearchContext.clear();
        return MusicController.playFromSearch(context, name, playlistExtras(name));
    }

    public static MusicResult requestPlaylist(Context context, String name) {
        if (playPlaylist(context, name)) return MusicResult.MEDIA_REQUESTED;
        return searchMusic(context, name) ? MusicResult.SEARCH_OPENED : MusicResult.FAILED;
    }

    private static android.os.Bundle playlistExtras(String name) {
        android.os.Bundle b = new android.os.Bundle();
        b.putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE);
        b.putString(MediaStore.EXTRA_MEDIA_PLAYLIST, name);
        return b;
    }

    public static boolean playLiked(Context context) {
        salve.core.voice.MusicSearchContext.clear();
        return MusicController.playFromSearch(context, "Tus me gusta", playlistExtras("Tus me gusta"));
    }

    public static MusicResult requestLiked(Context context) {
        if (playLiked(context)) return MusicResult.MEDIA_REQUESTED;
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:collection:tracks")).setPackage(SPOTIFY);
        return start(context, open) ? MusicResult.SEARCH_OPENED : MusicResult.FAILED;
    }

    /** Abre la búsqueda de Spotify con esos resultados, sin poner nada. */
    public static boolean searchMusic(Context context, String query) {
        return start(context, new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(query))).setPackage(SPOTIFY));
    }

    /** App instalada que el usuario puede abrir desde el lanzador. */
    public static final class InstalledApp {
        public final String label, packageName;
        InstalledApp(String label, String packageName) { this.label = label; this.packageName = packageName; }
    }

    /** La app del lanzador cuyo nombre encaja claramente con lo dicho; null si no hay ninguna o hay empate. */
    public static InstalledApp findApp(Context context, String spokenName) {
        // Querying all launcher activities can miss a package on recent Android
        // versions even when the known package is declared in manifest queries.
        if (spokenName != null && "spotify".equalsIgnoreCase(spokenName.trim())
                && isInstalled(context, SPOTIFY))
            return new InstalledApp("Spotify", SPOTIFY);
        try {
            PackageManager pm = context.getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Map<String, String> byPackage = new LinkedHashMap<>();
            for (ResolveInfo info : pm.queryIntentActivities(launcher, 0)) {
                if (info.activityInfo == null || !info.activityInfo.exported || !info.activityInfo.enabled) continue;
                String pkg = info.activityInfo.packageName;
                if (context.getPackageName().equals(pkg) || byPackage.containsKey(pkg)) continue;
                byPackage.put(pkg, info.loadLabel(pm).toString());
            }
            List<String> packages = new ArrayList<>(byPackage.keySet());
            List<String> labels = new ArrayList<>(byPackage.values());
            int index = AppNameMatcher.bestMatch(spokenName, labels, packages);
            return index < 0 ? null : new InstalledApp(labels.get(index), packages.get(index));
        } catch (RuntimeException unavailable) { return null; }
    }

    /** Abre la app (como pulsar su icono). Abrir se deshace solo: no hace falta confirmación. */
    public static boolean openApp(Context context, InstalledApp app) {
        if (app == null) return false;
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(app.packageName);
        return launch != null && start(context, launch);
    }

    private static boolean start(Context context, Intent intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    public static final class Contact {
        public final String name, number, label;
        public Contact(String name, String number, String label) {
            this.name = name; this.number = number; this.label = label == null ? "" : label;
        }
        public String describe() { return name + (label.isEmpty() ? "" : " (" + label + ")") + "\n" + number; }
    }

    public static final class ContactLookup {
        public enum Status { OK, PERMISSION_DENIED, UNAVAILABLE }
        public final Status status;
        public final List<Contact> contacts;
        private ContactLookup(Status status, List<Contact> contacts) {
            this.status = status;
            this.contacts = java.util.Collections.unmodifiableList(new ArrayList<>(contacts));
        }
        private static ContactLookup failed(Status status) {
            return new ContactLookup(status, java.util.Collections.emptyList());
        }
    }

    /** Requiere READ_CONTACTS. Distingue consulta vacía de error; nunca devuelve resultados parciales. */
    public static ContactLookup findContacts(Context context, String name) {
        if (context == null || name == null || name.trim().isEmpty())
            return ContactLookup.failed(ContactLookup.Status.UNAVAILABLE);
        if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return ContactLookup.failed(ContactLookup.Status.PERMISSION_DENIED);
        Map<String, Contact> unique = new LinkedHashMap<>();
        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL};
        String selection = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ? ESCAPE '\\'";
        String order = ContactsContract.CommonDataKinds.Phone.STARRED + " DESC, "
                + ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC";
        try (Cursor cursor = context.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection, selection, new String[]{AppActionCommand.likeArgument(name)}, order)) {
            if (cursor == null) return ContactLookup.failed(ContactLookup.Status.UNAVAILABLE);
            while (cursor.moveToNext() && unique.size() < MAX_CONTACTS) {
                String display = cursor.getString(0), number = cursor.getString(1);
                if (display == null || number == null || number.trim().isEmpty()) continue;
                CharSequence label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.getResources(), cursor.getInt(2), cursor.getString(3));
                String normalized = WhatsAppDraft.singleNumberOrNull(number);
                // Keep invalid/ambiguous alternatives distinct; do not concatenate or silently
                // remove their separators and thereby hide a conflicting directory entry.
                String key = normalized == null ? "raw:" + number.trim() : "num:" + normalized;
                if (!unique.containsKey(key)) unique.put(key, new Contact(display, number.trim(), label == null ? "" : label.toString()));
            }
        } catch (SecurityException denied) { return ContactLookup.failed(ContactLookup.Status.PERMISSION_DENIED); }
        catch (RuntimeException unreadable) { return ContactLookup.failed(ContactLookup.Status.UNAVAILABLE); }
        if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return ContactLookup.failed(ContactLookup.Status.PERMISSION_DENIED);
        return new ContactLookup(ContactLookup.Status.OK, new ArrayList<>(unique.values()));
    }
}
