package salve.core.conversation;

/** Single bounded review decision. A passing check is not translation verification. */
public final class TranslationQualityReview {
    public enum Reason { NONE, SOURCE_ECHO, SCRIPT_MIX }
    public static final String SCRIPT_RETRY_CONTEXT=" | CONTROL_TRANSLATION_SCRIPT_MIX";
    private TranslationQualityReview() {}
    public static Reason reason(TranslationRequest request,String draft) {
        if(LiteralTranslationEchoGuard.likelySourceEcho(request,draft)) return Reason.SOURCE_ECHO;
        if(TranslationScriptGuard.observe(request,draft).needsReview())return Reason.SCRIPT_MIX;
        return Reason.NONE;
    }
    public static String retryContext(Reason reason) {
        if(reason==Reason.SOURCE_ECHO)return LiteralTranslationEchoGuard.RETRY_CONTEXT;
        if(reason==Reason.SCRIPT_MIX)return SCRIPT_RETRY_CONTEXT;
        return "";
    }
    public static boolean resolves(TranslationRequest request,String initial,String candidate,Reason reason){
        if(reason==Reason.NONE||candidate==null||candidate.trim().isEmpty())return false;
        if(reason(request,candidate)!=Reason.NONE)return false;
        if(reason==Reason.SCRIPT_MIX)return TranslationScriptGuard.resolvesScriptIssue(request,initial,candidate);
        return reason(request,initial)==Reason.SOURCE_ECHO;
    }
}
