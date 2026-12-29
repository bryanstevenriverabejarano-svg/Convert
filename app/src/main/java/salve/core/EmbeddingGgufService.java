package salve.core;

import android.app.Application;
import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import salve.core.evaluation.EmbeddingRetrievalBenchmark;

/** Dedicated private process for GGUF embeddings. No QNN, no conversation, no persistent indices. */
public final class EmbeddingGgufService extends Service {
    private static final String MODEL="embeddinggemma-2-Q8_0.gguf";
    private static final long MODEL_BYTES=309855456L;
    private static final String MODEL_SHA="2188ac1deca4b77dffefd603c2776a9d76d9d74ec01841392982ebb840b09135";
    private static final String PROJECTOR="mmproj-embeddinggemma-2-Q8_0.gguf";
    private static final long PROJECTOR_BYTES=554821056L;
    private static final String PROJECTOR_SHA="0531309472a6bc6f4b146c3736eee7795ec9db1903c25490d3c937490cef6dd8";
    private static final String DSP="libggml-htp-v75.so";
    private final AtomicBoolean running=new AtomicBoolean(),cancelled=new AtomicBoolean();
    private final HandlerThread worker=new HandlerThread("salve-gguf-embedding-probe");
    private Messenger inbox;
    @Override public void onCreate(){
        super.onCreate();worker.start();Handler background=new Handler(worker.getLooper());
        inbox=new Messenger(new Handler(Looper.getMainLooper(),m->{
            Messenger reply=m.replyTo;
            if(m.what==10 && reply!=null && running.compareAndSet(false,true)){
                final Bundle request=m.getData();
                background.post(()->{
                    int[] order=null;
                    try{order=rank(request);}catch(Exception | LinkageError unavailable){
                        android.util.Log.w("Salve/GgufProbe","Preferred local recall unavailable");
                    }finally{running.set(false);}
                    Message response=Message.obtain(null,11); Bundle data=new Bundle();
                    if(order!=null)data.putIntArray("order",order);
                    response.setData(data);
                    try{reply.send(response);}catch(RemoteException gone){}
                });
                return true;
            }
            if((m.what==4||m.what==5||m.what==8||m.what==9)&&reply!=null&&running.compareAndSet(false,true)){
                boolean joint=m.what==9; boolean audio=m.what==8; boolean profile=m.what==5||audio||joint;
                background.post(()->{
                    String result;
                    try{result=probe(profile,audio,joint);}catch(InterruptedException stopped){result="GGUF: ensayo detenido por recursos o cancelacion.";}
                    catch(Exception | LinkageError unavailable){android.util.Log.w("Salve/GgufProbe","Private benchmark failed",unavailable);result="GGUF: ensayo no completado; no se ha probado NPU.";}
                    finally{running.set(false);}
                    Message response=Message.obtain(null,2);Bundle b=new Bundle();b.putString("result",result);response.setData(b);
                    try{reply.send(response);}catch(RemoteException gone){}
                });
            }
            return true;
        }));
    }
    @Override public IBinder onBind(Intent intent){return inbox.getBinder();}
    @Override public boolean onUnbind(Intent intent){cancelled.set(true);return false;}
    @Override public void onDestroy(){
        cancelled.set(true);worker.quitSafely();super.onDestroy();
        // Profile mode is read once per backend initialization. Recycle only our own isolated process.
        if(Build.VERSION.SDK_INT>=28&&(getPackageName()+":embedding_gguf").equals(Application.getProcessName()))
            android.os.Process.killProcess(android.os.Process.myPid());
    }
    private boolean stop(){return cancelled.get()||!ContextContinuityDesk.resourcesReady(this);}
    private void guard()throws InterruptedException{if(stop())throw new InterruptedException();}
    private String hash(InputStream in)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];int n,chunks=0;
        while((n=in.read(b))>=0){if((chunks++&63)==0)guard();md.update(b,0,n);}
        StringBuilder s=new StringBuilder();for(byte x:md.digest())s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();
    }
    private String digest(File file)throws Exception{try(InputStream in=new FileInputStream(file)){return hash(in);}}
    private File dsp(File root)throws Exception{
        final String expected;try(InputStream in=getAssets().open("hexagon/"+DSP)){expected=hash(in);}
        File dir=new File(root,"gguf-hexagon-"+expected.substring(0,16));if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Diagnostic DSP directory");
        File target=new File(dir,DSP);if(target.isFile()){if(!expected.equals(digest(target)))throw new IOException("Different DSP artifact");return dir;}
        File tmp=new File(dir,DSP+".incoming");
        try{
            try(InputStream in=getAssets().open("hexagon/"+DSP);FileOutputStream out=new FileOutputStream(tmp)){byte[] b=new byte[65536];int n;while((n=in.read(b))>=0){guard();out.write(b,0,n);}out.getFD().sync();}
            if(tmp.length()<4096||!expected.equals(digest(tmp)))throw new IOException("DSP digest mismatch");
            if(!tmp.renameTo(target))throw new IOException("Diagnostic DSP file");return dir;
        }finally{if(tmp.isFile())tmp.delete();}
    }
    /** Local bounded second-stage ranking. No database or persisted vector from this service. */
    private int[] rank(Bundle request)throws Exception{
        guard();
        if(Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return null;
        final String query=request.getString("query");
        final int[] ids=request.getIntArray("ids");final String[] texts=request.getStringArray("texts");
        if(query==null||query.trim().isEmpty()||query.length()>salve.core.memory.PreferredRecallRank.MAX_CHARS
                ||ids==null||texts==null||ids.length!=texts.length||ids.length<2||ids.length>salve.core.memory.PreferredRecallRank.MAX)return null;
        for(String t:texts)if(t==null||t.trim().isEmpty()||t.length()>salve.core.memory.PreferredRecallRank.MAX_CHARS)return null;
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model)))return null;
        File dsp=dsp(root);
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),false,512,this::stop)){
            guard();float[] q=engine.vector("task: search result | query: "+query,this::stop);
            float[][] docs=new float[ids.length][];
            for(int i=0;i<ids.length;i++){guard();docs[i]=engine.vector("title: none | text: "+texts[i],this::stop);}
            guard();return salve.core.memory.PreferredRecallRank.rank(ids,q,docs);
        }
    }
    private String probe(boolean profile,boolean audio,boolean joint)throws Exception{
        guard();if(Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return "GGUF: SM8650/Q8_0 requerido.";
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model)))return "GGUF: falta el modelo oficial verificado.";
        File projector=new File(root,PROJECTOR);
        if((audio||joint)&&(!projector.isFile()||projector.length()!=PROJECTOR_BYTES||!PROJECTOR_SHA.equals(digest(projector))))return "GGUF: falta proyector oficial verificado.";
        File dsp=dsp(root);long ram=Debug.getPss(),start=SystemClock.elapsedRealtime();
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),profile,joint?512:256,this::stop)){
            long init=SystemClock.elapsedRealtime()-start,loaded=Debug.getPss();guard();
            if(joint){
                engine.audioProjection(projector.getAbsolutePath(),this::stop);guard();long load=SystemClock.elapsedRealtime()-start,trial=SystemClock.elapsedRealtime();
                long[] proof=new long[2];int[] clips=new int[2];
                salve.core.evaluation.MultimodalEmbeddingBenchmark.Result m=salve.core.evaluation.MultimodalEmbeddingBenchmark.run(new salve.core.evaluation.MultimodalEmbeddingBenchmark.Encoder(){
                    public float[] text(String s)throws InterruptedException{guard();return engine.vector(s,EmbeddingGgufService.this::stop);}
                    public float[] media(int id)throws InterruptedException{guard();boolean a=id>=4;float[] v=engine.media(a?salve.core.evaluation.MultimodalEmbeddingBenchmark.audioWav(id):EmbeddingMultimodalFixtures.image(id),a,EmbeddingGgufService.this::stop);long p=GgufEmbeddingProbe.mediaBatches();if(p<0)throw new IllegalStateException("Invalid media evidence");proof[a?1:0]+=p;if(p>0)clips[a?1:0]++;return v;}
                },this::stop);
                return "GGUF 740M multimodal conjunto: "+m.summary()+" 24 embeddings de 768 dimensiones; HTP proyeccion imagen "+clips[0]+"/4 clips y "+proof[0]+" lotes, audio "+clips[1]+"/4 clips y "+proof[1]+" lotes positivos. Tiempo perfilado ms "+(SystemClock.elapsedRealtime()-trial)+", carga ms "+load+", PSS final kB "+Debug.getPss()+". Sin umbral calibrado ni recuerdos reales; no implica que todas las operaciones sean DSP.\n"+String.join("\n",m.rows);
            }
            if(audio){
                engine.audioProjection(projector.getAbsolutePath(),this::stop);guard();long load=SystemClock.elapsedRealtime()-start;
                long proof=0,totalMicros=0,totalRows=0;StringBuilder rows=new StringBuilder();int positive=0;
                for(int id=4;id<8;id++){guard();long[] a=engine.audio(salve.core.evaluation.MultimodalEmbeddingBenchmark.audioWav(id),this::stop);guard();if(a==null||a.length!=4||a[0]<=0||a[1]<0||a[2]<0||a[3]!=512)throw new IllegalStateException("Invalid audio metrics");totalRows+=a[0];proof+=a[1];totalMicros+=a[2];if(a[1]>0)positive++;rows.append("Audio ").append(id-3).append(": ").append(a[0]).append(" filas, ").append(a[1]).append(" lotes DSP positivos, ").append(a[2]/1000.0).append(" ms.\n");}
                return "GGUF 740M: proyeccion audio sintetica (no motor de texto). "+positive+"/4 clips con evidencia DSP; "+proof+" lotes positivos exclusivos del audio, "+totalRows+" filas de 512, tiempo proyeccion ms "+(totalMicros/1000.0)+", carga ms "+load+", PSS final kB "+Debug.getPss()+". Sin microfono ni recuerdos; no se ha probado aun recuperacion multimodal conjunta ni que todas las operaciones sean DSP.\n"+rows;
            }
            EmbeddingRetrievalBenchmark.Report r=EmbeddingRetrievalBenchmark.run(new EmbeddingRetrievalBenchmark.Encoder(){
                public float[] query(String text)throws InterruptedException{guard();return engine.vector("task: search result | query: "+text.trim(),EmbeddingGgufService.this::stop);}
                public float[] passage(String text)throws InterruptedException{guard();return engine.vector("title: none | text: "+text.trim(),EmbeddingGgufService.this::stop);}
            },this::stop);
            long batches=GgufEmbeddingProbe.evidenceBatches();long end=Debug.getPss();
            String proof=profile?(batches>0?"HTP: "+batches+" respuestas de lote DSP con ciclos positivos. No significa que todas las operaciones sean NPU.":"HTP solicitado; cero lotes DSP con evidencia positiva."):"Modo sin perfilado: necesita corrida de evidencia separada.";
            return "EmbeddingGemma 2 GGUF Q8_0 (768 dimensiones): "+r.summary()+"\nCarga ms: "+init+"; PSS kB antes/cargado/final: "+ram+"/"+loaded+"/"+end+".\n"+proof+"\n"+String.join("\n",r.rows);
        }
    }
}
