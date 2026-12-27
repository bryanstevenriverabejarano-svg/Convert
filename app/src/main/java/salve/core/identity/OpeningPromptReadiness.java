package salve.core.identity;

/** Explains only whether prompt-only grace can be set up, never identity or private access. */
public enum OpeningPromptReadiness {
    READY("Android permite solicitar la confirmación."),
    LOCK_OBSERVER_UNAVAILABLE("No se pudo registrar la cancelación automática al bloquear el dispositivo."),
    ANDROID_UNSUPPORTED("Esta versión de Android no admite la prueba local requerida."),
    BOOT_MARKER_UNAVAILABLE("Android no permite comprobar la continuidad desde su último reinicio."),
    DEVICE_NOT_READY("El dispositivo debe estar desbloqueado y protegido por una credencial de Android."),
    AUTHENTICATION_UNAVAILABLE("Android no ofrece una confirmación fuerte compatible en este momento.");

    private final String explanation;
    OpeningPromptReadiness(String explanation) { this.explanation = explanation; }
    public String explanation() { return explanation; }
    public boolean canChooseDuration() { return this == READY; }

    /** The order matches the original fail-closed checks. No value can waive a failed guard. */
    public static OpeningPromptReadiness evaluate(boolean lockObserver, boolean androidSupported,
                                                  boolean bootMarker, boolean deviceReady, boolean authentication) {
        if (!lockObserver) return LOCK_OBSERVER_UNAVAILABLE;
        if (!androidSupported) return ANDROID_UNSUPPORTED;
        if (!bootMarker) return BOOT_MARKER_UNAVAILABLE;
        if (!deviceReady) return DEVICE_NOT_READY;
        if (!authentication) return AUTHENTICATION_UNAVAILABLE;
        return READY;
    }
}
