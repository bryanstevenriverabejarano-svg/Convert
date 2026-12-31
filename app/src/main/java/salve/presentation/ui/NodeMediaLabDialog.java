package salve.presentation.ui;

import android.app.Activity;
import android.net.Uri;
import android.widget.EditText;
import androidx.appcompat.app.AlertDialog;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import salve.core.compute.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** One explicitly selected file and prompt, no camera/mic activation, memories or cloud sync. */
final class NodeMediaLabDialog {
    private static final ExecutorService TASKS=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"node-media-lab");t.setDaemon(true);return t;});
    private NodeMediaLabDialog(){}
    static void show(Activity a) {
        ComputeNodeStore store=new ComputeNodeStore(a);
        List<ComputeNode> nodes=new ArrayList<>();
        if(store.enabled())for(ComputeNode n:store.loadActive())
            if(NodeMediaPolicy.localEndpoint(n.endpoint))nodes.add(n);
        if(nodes.isEmpty()){message(a,"Activa un nodo local con perfil TLS mutuo para probar los ojos y oídos.");return;}
        String[] names=new String[nodes.size()];for(int i=0;i<names.length;i++)names[i]=nodes.get(i).name;
        new AlertDialog.Builder(a).setTitle("Nodo multimedia local · laboratorio")
                .setItems(names,(d,i)->choose(a,nodes.get(i))).setNegativeButton("Cancelar",null).show();
    }
    private static void choose(Activity a,ComputeNode node) {
        String[] choices={"Imagen sintética: tres círculos","Audio sintético: una frase","Elegir una imagen o WAV"};
        new AlertDialog.Builder(a).setTitle("Enviar solo un archivo al nodo").setItems(choices,(d,i)->{
            if(i==0)confirm(a,node,"image/png","Imagen sintética","En una frase breve, identifica cada objeto, su color y la cantidad.",()->a.getAssets().open("node_media_lab/image03.png"));
            else if(i==1)confirm(a,node,"audio/wav","Audio sintético","Transcribe literalmente el audio. Conserva el idioma original.",()->a.getAssets().open("node_media_lab/audio01.wav"));
            else pick(a,node);
        }).setNegativeButton("Cancelar",null).show();
    }
    private static void pick(Activity a,ComputeNode node) {
        if(!(a instanceof ComponentActivity)){message(a,"Selector de archivos no disponible.");return;}
        ComponentActivity c=(ComponentActivity)a;
        @SuppressWarnings("unchecked") ActivityResultLauncher<String[]>[] launcher=new ActivityResultLauncher[1];
        launcher[0]=c.getActivityResultRegistry().register("node-media-"+UUID.randomUUID(),
                new ActivityResultContracts.OpenDocument(),uri->{
                    launcher[0].unregister();
                    if(uri==null||a.isFinishing()||a.isDestroyed())return;
                    String type=a.getContentResolver().getType(uri);
                    if("audio/x-wav".equals(type)||"audio/wave".equals(type))type="audio/wav";
                    if(!NodeMediaPolicy.mime(type)){message(a,"Tipo no admitido. Selecciona PNG, JPEG o WAV PCM mono de 16 kHz.");return;}
                    String mime=type;
                    confirm(a,node,mime,"Archivo elegido",mime.startsWith("image/")?"Describe lo que ves.":"Transcribe literalmente el audio.",()->a.getContentResolver().openInputStream(uri));
                });
        launcher[0].launch(new String[]{"image/png","image/jpeg","audio/wav","audio/x-wav","audio/wave"});
    }
    private interface Source {InputStream open()throws IOException;}
    private static void confirm(Activity a,ComputeNode node,String mime,String label,String initial,Source source) {
        EditText prompt=new EditText(a);prompt.setText(initial);
        prompt.setHint("Pregunta para Salve");prompt.setMaxLines(5);
        AlertDialog confirm=new AlertDialog.Builder(a).setTitle("Autorizar este envío a "+node.name)
            .setMessage(label+" ("+mime+"). Solo se enviará el archivo elegido y esta pregunta al nodo TLS local. No se enviará el historial ni se guardará el archivo en pCloud. Límite: 196 KB; WAV PCM mono 16 kHz, hasta 6 segundos.")
            .setView(prompt).setPositiveButton("Enviar al nodo",null).setNegativeButton("Cancelar",null).create();
        confirm.setOnShowListener(d->confirm.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String q=prompt.getText().toString().trim();
            if(q.isEmpty()||q.length()>NodeMediaPolicy.MAX_PROMPT){prompt.setError("Pregunta de 1 a 2048 caracteres");return;}
            confirm.dismiss();run(a,node,mime,q,source);
        }));confirm.show();
    }
    private static void run(Activity a,ComputeNode node,String mime,String prompt,Source source) {
        ComputeNodeStore store=new ComputeNodeStore(a);
        long revision=store.revision();AtomicBoolean cancelled=new AtomicBoolean();
        AlertDialog progress=new AlertDialog.Builder(a).setTitle("Salve está percibiendo en "+node.name)
            .setMessage("Procesando un archivo de prueba…").setNegativeButton("Cancelar",(d,w)->cancelled.set(true)).create();
        progress.setOnCancelListener(d->cancelled.set(true));progress.show();
        BooleanSupplier stop=()->cancelled.get()||a.isFinishing()||a.isDestroyed()||!store.enabled()||store.revision()!=revision;
        TASKS.execute(()->{
            salve.core.ModelResult response=null; String error=null;
            try {
                if(stop.getAsBoolean())throw new CancellationException();
                byte[] bytes=readBounded(source);
                if(stop.getAsBoolean())throw new CancellationException();
                response=new ComputeHttpTransport(a).generateMedia(node,prompt,mime,bytes,stop);
            }catch(CancellationException ignored){error="Prueba cancelada.";}
            catch(Exception e){error="No se confirmó la respuesta multimedia. Comprueba el perfil y los límites del nodo.";}
            final salve.core.ModelResult result=response; final String failure=error;
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed()||cancelled.get())return;
                progress.dismiss();
                if(stop.getAsBoolean())return;
                if(result!=null&&a instanceof MainActivity)((MainActivity)a).showNodeMediaReply(prompt,result);
                else message(a,result!=null?result.getText():failure);
            });
        });
    }
    private static byte[] readBounded(Source source)throws IOException{
        try(InputStream in=source.open();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("No data");
            byte[] buf=new byte[4096];int n;
            while((n=in.read(buf))!=-1){if(n==0||out.size()+n>NodeMediaPolicy.MAX_BYTES)throw new IOException("File limit");out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    private static void message(Activity a,String s){
        new AlertDialog.Builder(a).setTitle("Nodo multimedia").setMessage(s).setPositiveButton("Cerrar",null).show();
    }
}
