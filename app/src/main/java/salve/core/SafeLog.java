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
        // Tanto el mensaje del llamador como el mensaje/stack del Throwable pueden contener
        // nombres, recuerdos, rutas o credenciales. Solo emitir el tipo de error, sin datos.
        try { Log.w("Salve/SafeLog", "Fallo recuperable: " + (error == null ? "sin excepción" : error.getClass().getSimpleName())); }
        catch (RuntimeException | LinkageError unavailable) { /* sin registro disponible */ }
    }
}
