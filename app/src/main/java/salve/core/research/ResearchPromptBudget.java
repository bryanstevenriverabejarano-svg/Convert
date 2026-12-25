package salve.core.research;

/** The research protocol has its own tested bound, independent of the model's context. */
final class ResearchPromptBudget {
    static final int MIN = 2000;
    static final int MAX = 10500;

    static int cap(int available) {
        return Math.max(0, Math.min(MAX, available));
    }

    static boolean usable(int available) {
        return cap(available) >= MIN;
    }

    private ResearchPromptBudget() {}
}
