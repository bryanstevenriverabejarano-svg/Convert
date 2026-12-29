package salve.core;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;

/** JNI embedding handle, deliberately used only by the private diagnostic service. */
final class GgufEmbeddingProbe implements AutoCloseable {
    private long handle;
    static { System.loadLibrary("salve_llama"); }
    GgufEmbeddingProbe(String path,String dspDir,boolean profile,BooleanSupplier stop){
        handle=open(path.getBytes(StandardCharsets.UTF_8),dspDir.getBytes(StandardCharsets.UTF_8),profile,stop);
        if(handle==0)throw new IllegalStateException("No embedding model");
    }
    synchronized float[] vector(String text,BooleanSupplier stop){
        if(handle==0)throw new IllegalStateException("Closed embedding handle");
        return embed(handle,text.getBytes(StandardCharsets.UTF_8),stop);
    }
    synchronized void audioProjection(String path,BooleanSupplier stop){if(handle==0)throw new IllegalStateException("Closed embedding handle");openAudioProjection(handle,path.getBytes(StandardCharsets.UTF_8),stop);}
    synchronized long[] audio(byte[] wav,BooleanSupplier stop){if(handle==0)throw new IllegalStateException("Closed embedding handle");return projectAudio(handle,wav,stop);}
    private static native void openAudioProjection(long handle,byte[] path,BooleanSupplier stop);
    private static native long[] projectAudio(long handle,byte[] wav,BooleanSupplier stop);
    static long evidenceBatches(){return batches();}
    @Override public synchronized void close(){if(handle!=0){long h=handle;handle=0;close(h);}}
    private static native long open(byte[] path,byte[] dspDir,boolean profile,BooleanSupplier stop);
    private static native float[] embed(long handle,byte[] text,BooleanSupplier stop);
    private static native long batches();
    private static native void close(long handle);
}
