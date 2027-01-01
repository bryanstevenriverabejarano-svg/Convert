package salve.core;

import java.util.function.BooleanSupplier;

/**
 * Bounded, worker-side admission after releasing only reusable resources owned by Salve.
 * The admission predicate must read current system resources, never estimate potential reclaimed bytes.
 * Callbacks cannot grant permissions or bypass the caller's existing resource/temperature checks.
 */
public final class OwnedCacheAdmission {
    private OwnedCacheAdmission() {}

    public static boolean admit(BooleanSupplier resourcesCurrent, BooleanSupplier measuredFits,
                                Runnable... ownedReclaim) {
        if (resourcesCurrent == null || measuredFits == null || ownedReclaim == null
                || ownedReclaim.length > 2) throw new IllegalArgumentException("Invalid reclaim budget");
        try {
            if (!resourcesCurrent.getAsBoolean()) return false;
            if (measuredFits.getAsBoolean()) return resourcesCurrent.getAsBoolean();
            for (Runnable action : ownedReclaim) {
                if (action == null || !resourcesCurrent.getAsBoolean()) return false;
                action.run();
                if (!resourcesCurrent.getAsBoolean()) return false;
                if (measuredFits.getAsBoolean()) return resourcesCurrent.getAsBoolean();
            }
            return false;
        } catch (RuntimeException | LinkageError unavailable) {
            // Failed cache cleanup is not an admission receipt.
            return false;
        }
    }
}
