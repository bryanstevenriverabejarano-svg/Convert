package salve.core.voice;

/** The native synthesis process must never start the main application's stateful runtimes. */
public final class NeuralTtsProcess {
    private NeuralTtsProcess() { }
    public static boolean isMain(String packageName, String processName) {
        return packageName != null && !packageName.isEmpty() && packageName.equals(processName);
    }
}
