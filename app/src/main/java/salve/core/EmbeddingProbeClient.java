package salve.core;

import android.content.*;
import android.os.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Bind only to our private diagnostic process. A native crash is an incomplete trial, not a result. */
final class EmbeddingProbeClient {
    private EmbeddingProbeClient() {}
    static String run(Context context,BooleanSupplier stop) {return run(context,stop,false);}
    static String run(Context context,BooleanSupplier stop,boolean npu) {return runPrivate(context,stop,EmbeddingProbeService.class,npu?3:1);}
    static String runGguf(Context context,BooleanSupplier stop,boolean profile) {return runPrivate(context,stop,EmbeddingGgufService.class,profile?5:4);}
    static String runMultimodal(Context context,BooleanSupplier stop,boolean mixed){return runPrivate(context,stop,EmbeddingProbeService.class,mixed?7:6);}
    static String runGgufAudio(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,8);}
    static String runGgufMultimodal(Context context,BooleanSupplier stop){return runPrivate(context,stop,EmbeddingGgufService.class,9);}
    private static String runPrivate(Context context,BooleanSupplier stop,Class<?> service,int command) {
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
                Message request=Message.obtain(null,command);request.replyTo=reply;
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
