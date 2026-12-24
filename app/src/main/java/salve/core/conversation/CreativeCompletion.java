package salve.core.conversation;
import salve.core.ModelResult;
/** Multipart text is only complete if every required part was delivered. */
public final class CreativeCompletion {
    private CreativeCompletion() {}
    public static ModelResult finish(String text,int completed,int expected,boolean current,ModelResult last,long latency) {
        if (completed == 0 && last != null && !last.isSuccess()) return last;
        ModelResult result = completed == expected && expected > 0 && current
                ? ModelResult.success(text,latency)
                : ModelResult.partial(text,"Partes completadas: "+completed+"/"+expected,latency);
        return last == null || last.getProvider() == null ? result : result.withProvider(last.getProvider());
    }
}
