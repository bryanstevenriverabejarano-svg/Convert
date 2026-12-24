package salve.core.cognition;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Cuando su modelo de significado (E5, el de su memoria) ya ha entendido con seguridad que Bryan
 * pide una acción sencilla y reversible —leer la pantalla, la música que suena, sus «me gusta»—,
 * Salve la hace sin esperar a que el LLM elija la herramienta. Así funciona igual con cualquier
 * modelo de lenguaje descargado: E2B, E4B u otro, aunque conteste en prosa en vez de usar la herramienta.
 *
 * <p>No se ejecuta lo que diga el modelo: se pasa la <b>frase canónica</b> de la acción entendida a
 * los mismos reconocedores de siempre, que deciden los detalles. Lo que tiene consecuencias
 * (llamar, escribir, ajustes, abrir apps con destino libre) sigue pasando por el LLM y el controlador.</p>
 */
public final class UnderstoodAction {
    /** Acciones que se pueden hacer directamente: solo lectura o fáciles de deshacer. */
    static final Set<String> DIRECT = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            ActionMeaning.Ids.SCREEN_READ, ActionMeaning.Ids.MEDIA, ActionMeaning.Ids.PLAY_LIKED)));

    private UnderstoodAction() { }

    /** La frase canónica que ejecutar, o null si no hay nada entendido con seguridad que sea directo. */
    public static String directPhrase(ActionMeaning.Match match) {
        if (match == null || match.canonical == null || !DIRECT.contains(match.command)) return null;
        return match.canonical;
    }
}
