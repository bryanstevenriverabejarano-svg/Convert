package salve.core.voice;

import android.content.Context;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

/** APK-local model; never download at runtime or activate a microphone. */
public final class SileroSpeechPresence {
    private SileroSpeechPresence(){}
    public static SpeechPresenceGate.Result assess(Context context,byte[] wav,BooleanSupplier cancelled){
        return SpeechPresenceGate.evaluate(wav,()->{
            byte[] model=new byte[SileroOnnxVad.MODEL_BYTES];
            try(InputStream asset=context.getAssets().open(SileroOnnxVad.ASSET)){
                int offset=0;
                while(offset<model.length){int n=asset.read(model,offset,model.length-offset);if(n<=0)throw new java.io.IOException("VAD asset truncated");offset+=n;}
                if(asset.read()!=-1)throw new java.io.IOException("VAD asset length");
            }
            return SileroOnnxVad.open(model);
        },cancelled);
    }
}