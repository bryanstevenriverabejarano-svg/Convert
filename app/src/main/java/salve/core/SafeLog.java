package salve.core;

import android.util.Log;

/**
 * Deja constancia de un fallo que se decidió no propagar, sin que el propio registro pueda romper
 * nada: en las pruebas JVM sin Robolectric {@link Log} lanza «not mocked», y ese error no debe
 * cambiar el camino que ya tomaba el código.
 */
public final class SafeLog {
    private SafeLog() { }

    public static void w(String tag, String message, Throwable error) {
        try { Log.w(tag, message, error); }
        catch (RuntimeException | LinkageError unavailable) { /* sin registro disponible */ }
    }
}
