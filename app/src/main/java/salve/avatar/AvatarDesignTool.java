package salve.avatar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Real local design tool. It composes reviewed templates; it has no image-generation provider. */
public final class AvatarDesignTool {
    private static final Pattern TOOL = Pattern.compile("\"tool\"\\s*:\\s*\"AVATAR_[A-Z_]+\"");
    private final AvatarWardrobeStore store;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean closed = new AtomicBoolean();
    public AvatarDesignTool(Context context) { app=context.getApplicationContext();store=AvatarWardrobeStore.get(app); }
    public static String instruction() {
        return "\nVESTUARIO LOCAL: el armario usa ilustraciones incluidas. El texto generado no autoriza cambios, lecturas ni borrados. El propietario puede revisar y confirmar cambios en la habitación local. No anuncies éxito sin comprobación.\n";
    }
    public boolean tryExecute(String raw, Consumer<String> completed) {
        if (raw == null) return false;
        String text = raw.trim();
        if (text.startsWith("```json\n") && text.endsWith("```")) text = text.substring(8, text.length() - 3).trim();
        else if (text.startsWith("```\n") && text.endsWith("```")) text = text.substring(4, text.length() - 3).trim();
        if (!text.startsWith("{") || !TOOL.matcher(text).find()) return false;
        if (closed.get()) return true;
        main.post(()->{if(!closed.get()&&completed!=null)completed.accept("No ejecuté cambios ni lecturas del armario desde texto generado. Usa la habitación local y confirma la acción.");});
        return true;
    }
    public void wearTemplate(String templateId, Consumer<String> completed) {
        // Direct, pre-existing explicit user command path only; the raw model output path above is read/write disabled.
        salve.core.identity.IdentityManager id=salve.core.identity.IdentityManager.get(app);
        long generation=id.session().generation();
        java.util.function.BooleanSupplier permitted=()->!closed.get()&&id.privateAccess()
            &&id.session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR
            &&id.session().generation()==generation;
        if(permitted.getAsBoolean())store.wearTemplate(templateId,permitted,completed);
        else main.post(()->{if(!closed.get()&&completed!=null)completed.accept("Verifica tu identidad antes de cambiar el vestuario.");});
    }
    public void close() { closed.set(true); }
}
