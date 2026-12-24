package salve.core;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.function.Consumer;

/** Legacy vision cannot authenticate an owner. Android's system verification is the only authority. */
public final class ReconocimientoFacial {
    public ReconocimientoFacial(Context context) { }
    public void verificarRostro(Bitmap image, Consumer<Boolean> result) {
        if (result != null) result.accept(false);
    }
}
