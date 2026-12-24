package salve.core;

/**
 * Protección para el contexto ampliado. Android puede cerrar la app de golpe si al cargar el motor
 * con mucho contexto se queda sin memoria, y eso no deja ninguna excepción que capturar. Por eso,
 * se apunta el intento al cargar con más de 4.096 tokens y mientras piensa la primera respuesta (no mientras
 * espera). Si en la
 * siguiente carga el intento sigue apuntado, la app murió a mitad: se baja un escalón y se recuerda.
 * Lógica pura sobre un pequeño almacén (SharedPreferences en la app, un mapa en las pruebas).
 */
public final class LiteRtContextGuard {
    public interface Store {
        int get(String key);
        void put(String key, int value); // 0 = borrar
    }

    static final String TRYING = "litert_ctx_trying", CAP = "litert_ctx_cap", INSTALL = "litert_ctx_install";

    private final Store store;

    public LiteRtContextGuard(Store store) { this.store = store; }

    /**
     * Contexto a usar de verdad: el pedido, sin pasar del tope aprendido. Si la carga anterior quedó a
     * medias con N tokens, el tope pasa a ser el escalón inferior a N.
     */
    public int admit(int requested) {
        if(!supported(requested))throw new IllegalArgumentException("Contexto LiteRT no admitido");
        int crashed = store.get(TRYING);int savedCap=store.get(CAP);
        if((crashed!=0&&!supported(crashed))||(savedCap!=0&&!supported(savedCap)))throw new IllegalStateException("Registro de contexto inválido");
        if (crashed > ModelMemoryPolicy.LITERT_STANDARD) {
            int cap = below(crashed);
            int old = store.get(CAP);
            store.put(CAP, old == 0 ? cap : Math.min(old, cap));
            store.put(TRYING, 0);
        }
        int cap = store.get(CAP);
        return cap == 0 ? requested : Math.min(requested, cap);
    }

    /** Llamar justo antes de cargar el motor con {@code tokens}. */
    public void loading(int tokens) {
        if(!supported(tokens))throw new IllegalArgumentException("Contexto LiteRT no admitido");
        store.put(TRYING, tokens > ModelMemoryPolicy.LITERT_STANDARD ? tokens : 0);
    }

    /** La primera respuesta con este contexto terminó (o la carga dio un error normal): nada que recordar. */
    public void loaded() { store.put(TRYING, 0); }

    /** Tope aprendido (0 = ninguno). */
    public int cap() { return store.get(CAP); }

    /**
     * Una instalación o actualización nueva olvida el tope y el intento pendiente: el código del
     * modelo puede haber cambiado, y actualizar la app mata el proceso igual que un cierre por memoria.
     */
    public void newInstall(int stamp) {
        if (stamp <= 0 || store.get(INSTALL) == stamp) return;
        int cap=store.get(CAP),trying=store.get(TRYING);
        if((cap!=0&&!supported(cap))||(trying!=0&&!supported(trying)))return;
        reset();
        store.put(INSTALL, stamp);
    }

    /** Bryan puede volver a probar el máximo (p. ej. tras liberar RAM o cambiar de móvil). */
    public void reset() { store.put(CAP, 0); store.put(TRYING, 0); }

    static int below(int tokens) {
        int[] tiers = {ModelMemoryPolicy.LITERT_16K, ModelMemoryPolicy.LITERT_8K, ModelMemoryPolicy.LITERT_LONG,
                ModelMemoryPolicy.LITERT_6K, ModelMemoryPolicy.LITERT_5K, ModelMemoryPolicy.LITERT_STANDARD};
        for (int t : tiers) if (t < tokens) return t;
        return ModelMemoryPolicy.LITERT_STANDARD;
    }

    /**
     * Caracteres de prompt de conversación según el contexto realmente cargado. Con 4.096 se mantiene
     * el tope de siempre; con más, crece por escalones dejando sitio a pensar y responder (unos 3,5
     * caracteres por token en español): 5.120 → 11.500, 6.144 → 12.500, 7.000 → 14.000, 8.192 → 16.000.
     */
    private static boolean supported(int tokens){return tokens==ModelMemoryPolicy.LITERT_STANDARD||tokens==ModelMemoryPolicy.LITERT_5K||tokens==ModelMemoryPolicy.LITERT_6K||tokens==ModelMemoryPolicy.LITERT_LONG||tokens==ModelMemoryPolicy.LITERT_8K||tokens==ModelMemoryPolicy.LITERT_16K;}
    public static int promptBudget(int loadedTokens) {
        if(!supported(loadedTokens))return 0;
        if (loadedTokens >= ModelMemoryPolicy.LITERT_16K) return 22000;
        if (loadedTokens >= ModelMemoryPolicy.LITERT_8K) return 16000;
        if (loadedTokens >= ModelMemoryPolicy.LITERT_LONG) return 14000;
        if (loadedTokens >= ModelMemoryPolicy.LITERT_6K) return 12500;
        if (loadedTokens >= ModelMemoryPolicy.LITERT_5K) return 11500;
        return 10500;
    }
}
