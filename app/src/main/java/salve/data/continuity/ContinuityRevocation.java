package salve.data.continuity;

/** Pure fail-closed aggregation for independent revocation steps; no retry or storage. */
final class ContinuityRevocation {
    interface Step { boolean run() throws Exception; }
    private ContinuityRevocation() {}
    static boolean attempt(Step... steps) {
        boolean complete = true;
        for (Step step : steps) {
            try { if (!step.run()) complete = false; }
            catch (Exception failure) { complete = false; }
        }
        return complete;
    }
}
