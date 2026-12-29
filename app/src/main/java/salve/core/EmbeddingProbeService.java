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
    private static final int RUN=1, RESULT=2;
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
            if(message.what==RUN&&reply!=null&&running.compareAndSet(false,true)){
                workerHandler.post(()->{
                    String result;
                    try{result=probe();}
                    catch(InterruptedException stopped){result="EmbeddingGemma 2: ensayo detenido por recursos o cancelacion.";}
                    catch(Exception | LinkageError unavailable){result="EmbeddingGemma 2: ensayo no completado; motor o artefacto no disponible.";}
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
    private String probe()throws Exception{
        guard();File model=new File(getNoBackupFilesDir(),"embedding-probe/"+MODEL);
        if(!model.isFile()||model.length()!=MODEL_BYTES)return "EmbeddingGemma 2: falta el archivo oficial 270M CPU verificado.";
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream input=new FileInputStream(model)){
            byte[] buffer=new byte[64*1024];int chunks=0,n;
            while((n=input.read(buffer))>=0){if((chunks++&63)==0)guard();digest.update(buffer,0,n);}
        }
        StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        if(!MODEL_SHA.contentEquals(hash))return "EmbeddingGemma 2: archivo no coincide con su SHA256 oficial.";
        guard();long ram=Debug.getPss(),start=SystemClock.elapsedRealtime();
        EmbeddingEngine engine=new EmbeddingEngine(new EmbeddingEngineConfig(model.getAbsolutePath(),new Backend.CPU(2,null),null,null,null,null,256));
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
            return "EmbeddingGemma 2 270M CPU (768 dimensiones): "+result.summary()+"\nCarga ms: "+init+"; PSS kB antes/cargado/final: "+ram+"/"+loadedPss+"/"+endPss+".\n"+String.join("\n",result.rows);
        }finally{if(engine.isInitialized())engine.close();}
    }
}
