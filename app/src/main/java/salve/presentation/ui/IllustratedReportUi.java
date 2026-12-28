package salve.presentation.ui;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import salve.core.reports.IllustratedReportDraft;
import salve.core.reports.IllustratedReportGate;
import salve.core.reports.IsolatedReportReceipt;
import salve.sketch.SketchReportImage;
import salve.sketch.SketchScene;
import java.io.File;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Explicit two-step illustrated PDF confirmation for the selected drawing; no ordinary chat turn. */
final class IllustratedReportUi {
    private final AppCompatActivity activity;
    private final Consumer<IsolatedReportReceipt> publish;
    private final AtomicBoolean foreground=new AtomicBoolean();
    private final IllustratedReportGate gate;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    IllustratedReportUi(AppCompatActivity activity,LongSupplier ownerProof,Consumer<IsolatedReportReceipt> publish){
        this.activity=activity;this.publish=publish;
        foreground.set(activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED));
        gate=new IllustratedReportGate(foreground::get,ownerProof,SystemClock::elapsedRealtime);
        activity.getLifecycle().addObserver(new DefaultLifecycleObserver(){
            @Override public void onResume(LifecycleOwner owner){foreground.set(true);}
            @Override public void onPause(LifecycleOwner owner){foreground.set(false);cancel();}
            @Override public void onDestroy(LifecycleOwner owner){foreground.set(false);cancel();worker.shutdown();}
        });
    }
    void start(SketchScene selected,long dispatched){
        cancel();
        IllustratedReportGate.Ticket ticket=gate.begin(dispatched);
        if(ticket==null){notice("Verifica tu identidad para crear un informe privado.");return;}
        Bitmap bitmap=SketchReportImage.capture(selected,ticket);
        if(bitmap==null){gate.cancel();notice("El dibujo no está disponible o aún se está preparando. No se creó ningún archivo.");return;}
        if(!ticket.getAsBoolean()){bitmap.recycle();return;}
        showEditor(selected,bitmap,ticket);
    }
    private void showEditor(SketchScene selected,Bitmap bitmap,IllustratedReportGate.Ticket ticket){
        LinearLayout content=column();ImageView image=image(bitmap);content.addView(image);
        EditText text=new EditText(activity);text.setHint("Datos del informe (texto literal, máximo 1800 caracteres)");
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setMinLines(4);text.setGravity(android.view.Gravity.TOP);text.setSaveEnabled(false);content.addView(text);
        EditText caption=new EditText(activity);caption.setHint("Leyenda de la ilustración");
        caption.setSingleLine(true);caption.setSaveEnabled(false);
        caption.setText(selected.title!=null&&selected.title.length()<=200?selected.title:"Dibujo seleccionado");content.addView(caption);
        TextView hint=new TextView(activity);hint.setText("Solo se utilizará el texto aportado y este dibujo. No se consultarán recuerdos ni Internet.");content.addView(hint);
        AlertDialog editor=new AlertDialog.Builder(activity).setTitle("Informe PDF con el dibujo elegido")
                .setView(scroll(content)).setNegativeButton("Cancelar",(d,w)->cancel())
                .setPositiveButton("Revisar borrador",null).create();
        editor.setOnCancelListener(d->cancel());
        editor.setOnDismissListener(d->{
            image.setImageDrawable(null);text.setText("");caption.setText("");
            if(!bitmap.isRecycled())bitmap.recycle();dismissed(editor);
        });
        show(editor,ticket);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!ticket.getAsBoolean()){cancel();return;}
            IllustratedReportDraft draft;
            try{draft=IllustratedReportDraft.fromSelectedDrawing(text.getText().toString(),bitmap,caption.getText().toString(),ticket);}
            catch(IllegalArgumentException invalid){notice("Aporta un texto de hasta 1800 caracteres y una leyenda de hasta 200, sin caracteres de control.");return;}
            catch(RuntimeException|OutOfMemoryError failed){cancel();notice("No pude preparar una copia del dibujo. No se guardó nada.");return;}
            if(!ticket.getAsBoolean()){draft.close();cancel();return;}
            showConfirmation(draft,ticket);
        });
    }
    private void showConfirmation(IllustratedReportDraft draft,IllustratedReportGate.Ticket ticket){
        Bitmap preview;
        try{preview=draft.previewCopy(ticket);}catch(RuntimeException|OutOfMemoryError failed){draft.close();cancel();return;}
        LinearLayout content=column();
        TextView text=new TextView(activity);text.setText(draft.textPreview());text.setSaveEnabled(false);text.setTextIsSelectable(false);
        content.addView(text);ImageView image=image(preview);content.addView(image);
        TextView caption=new TextView(activity);caption.setText(draft.captionPreview());caption.setSaveEnabled(false);content.addView(caption);
        TextView hint=new TextView(activity);hint.setText("El PDF conservará exactamente este texto y este dibujo. Todavía no hay archivo.");content.addView(hint);
        AtomicBoolean handedOff=new AtomicBoolean();
        AlertDialog confirmation=new AlertDialog.Builder(activity).setTitle("Revisar informe ilustrado")
                .setView(scroll(content)).setNegativeButton("Descartar",(d,w)->cancel())
                .setPositiveButton("Guardar archivo local",null).create();
        confirmation.setOnCancelListener(d->cancel());
        confirmation.setOnDismissListener(d->{
            image.setImageDrawable(null);text.setText("");caption.setText("");
            if(!preview.isRecycled())preview.recycle();
            if(!handedOff.get())draft.close();
            dismissed(confirmation);
        });
        show(confirmation,ticket);
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!ticket.getAsBoolean()){cancel();return;}
            if(!handedOff.compareAndSet(false,true))return;
            save(draft,ticket);
        });
    }
    private void save(IllustratedReportDraft draft,IllustratedReportGate.Ticket ticket){
        AlertDialog progress=new AlertDialog.Builder(activity).setTitle("Guardando y comprobando PDF")
                .setMessage("Se comprobará el anexo y la huella del archivo local.")
                .setPositiveButton("Cancelar",(d,w)->cancel()).create();
        progress.setOnCancelListener(d->cancel());progress.setOnDismissListener(d->dismissed(progress));
        show(progress,ticket);
        try{
            worker.execute(()->{
                IsolatedReportReceipt result;
                try{result=draft.saveConfirmed(activity.getApplicationContext(),ticket);}
                catch(RuntimeException|OutOfMemoryError failed){result=null;}
                final IsolatedReportReceipt receipt=result;
                main.post(()->{
                    if(!ticket.getAsBoolean())return;
                    dismissCurrent();
                    if(receipt!=null&&receipt.matches(new File(activity.getFilesDir(),IsolatedReportReceipt.DIRECTORY))
                            &&ticket.getAsBoolean())publish.accept(receipt);
                    else notice("No pude guardar y comprobar el PDF. No lo doy por adjuntado.");
                    gate.cancel();
                });
            });
        }catch(RejectedExecutionException closed){draft.close();cancel();}
    }
    private void show(AlertDialog next,IllustratedReportGate.Ticket ticket){
        dismissCurrent();dialog=next;next.show();
        main.post(new Runnable(){
            @Override public void run(){
                if(dialog!=next)return;
                if(!ticket.getAsBoolean()){cancel();return;}
                main.postDelayed(this,200L);
            }
        });
    }
    private void dismissed(AlertDialog closed){
        if(dialog==closed){dialog=null;main.removeCallbacksAndMessages(null);gate.cancel();}
    }
    private void dismissCurrent(){
        main.removeCallbacksAndMessages(null);
        AlertDialog previous=dialog;dialog=null;if(previous!=null)previous.dismiss();
    }
    private void cancel(){gate.cancel();dismissCurrent();}
    private LinearLayout column(){
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setSaveEnabled(false);
        int p=dp(12);panel.setPadding(p,p,p,p);return panel;
    }
    private ImageView image(Bitmap bitmap){
        ImageView view=new ImageView(activity);view.setAdjustViewBounds(true);view.setMaxHeight(dp(280));
        view.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));view.setSaveEnabled(false);view.setImageBitmap(bitmap);return view;
    }
    private ScrollView scroll(LinearLayout content){
        ScrollView scroll=new ScrollView(activity);scroll.setSaveEnabled(false);scroll.addView(content);return scroll;
    }
    private int dp(float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private void notice(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
}
