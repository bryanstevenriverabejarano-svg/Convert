package salve.core.voice;

/** The native synthesis process must never start the main application's stateful runtimes. */
public final class NeuralTtsProcess {
    private NeuralTtsProcess() { }
    /** Only this exact component process may be restarted after native timeout. */
    public static boolean isNeural(String packageName,String processName) {
        return packageName!=null && !packageName.isEmpty() && (packageName+":neural_tts").equals(processName);
    }
    public static boolean isMain(String packageName, String processName) {
        return packageName != null && !packageName.isEmpty() && packageName.equals(processName);
    }
}
