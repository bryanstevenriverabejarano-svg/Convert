package salve.presentation.ui;

/** A finished persisted download gets replayed on startup. Only present completion
 * toasts/banners for work observed running in this view; errors and active work remain visible. */
public final class DownloadBannerVisibility {
    public enum State { IDLE, RUNNING, SUCCESS, ERROR }
    private boolean observedRunning;
    public boolean shouldShow(State state) {
        if (state == State.RUNNING) {
            observedRunning = true;
            return true;
        }
        boolean fresh = observedRunning;
        observedRunning = false;
        return state == State.ERROR || (state == State.SUCCESS && fresh);
    }
}
