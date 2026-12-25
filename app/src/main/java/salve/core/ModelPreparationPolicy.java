package salve.core;

import java.io.File;
import java.util.Objects;

/**
 * Scheduling and reuse decisions only. No download, inference, or permissions.
 * A cached file that has not passed verification is never enough to reuse a runtime.
 */
public final class ModelPreparationPolicy {
    private ModelPreparationPolicy() {}
    public static final String TAG_PREFIX = "salve:model-prepare:";

    public static String tag(String modelId) {
        if (modelId == null || modelId.trim().isEmpty()) throw new IllegalArgumentException("Empty model id");
        return TAG_PREFIX + modelId;
    }

    /** Ignore only duplicate requests for the exact target which are still live. */
    public static boolean pendingFor(String modelId, Iterable<String> tags, boolean finished) {
        if (finished || tags == null) return false;
        String expected = tag(modelId);
        for (String value : tags) if (expected.equals(value)) return true;
        return false;
    }

    /**
     * WorkManager APPEND can merge output of the parent into the child's input. The
     * scheduling tag belongs to this work request, so it is authoritative even when
     * the previous model's output used the legacy optional_model_id key.
     */
    public static String targetForWork(Iterable<String> tags, String requestId,
                                       String legacyId, String defaultId) {
        String tagged = null;
        if (tags != null) for (String value : tags) {
            if (value == null || !value.startsWith(TAG_PREFIX)) continue;
            String id = value.substring(TAG_PREFIX.length());
            if (id.trim().isEmpty() || (tagged != null && !tagged.equals(id)))
                throw new IllegalArgumentException("Invalid or conflicting model preparation tags");
            tagged = id;
        }
        if (tagged != null) {
            if (requestId != null && !requestId.isEmpty() && !tagged.equals(requestId))
                throw new IllegalArgumentException("Model request does not match scheduling tag");
            return tagged;
        }
        if (requestId != null && !requestId.trim().isEmpty()) return requestId;
        if (legacyId != null && !legacyId.trim().isEmpty()) return legacyId;
        if (defaultId == null || defaultId.trim().isEmpty()) throw new IllegalArgumentException("Empty default model");
        return defaultId;
    }

    /** The transfer already checked SHA-256; only its exact pinned target can report ready. */
    public static boolean matchesCompletedArtifact(String requestedId, String completedId,
                                                   String expectedFilename, long expectedBytes, File file) {
        return requestedId != null && requestedId.equals(completedId)
                && file != null && file.isFile() && expectedFilename != null
                && expectedFilename.equals(file.getName()) && expectedBytes > 0
                && file.length() == expectedBytes;
    }

    /** A stable, per-process witness of the artifact that was actually loaded. */
    public static final class Artifact {
        public final String path;
        public final long size, modified;
        Artifact(String path, long size, long modified) {
            this.path = path; this.size = size; this.modified = modified;
        }
        public static Artifact capture(String path) {
            if (path == null || path.isEmpty()) return null;
            try {
                File file = new File(path);
                long size = file.length(), modified = file.lastModified();
                return file.isFile() && size > 0 && modified > 0 ? new Artifact(path, size, modified) : null;
            } catch (SecurityException unavailable) { return null; }
        }
        boolean matches(Artifact current) {
            return current != null && size > 0 && modified > 0
                    && size == current.size && modified == current.modified
                    && path != null && path.equals(current.path);
        }
    }

    /**
     * Caller MUST have already validated the requested file against the pinned
     * checksum and acquired the same monitor used by local inference/activation.
     */
    public static boolean canReuse(String requestedPath, String selectedPath, String activePath,
                                   String verifiedPath, boolean textVerified, boolean nativeReady,
                                   boolean localRoute, boolean activationInProgress, boolean cancelled,
                                   String selectedVisionPath, boolean requestedVision,
                                   Artifact loaded, Artifact current) {
        return requestedPath != null && !requestedPath.isEmpty()
                && requestedPath.equals(selectedPath) && requestedPath.equals(activePath)
                && requestedPath.equals(verifiedPath) && textVerified && nativeReady && localRoute
                && !activationInProgress && !cancelled
                && Objects.equals(selectedVisionPath, requestedVision ? requestedPath : null)
                && loaded != null && requestedPath.equals(loaded.path) && loaded.matches(current);
    }

    /** Retry only a temporary foreground-service admission denial, at most twice. */
    public static boolean retryForegroundDenial(Throwable error, int attempt) {
        if (attempt < 0 || attempt >= 2) return false;
        for (int depth = 0; error != null && depth < 6; depth++, error = error.getCause()) {
            String name = error.getClass().getName();
            String message = error.getMessage();
            if ("android.app.ForegroundServiceStartNotAllowedException".equals(name)
                    || message != null && message.startsWith("startForegroundService() not allowed")) return true;
        }
        return false;
    }
}
