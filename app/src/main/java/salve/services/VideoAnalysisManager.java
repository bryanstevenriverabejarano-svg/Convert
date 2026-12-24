package salve.services;

import android.content.Context;
import android.graphics.Bitmap;
import androidx.lifecycle.LifecycleOwner;
import java.util.Collections;
import java.util.List;

/**
 * Compatibility boundary for the suspended continuous camera path.
 * Explicit still-photo analysis has its own consent flow. Camera observations
 * never enroll or authenticate anyone, and cannot start continuous capture.
 */
public final class VideoAnalysisManager {
    public enum Mode { NORMAL, VERIFY, ENROLL }
    private static final VideoAnalysisManager INSTANCE = new VideoAnalysisManager();
    private VideoAnalysisManager() {}
    public static VideoAnalysisManager getInstance() { return INSTANCE; }

    /** Continuous analysis is not enabled. No camera, lifecycle or executor is acquired. */
    public void startAnalysis(Context context, LifecycleOwner lifecycleOwner) {
        // Deliberately inert until an independently reviewed, explicit opt-in flow exists.
    }
    /** Legacy mode names do not change permissions, identity or camera state. */
    public void setMode(Mode mode) { }
    public List<Bitmap> getRecentFrames() { return Collections.emptyList(); }
    public void clearBuffer() { }
}
