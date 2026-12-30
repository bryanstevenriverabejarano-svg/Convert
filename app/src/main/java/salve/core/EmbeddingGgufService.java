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
            if(m.what==12 && reply!=null && running.compareAndSet(false,true)){
                final Bundle request=m.getData();
                background.post(()->{
                    Bundle result=new Bundle();
                    try{result=visualRecall(request);}catch(Exception | LinkageError unavailable){
                        android.util.Log.w("Salve/GgufProbe","Local visual recall unavailable");
                    }finally{running.set(false);}
                    Message response=Message.obtain(null,13);response.setData(result);
                    try{reply.send(response);}catch(RemoteException gone){}
                });
                return true;
            }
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
            if(m.what==15&&reply!=null&&running.compareAndSet(false,true)){
                final String[] actual=m.getData().getStringArray("texts");
                background.post(()->{
                    String result;
                    try{result=audioArchive(actual);}catch(Exception | LinkageError unavailable){
                        android.util.Log.w("Salve/GgufProbe","Audio archive comparison incomplete");
                        result="Prueba de audio de archivo no completada; sin puntuacion.";
                    }finally{running.set(false);}
                    Message response=Message.obtain(null,2);Bundle b=new Bundle();b.putString("result",result);response.setData(b);
                    try{reply.send(response);}catch(RemoteException gone){}
                });return true;
            }
            if((m.what==4||m.what==5||m.what==8||m.what==9||m.what==14||m.what==16)&&reply!=null&&running.compareAndSet(false,true)){
                boolean joint=m.what==9; boolean audio=m.what==8; boolean profile=m.what==5||audio||joint; boolean heldout=m.what==14; boolean compact=m.what==16;
                background.post(()->{
                    String result;
                    try{result=compact?compactIndex():heldout?holdout():probe(profile,audio,joint);}catch(InterruptedException stopped){result="GGUF: ensayo detenido por recursos o cancelacion.";}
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
    /** The only media read is the pre-authorised UUID/revision list of the current same-app dispatch.
     * Each original is decoded at a bounded size, encoded and released; no image or vector is persisted.
     * No camera, microphone, recognition of persons, cloud request or model change. */
    private Bundle visualRecall(Bundle request)throws Exception{
        guard();
        Bundle result=new Bundle();
        String query=request.getString("query");String[] ids=request.getStringArray("ids");
        long[] revisions=request.getLongArray("revisions");
        if(query==null||query.trim().isEmpty()||query.length()>salve.core.visual.VisualSemanticRecall.MAX_QUERY_CHARS
                ||!salve.core.visual.VisualSemanticRecall.validIds(ids)||revisions==null||revisions.length!=ids.length
                ||Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return result;
        for(long revision:revisions)if(revision<1)return result;
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL),projector=new File(root,PROJECTOR);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model))
                ||!projector.isFile()||projector.length()!=PROJECTOR_BYTES||!PROJECTOR_SHA.equals(digest(projector)))return result;
        File visualRoot=new File(getFilesDir(),"visual_memory").getCanonicalFile();
        salve.core.visual.VisualMemoryStore store=new salve.core.visual.VisualMemoryStore(visualRoot);
        File dsp=dsp(root);long start=SystemClock.elapsedRealtime();
        java.util.List<salve.core.visual.VisualSemanticRecall.Hit> hits=new java.util.ArrayList<>();int scanned=0;
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),true,512,this::stop)){
            engine.audioProjection(projector.getAbsolutePath(),this::stop);guard();
            float[] q=engine.vector("task: search result | query: "+query,this::stop);
            salve.core.visual.VisualSemanticRecall.similarity(q,q); // fail closed on invalid vector
            for(int i=0;i<ids.length;i++){
                guard();scanned++;
                try{
                    salve.core.visual.VisualMemoryRecord record=store.read(ids[i]);
                    if(record==null||record.revision!=revisions[i])continue;
                    File image=store.imageFile(ids[i]).getCanonicalFile();
                    if(!visualRoot.equals(image.getParentFile())||!image.isFile()||image.length()<1
                            ||image.length()>salve.core.visual.VisualMemoryStore.MAX_IMAGE_BYTES)continue;
                    byte[] pixels=boundedJpeg(image);guard();
                    if(pixels==null)continue;
                    float[] v=engine.media(pixels,false,this::stop);guard();
                    long proof=GgufEmbeddingProbe.mediaBatches();
                    if(proof<=0)continue; // a CPU-only/invalid result is not Hexagon evidence
                    record=store.read(ids[i]);
                    if(record==null||record.revision!=revisions[i])continue;
                    hits.add(new salve.core.visual.VisualSemanticRecall.Hit(ids[i],(float)salve.core.visual.VisualSemanticRecall.similarity(q,v)));
                }catch(IOException | IllegalArgumentException badEntry){ /* report via incomplete coverage; preserve originals */ }
            }
            guard();
            java.util.List<salve.core.visual.VisualSemanticRecall.Hit> top=salve.core.visual.VisualSemanticRecall.top(hits);
            String[] ordered=new String[top.size()];float[] scores=new float[top.size()];
            for(int i=0;i<top.size();i++){ordered[i]=top.get(i).id;scores[i]=top.get(i).score;}
            result.putStringArray("ids",ordered);result.putFloatArray("scores",scores);
            result.putInt("scanned",scanned);result.putInt("htp",hits.size());
            result.putLong("elapsed",SystemClock.elapsedRealtime()-start);
        }
        return result;
    }
    private static byte[] boundedJpeg(File image)throws IOException{
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;
        android.graphics.BitmapFactory.decodeFile(image.getAbsolutePath(),options);
        if(options.outWidth<1||options.outHeight<1||options.outWidth>1600||options.outHeight>1600)return null;
        int longest=Math.max(options.outWidth,options.outHeight);int sample=1;
        while(longest/sample>512)sample*=2;
        options.inJustDecodeBounds=false;options.inSampleSize=sample;
        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeFile(image.getAbsolutePath(),options);
        if(bitmap==null)return null;
        try(ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,82,out))return null;
            if(out.size()>524288){out.reset();if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,60,out))return null;}
            return out.size()>0&&out.size()<=524288?out.toByteArray():null;
        }finally{bitmap.recycle();}
    }
    /** Local archive documents are passed by the same-app verified owner route; fixture audio only. */
    private String audioArchive(String[] actual)throws Exception{
        guard();if(Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return "Prueba de audio de archivo: SM8650/Q8_0 requerido.";
        if(actual==null||actual.length!=salve.core.evaluation.AudioArchiveRecall.COUNT)return "Prueba de audio de archivo: fuentes incompletas.";
        for(int i=0;i<actual.length;i++)if(!salve.core.evaluation.AudioArchiveRecall.expected(i).equals(actual[i]))return "Prueba de audio de archivo: fuente no coincide.";
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL),projector=new File(root,PROJECTOR);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model))||!projector.isFile()
                ||projector.length()!=PROJECTOR_BYTES||!PROJECTOR_SHA.equals(digest(projector)))return "Prueba de audio de archivo: faltan modelos verificados.";
        File dir=new File(root,"audio-archive-v1").getCanonicalFile();
        final byte[][] fixture=new byte[actual.length][];
        for(int i=0;i<fixture.length;i++){
            guard();File f=new File(dir,salve.core.evaluation.AudioArchiveRecall.filename(i)).getCanonicalFile();
            if(!dir.equals(f.getParentFile())||!f.isFile()||f.length()!=salve.core.evaluation.AudioArchiveRecall.bytes(i))return "Prueba de audio de archivo: faltan audios sinteticos verificados.";
            byte[] data=java.nio.file.Files.readAllBytes(f.toPath());
            if(data.length!=salve.core.evaluation.AudioArchiveRecall.bytes(i)||!salve.core.evaluation.AudioArchiveRecall.sha(i).equals(hash(new ByteArrayInputStream(data))))return "Prueba de audio de archivo: corpus no coincide.";
            fixture[i]=data;
        }
        File dsp=dsp(root);long start=SystemClock.elapsedRealtime();long[] proof={0};int[] clips={0};
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),true,512,this::stop)){
            engine.audioProjection(projector.getAbsolutePath(),this::stop);guard();long load=SystemClock.elapsedRealtime()-start,trial=SystemClock.elapsedRealtime();
            salve.core.evaluation.AudioArchiveRecall.Result m=salve.core.evaluation.AudioArchiveRecall.compare(actual,new salve.core.evaluation.AudioArchiveRecall.Encoder(){
                public float[] text(String s)throws InterruptedException{guard();return engine.vector(s,EmbeddingGgufService.this::stop);}
                public float[] audio(int i)throws InterruptedException{guard();float[] v=engine.media(fixture[i],true,EmbeddingGgufService.this::stop);long p=GgufEmbeddingProbe.mediaBatches();if(p<=0)throw new IllegalStateException("No HTP proof");proof[0]+=p;clips[0]++;return v;}
            },this::stop);
            return "Audio a recuerdos escritos locales por Hexagon: "+m.top1+"/6 primeras coincidencias; HTP "+clips[0]+"/6, lotes positivos "+proof[0]+". Tiempo ms "+(SystemClock.elapsedRealtime()-trial)+", carga ms "+load+", PSS final kB "+Debug.getPss()+", margen minimo "+String.format(Locale.ROOT,"%.4f",m.minMargin)+". Solo seis registros de prueba; sin microfono ni audio historico, sin umbral de certeza.";
        }
    }

    /** Independent synthetic sample, verified from private staging before any model input. */
    private String holdout()throws Exception{
        guard();if(Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return "GGUF: SM8650/Q8_0 requerido.";
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL),projector=new File(root,PROJECTOR);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model))||!projector.isFile()
                ||projector.length()!=PROJECTOR_BYTES||!PROJECTOR_SHA.equals(digest(projector)))return "GGUF: faltan modelos verificados.";
        File dir=new File(root,"heldout-v1").getCanonicalFile();
        final byte[][] fixture=new byte[salve.core.evaluation.MultimodalHoldout.COUNT][];
        for(int i=0;i<fixture.length;i++){
            guard();File f=new File(dir,salve.core.evaluation.MultimodalHoldout.filename(i)).getCanonicalFile();
            if(!dir.equals(f.getParentFile())||!f.isFile()||f.length()!=salve.core.evaluation.MultimodalHoldout.bytes(i))return "GGUF: corpus independiente incompleto.";
            byte[] data=java.nio.file.Files.readAllBytes(f.toPath());
            if(data.length!=salve.core.evaluation.MultimodalHoldout.bytes(i)||!salve.core.evaluation.MultimodalHoldout.sha(i).equals(hash(new ByteArrayInputStream(data))))return "GGUF: corpus independiente no coincide.";
            fixture[i]=data;
        }
        File dsp=dsp(root);long start=SystemClock.elapsedRealtime();long[] proof=new long[2];int[] clips=new int[2];
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),true,512,this::stop)){
            engine.audioProjection(projector.getAbsolutePath(),this::stop);guard();long load=SystemClock.elapsedRealtime()-start,trial=SystemClock.elapsedRealtime();
            salve.core.evaluation.MultimodalHoldout.Result m=salve.core.evaluation.MultimodalHoldout.run(new salve.core.evaluation.MultimodalHoldout.Encoder(){
                public float[] text(String s)throws InterruptedException{guard();return engine.vector(s,EmbeddingGgufService.this::stop);}
                public float[] media(int id)throws InterruptedException{guard();boolean a=salve.core.evaluation.MultimodalHoldout.audio(id);float[] v=engine.media(fixture[id],a,EmbeddingGgufService.this::stop);long p=GgufEmbeddingProbe.mediaBatches();if(p<=0)throw new IllegalStateException("No positive HTP media projection");proof[a?1:0]+=p;clips[a?1:0]++;return v;}
            },this::stop);
            return "GGUF multimodal independiente: "+m.summary()+" HTP imagen "+clips[0]+"/6 y habla "+clips[1]+"/6; lotes positivos "+proof[0]+"/"+proof[1]+". Tiempo ms "+(SystemClock.elapsedRealtime()-trial)+", carga ms "+load+", PSS final kB "+Debug.getPss()+". Cuatro consultas negativas muestran maximo y margen; sin umbral calibrado. Solo corpus sintetico, no microfono ni recuerdos reales.\n"+String.join("\n",m.rows);
        }
    }
    /** Actual model vectors from a frozen synthetic corpus, never real memories. */
    private String compactIndex()throws Exception{
        guard();if(Build.VERSION.SDK_INT<31||!GgufNpuPolicy.eligible(Build.SOC_MODEL,MODEL))return "GGUF compacto: SM8650/Q8_0 requerido.";
        File root=new File(getNoBackupFilesDir(),"embedding-probe"),model=new File(root,MODEL);
        if(!model.isFile()||model.length()!=MODEL_BYTES||!MODEL_SHA.equals(digest(model)))return "GGUF compacto: falta el modelo oficial verificado.";
        File dsp=dsp(root);long start=SystemClock.elapsedRealtime(),ram=Debug.getPss();
        try(GgufEmbeddingProbe engine=new GgufEmbeddingProbe(model.getAbsolutePath(),dsp.getAbsolutePath(),true,512,this::stop)){
            long loaded=Debug.getPss(),load=SystemClock.elapsedRealtime()-start;guard();
            salve.core.evaluation.CompactIndexRecallExperiment.Report report=salve.core.evaluation.CompactIndexRecallExperiment.run(new EmbeddingRetrievalBenchmark.Encoder(){
                public float[] query(String text)throws InterruptedException{guard();return engine.vector("task: search result | query: "+text.trim(),EmbeddingGgufService.this::stop);}
                public float[] passage(String text)throws InterruptedException{guard();return engine.vector("title: none | text: "+text.trim(),EmbeddingGgufService.this::stop);}
            },this::stop);guard();long batches=GgufEmbeddingProbe.evidenceBatches();
            return report.summary()+" Carga ms "+load+"; proceso PSS kB antes/cargado/final "+ram+"/"+loaded+"/"+Debug.getPss()+"; "+(batches>0?"HTP con evidencia de "+batches+" lotes de ciclos positivos (no todas las operaciones):":"HTP sin evidencia positiva: ")+" ensayo no sustituye la memoria ni guarda un indice.";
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
