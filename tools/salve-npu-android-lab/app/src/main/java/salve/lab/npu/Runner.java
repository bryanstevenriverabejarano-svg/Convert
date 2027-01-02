package salve.lab.npu;
import ai.onnxruntime.*;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.system.Os;
import java.io.*;
import java.util.*;

final class Runner {
 static final int STEPS = 1000;
 static final class Result {
  int correct,total; long cumulativeNs; String backend; String model;
  public String toString(){return backend+" "+model+": "+correct+"/"+total+"; media "+(cumulativeNs/(double)Math.max(1,total)/1000d)+" µs";}
 }
 static OrtSession.SessionOptions options(Context c, boolean npu) throws Exception {
  OrtSession.SessionOptions o = new OrtSession.SessionOptions();
  o.setIntraOpNumThreads(1);
  if(npu){
   if(!Build.SOC_MODEL.toUpperCase(Locale.ROOT).startsWith("SM8650")) {o.close();throw new IllegalStateException("Dispositivo distinto del SM8650; no se ha ensayado la NPU.");}
   if(!OrtEnvironment.getAvailableProviders().contains(OrtProvider.QNN)){o.close();throw new IllegalStateException("QNN no disponible. No se usa CPU como respaldo.");}
   String libs=c.getApplicationInfo().nativeLibraryDir;
   Os.setenv("ADSP_LIBRARY_PATH",libs,true);
   Map<String,String> opts = new HashMap<>();
   opts.put("backend_path",new File(libs,"libQnnHtp.so").getAbsolutePath());
   opts.put("profiling_level","basic");
   opts.put("profiling_file_path",new File(c.getFilesDir(),"htp-profile.csv").getAbsolutePath());
   o.addConfigEntry("session.disable_cpu_ep_fallback","1");
   o.addQnn(opts);
  }
  return o;
 }
 static byte[] read(Context c,String name)throws IOException{try(InputStream in=c.getAssets().open(name)){return in.readAllBytes();}}
 static final class Step { final float[] state; final float[] logits; Step(float[] h,float[] l){state=h;logits=l;} }
 static Step step(OrtEnvironment e,OrtSession s,float[] state,int op,int val)throws Exception{
  float[][] value=new float[1][4]; value[0][val]=1f;
  Map<String,OnnxTensor> in=new LinkedHashMap<>();
  try{
   in.put("state",OnnxTensor.createTensor(e,new float[][]{state}));
   in.put("value",OnnxTensor.createTensor(e,value));
   in.put("set_mask",OnnxTensor.createTensor(e,new float[][]{{op==0?1f:0f}}));
   in.put("inc_mask",OnnxTensor.createTensor(e,new float[][]{{op==1?1f:0f}}));
   in.put("keep_mask",OnnxTensor.createTensor(e,new float[][]{{op==2?1f:0f}}));
   try(OrtSession.Result out=s.run(in)){
    float[] h=((float[][])out.get(0).getValue())[0].clone();
    float[] l=((float[][])out.get(1).getValue())[0].clone();
    for(float a:h)if(!Float.isFinite(a))throw new IllegalStateException("Estado no finito");
    for(float a:l)if(!Float.isFinite(a))throw new IllegalStateException("Logits no finitos");
    return new Step(h,l);
   }
  }finally{for(OnnxTensor t:in.values())t.close();}
 }
 static int argmax(float[] x){int k=0;for(int i=1;i<x.length;i++)if(x[i]>x[k])k=i;return k;}
 static Result run(Context c,boolean npu,String asset)throws Exception{
  Result r=new Result();r.backend=npu?"HTP estricto (sin fallback)":"CPU";r.model=asset;
  OrtEnvironment env=OrtEnvironment.getEnvironment();
  try(OrtSession.SessionOptions o=options(c,npu);OrtSession s=env.createSession(read(c,asset),o)){
   Random rand=new Random(731089);
   for(int mode=0;mode<3;mode++){
    int slots=mode==0?32:1;
    float[][] state=new float[slots][8];int[] gold=new int[slots];
    for(int i=0;i<slots;i++){int v=rand.nextInt(4);gold[i]=v;state[i]=step(env,s,state[i],0,v).state;}
    for(int t=0;t<STEPS;t++){
     if(Thread.currentThread().isInterrupted())throw new InterruptedException("Prueba detenida");
     int id=rand.nextInt(slots),op=mode==0?rand.nextInt(3):mode==1?1:2,v=rand.nextInt(4);
     if(op==0)gold[id]=v;else if(op==1)gold[id]=(gold[id]+1)%4;
     long ts=SystemClock.elapsedRealtimeNanos();
     Step out=step(env,s,state[id],op,v);
     r.cumulativeNs+=SystemClock.elapsedRealtimeNanos()-ts;
     state[id]=out.state;r.total++;
     if(argmax(out.logits)==gold[id])r.correct++;
    }
   }
  }
  return r;
 }
}

