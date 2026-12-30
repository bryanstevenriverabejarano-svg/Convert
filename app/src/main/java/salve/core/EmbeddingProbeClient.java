package salve.core;

import android.content.*;
import android.os.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Bind only to our private diagnostic process. A native crash is an incomplete trial, not a result. */
final class EmbeddingProbeClient {
    private static volatile long nextRankAttempt;
    private EmbeddingProbeClient() {}
    static String run(Context context,BooleanSupplier stop) {return run(context,stop,false);}
    static String run(Context context,BooleanSupplier stop,boolean npu) {return runPrivate(context,stop,EmbeddingProbeService.class,npu?3:1);}
    static String runGguf(Context context,BooleanSupplier stop,boolean profile) {return runPrivate(context,stop,EmbeddingGgufService.class,profile?5:4);}
    static String runMultimodal(Context context,BooleanSupplier stop,boolean mixed){return runPrivate(context,stop,EmbeddingProbeService.class,mixed?7:6);}
    static String runGgufAudio(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,8);}
    static String runGgufMultimodal(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,9);}
    static String runGgufHoldout(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,14);}
    static String runGgufCompact(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,16);}
    /** Bounded synchronous local IPC, only from the verified recall path. */
    static int[] rankGguf(Context context,String query,int[] ids,String[] texts,BooleanSupplier stop) {
        if(Looper.myLooper()==Looper.getMainLooper()||stop.getAsBoolean()||SystemClock.elapsedRealtime()<nextRankAttempt)return null;
        java.io.File model=new java.io.File(context.getNoBackupFilesDir(),"embedding-probe/embeddinggemma-2-Q8_0.gguf");
        if(!model.isFile()||model.length()!=309855456L)return null;
        // Bound repeated cold failures/timeouts; the existing E5 path stays available.
        nextRankAttempt=SystemClock.elapsedRealtime()+30_000L;
        final long deadline=SystemClock.elapsedRealtime()+8000L;
        CountDownLatch completed=new CountDownLatch(1);
        AtomicReference<int[]> result=new AtomicReference<>();
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),m->{
            if(m.what==11){result.set(m.getData().getIntArray("order"));completed.countDown();}
            return true;
        }));
        ServiceConnection connection=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder binder){
                if(completed.getCount()==0||SystemClock.elapsedRealtime()>=deadline)return;
                Message request=Message.obtain(null,10);request.replyTo=reply;
                Bundle data=new Bundle();data.putString("query",query);data.putIntArray("ids",ids);data.putStringArray("texts",texts);request.setData(data);
                try{new Messenger(binder).send(request);}catch(RemoteException failure){completed.countDown();}
            }
            @Override public void onServiceDisconnected(ComponentName name){completed.countDown();}
            @Override public void onBindingDied(ComponentName name){completed.countDown();}
            @Override public void onNullBinding(ComponentName name){completed.countDown();}
        };
        boolean bound=false;
        try{
            bound=context.bindService(new Intent(context,EmbeddingGgufService.class),connection,Context.BIND_AUTO_CREATE);
            if(!bound)return null;
            while(!stop.getAsBoolean()&&SystemClock.elapsedRealtime()<deadline){
                if(completed.await(100,TimeUnit.MILLISECONDS)){
                    if(stop.getAsBoolean())return null;
                    int[] order=result.get();
                    if(order!=null)nextRankAttempt=0L;
                    return order;
                }
            }
            return null;
        }catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
        catch(RuntimeException e){return null;}
        finally{completed.countDown();if(bound)context.unbindService(connection);}
    }
    /** Request only UUID/revision pairs from a current verified owner dispatch, never external paths. */
    static Bundle visualRecall(Context context,String query,String[] ids,long[] revisions,BooleanSupplier stop) {
        if(Looper.myLooper()==Looper.getMainLooper()||stop.getAsBoolean()
                ||!salve.core.visual.VisualSemanticRecall.validIds(ids)||revisions==null||revisions.length!=ids.length)return null;
        final long deadline=SystemClock.elapsedRealtime()+120_000L;
        CountDownLatch completed=new CountDownLatch(1);AtomicReference<Bundle> result=new AtomicReference<>();
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),m->{
            if(m.what==13){result.set(m.getData());completed.countDown();}return true;
        }));
        ServiceConnection connection=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder binder){
                if(completed.getCount()==0||SystemClock.elapsedRealtime()>=deadline||stop.getAsBoolean()){completed.countDown();return;}
                Message request=Message.obtain(null,12);request.replyTo=reply;
                Bundle data=new Bundle();data.putString("query",query);data.putStringArray("ids",ids);data.putLongArray("revisions",revisions);request.setData(data);
                try{new Messenger(binder).send(request);}catch(RemoteException failure){completed.countDown();}
            }
            @Override public void onServiceDisconnected(ComponentName name){completed.countDown();}
            @Override public void onBindingDied(ComponentName name){completed.countDown();}
            @Override public void onNullBinding(ComponentName name){completed.countDown();}
        };
        boolean bound=false;
        try{
            bound=context.bindService(new Intent(context,EmbeddingGgufService.class),connection,Context.BIND_AUTO_CREATE);
            if(!bound)return null;
            while(!stop.getAsBoolean()&&SystemClock.elapsedRealtime()<deadline){
                if(completed.await(100,TimeUnit.MILLISECONDS))return stop.getAsBoolean()?null:result.get();
            }
            return null;
        }catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
        catch(RuntimeException e){return null;}
        finally{completed.countDown();if(bound)context.unbindService(connection);}
    }
    static String runAudioArchive(Context context,String[] actual,BooleanSupplier stop){
        Bundle request=new Bundle();request.putStringArray("texts",actual);
        return runPrivate(context,stop,EmbeddingGgufService.class,15,request);
    }
    private static String runPrivate(Context context,BooleanSupplier stop,Class<?> service,int command){
        return runPrivate(context,stop,service,command,null);
    }
    private static String runPrivate(Context context,BooleanSupplier stop,Class<?> service,int command,Bundle payload) {
        if(Looper.myLooper()==Looper.getMainLooper())return "Ensayo no disponible en el hilo de interfaz.";
        if(stop.getAsBoolean())return "Ensayo detenido antes de iniciar.";
        CountDownLatch completed=new CountDownLatch(1);
        AtomicReference<String> result=new AtomicReference<>();
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(), m->{
            if(m.what==2){String value=m.getData().getString("result");if(value!=null)result.compareAndSet(null,value);completed.countDown();}
            return true;
        }));
        ServiceConnection connection=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder binder){
                if(completed.getCount()==0)return;
                Message request=Message.obtain(null,command);request.replyTo=reply;if(payload!=null)request.setData(payload);
                try{new Messenger(binder).send(request);}catch(RemoteException failed){completed.countDown();}
            }
            @Override public void onServiceDisconnected(ComponentName name){completed.countDown();}
            @Override public void onBindingDied(ComponentName name){completed.countDown();}
            @Override public void onNullBinding(ComponentName name){completed.countDown();}
        };
        boolean bound=false;
        try{
            bound=context.bindService(new Intent(context,service),connection,Context.BIND_AUTO_CREATE);
            if(!bound)return "No pude iniciar el proceso privado de diagnostico.";
            while(!stop.getAsBoolean()&&!completed.await(250,TimeUnit.MILLISECONDS)) { }
            if(stop.getAsBoolean())return "EmbeddingGemma 2: ensayo detenido; no se cuenta como resultado.";
            String value=result.get();return value==null?"EmbeddingGemma 2: proceso de prueba interrumpido, sin puntuacion.":value;
        } catch(InterruptedException e){Thread.currentThread().interrupt();return "Ensayo interrumpido, sin puntuacion.";}
        catch(RuntimeException e){return "No pude iniciar el proceso de prueba, sin puntuacion.";}
        finally {if(bound)context.unbindService(connection);}
    }
}
