package salve.sketch;

import java.util.List;

/** A negative visual verdict is evidence against saving or selecting that particular candidate. */
public final class ReferenceQualityGate {
    private ReferenceQualityGate() { }

    public static boolean rejects(SketchTalk.Look look) {
        return look != null && look.verdict == SketchTalk.Verdict.NO;
    }

    /** First candidate not explicitly rejected, or -1. Unknown never proves visual fidelity. */
    public static int firstNonRejected(List<SketchTalk.Look> examined) {
        if (examined == null) return -1;
        for (int i = 0; i < examined.size(); i++)
            if (!rejects(examined.get(i))) return i;
        return -1;
    }

    /** A search request must not silently become a stock icon when every reference fails. */
    public static boolean permitsIconFallback(boolean explicitReferences) {
        return !explicitReferences;
    }
}
