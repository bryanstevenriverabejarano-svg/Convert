package salve.core;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.EmbeddingEngine;
import com.google.ai.edge.litertlm.EmbeddingEngineConfig;
import com.google.ai.edge.litertlm.EmbeddingOptions;
import com.google.ai.edge.litertlm.InputData;
import salve.core.evaluation.EmbeddingRetrievalBenchmark;
import java.io.*;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/** Private, separate native diagnostic process. No real memories, downloads, or model replacement. */
public final class EmbeddingProbeService extends Service {
    private static final int RUN=1, RESULT=2, RUN_NPU=3;
    private static final String MODEL="embeddinggemma-2-text-270m.litertlm";
    private static final long MODEL_BYTES=164626432L;
    private static final String MODEL_SHA="2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb";
    private final AtomicBoolean running=new AtomicBoolean(), cancelled=new AtomicBoolean();
    private final HandlerThread worker=new HandlerThread("salve-embedding-probe");
    private Handler workerHandler;
    private Messenger inbox;
    @Override public void onCreate(){
        super.onCreate();worker.start();workerHandler=new Handler(worker.getLooper());
        inbox=new Messenger(new Handler(Looper.getMainLooper(),message->{
            Messenger reply=message.replyTo;
            if((message.what==RUN||message.what==RUN_NPU)&&reply!=null&&running.compareAndSet(false,true)){
                final boolean npu=message.what==RUN_NPU;
                workerHandler.post(()->{
                    String result;
                    try{result=probe(npu);}
                    catch(InterruptedException stopped){result="EmbeddingGemma 2: ensayo detenido por recursos o cancelacion.";}
                    catch(Exception | LinkageError unavailable){android.util.Log.w("Salve/EmbeddingProbe", "Private diagnostic failed",unavailable);result="EmbeddingGemma 2: ensayo no completado; motor o artefacto no disponible.";}
                    finally{running.set(false);}
                    Message response=Message.obtain(null,RESULT);Bundle b=new Bundle();b.putString("result",result);response.setData(b);
                    try{reply.send(response);}catch(RemoteException gone){ }
                });
            }
            return true;
        }));
    }
    @Override public IBinder onBind(Intent intent){return inbox.getBinder();}
    @Override public boolean onUnbind(Intent intent){cancelled.set(true);return false;}
    @Override public void onDestroy(){cancelled.set(true);worker.quitSafely();super.onDestroy();}
    private boolean stop(){return cancelled.get()||!ContextContinuityDesk.resourcesReady(this);}
    private void guard()throws InterruptedException{if(stop())throw new InterruptedException();}
    private boolean verified(File file,long size,String sha)throws Exception{
        if(!file.isFile()||file.length()!=size)return false;
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream input=new FileInputStream(file)){
            byte[] buffer=new byte[64*1024];int chunks=0,n;
            while((n=input.read(buffer))>=0){if((chunks++&63)==0)guard();digest.update(buffer,0,n);}
        }
        StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        return sha.contentEquals(hash);
    }
    private String probe(boolean npu)throws Exception{
        guard();File root=new File(getNoBackupFilesDir(),"embedding-probe");
        File model=new File(root,npu?EmbeddingNpuArtifacts.MODEL:MODEL);
        if(!verified(model,npu?EmbeddingNpuArtifacts.MODEL_BYTES:MODEL_BYTES,npu?EmbeddingNpuArtifacts.MODEL_SHA:MODEL_SHA))
            return "EmbeddingGemma 2: falta el artefacto oficial 270M verificado para este backend.";
        final Backend backend; final String previousAdsp=npu?android.system.Os.getenv("ADSP_LIBRARY_PATH"):null;
        if(npu){
            if(Build.VERSION.SDK_INT<31||!EmbeddingNpuArtifacts.supportsSoc(Build.SOC_MODEL))
                return "Ensayo Qualcomm solo compatible con el SM8650 verificado.";
            File libs=new File(root,EmbeddingNpuArtifacts.DIRECTORY);
            for(EmbeddingNpuArtifacts.Artifact a:EmbeddingNpuArtifacts.FILES){
                if(!verified(new File(libs,a.name),a.bytes,a.sha))return "Falta biblioteca o aviso Qualcomm verificado: "+a.name;
            }
            // Process-local DSP search path. Never modifies system settings, other app processes, or the main Salve engine.
            android.system.Os.setenv("ADSP_LIBRARY_PATH",libs.getAbsolutePath(),true);
            backend=new Backend.NPU(libs.getAbsolutePath());
            android.util.Log.i("Salve/EmbeddingProbe","Starting private 270M Qualcomm NPU diagnostic; no fallback.");
        }else backend=new Backend.CPU(2,null);
        try { guard();long ram=Debug.getPss(),start=SystemClock.elapsedRealtime();
        EmbeddingEngine engine=new EmbeddingEngine(new EmbeddingEngineConfig(model.getAbsolutePath(),backend,null,null,null,null,256));
        try{
            engine.initialize();long init=SystemClock.elapsedRealtime()-start,loadedPss=Debug.getPss();guard();
            EmbeddingOptions options=new EmbeddingOptions(Boolean.TRUE,null,768);
            EmbeddingRetrievalBenchmark.Report result=EmbeddingRetrievalBenchmark.run(new EmbeddingRetrievalBenchmark.Encoder(){
                private float[] vector(String text)throws InterruptedException{
                    guard();float[] v=engine.computeEmbedding(Collections.singletonList(new InputData.Text(text)),options).getEmbedding();
                    if (v.length!=768)throw new IllegalStateException("Unexpected dimension");
                    for(float x:v)if(!Float.isFinite(x))throw new IllegalStateException("Nonfinite vector");
                    return v;
                }
                public float[] query(String text)throws InterruptedException{return vector("task: search result | query: "+text.trim());}
                public float[] passage(String text)throws InterruptedException{return vector("title: none | text: "+text.trim());}
            },this::stop);
            long endPss=Debug.getPss();
            return "EmbeddingGemma 2 270M "+(npu?"Qualcomm NPU solicitada (ejecucion pendiente de evidencia nativa)":"CPU")+" (768 dimensiones): "+result.summary()+"\nCarga ms: "+init+"; PSS kB antes/cargado/final: "+ram+"/"+loadedPss+"/"+endPss+".\n"+String.join("\n",result.rows);
        }finally{if(engine.isInitialized())engine.close();}
        }finally{if(npu){if(previousAdsp==null)android.system.Os.unsetenv("ADSP_LIBRARY_PATH");else android.system.Os.setenv("ADSP_LIBRARY_PATH",previousAdsp,true);}}
    }
}
