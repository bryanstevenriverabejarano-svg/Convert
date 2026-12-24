package salve.presentation.ui;

import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import salve.core.EmbeddingsIndex;
import salve.core.cognitive.HipocampoSemantico;

public class GaleriaVisualActivity extends AppCompatActivity {

    private ImageView imageView;
    private TextView textConcepto;
    private TextView textTeoria;
    private TextView textContador;
    
    private List<HipocampoSemantico.RecuerdoMultimodal> recuerdos;
    private int indiceActual = 0;
    private long ownerGeneration=-1;
    private final java.util.concurrent.ExecutorService read=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.atomic.AtomicLong operation=new java.util.concurrent.atomic.AtomicLong();
    private boolean authorized(){return !isDestroyed()&&!isFinishing()&&ownerGeneration>=0
            && salve.core.identity.IdentityManager.get(this).session().generation()==ownerGeneration
            && salve.core.identity.IdentityManager.get(this).session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR
            && salve.core.identity.IdentityManager.get(this).privateAccess();}
    private final Runnable watch=new Runnable(){public void run(){
        if(!authorized()){operation.incrementAndGet();recuerdos=null;
            if(imageView!=null)imageView.setImageDrawable(null);
            if(textTeoria!=null)textTeoria.setText("");if(textConcepto!=null)textConcepto.setText("");
            finish();return;}main.postDelayed(this,250);
    }};
    @Override protected void onResume(){super.onResume();main.removeCallbacks(watch);main.post(watch);}
    @Override protected void onPause(){main.removeCallbacks(watch);super.onPause();}
    @Override protected void onDestroy(){operation.incrementAndGet();read.shutdownNow();main.removeCallbacks(watch);super.onDestroy();}


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ownerGeneration=salve.core.identity.IdentityManager.get(this).session().generation();
        if(!authorized()){finish();return;}
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);

        // UI Creada Programáticamente para evitar usar XML
        LinearLayout mainLayout = new LinearLayout(this);
        mainLayout.setOrientation(LinearLayout.VERTICAL);
        mainLayout.setGravity(Gravity.CENTER);
        mainLayout.setPadding(32, 32, 32, 32);
        mainLayout.setBackgroundColor(0xFF121212); // Fondo oscuro

        TextView title = new TextView(this);
        title.setText("Hipocampo Visual de Salve");
        title.setTextSize(24f);
        title.setTextColor(0xFF00FFCC); // Color cyan
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 32);
        mainLayout.addView(title);

        imageView = new ImageView(this);
        LinearLayout.LayoutParams imgParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int)(240*getResources().getDisplayMetrics().density)
        );
        imageView.setLayoutParams(imgParams);
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mainLayout.addView(imageView);

        textConcepto = new TextView(this);
        textConcepto.setTextSize(20f);
        textConcepto.setTextColor(0xFFFFFFFF);
        textConcepto.setGravity(Gravity.CENTER);
        textConcepto.setPadding(0, 32, 0, 8);
        textConcepto.setTypeface(null, android.graphics.Typeface.BOLD);
        mainLayout.addView(textConcepto);

        textTeoria = new TextView(this);
        textTeoria.setTextSize(16f);
        textTeoria.setTextColor(0xFFCCCCCC);
        textTeoria.setGravity(Gravity.CENTER);
        textTeoria.setPadding(0, 0, 0, 32);
        mainLayout.addView(textTeoria);

        LinearLayout controlsLayout = new LinearLayout(this);
        controlsLayout.setOrientation(LinearLayout.HORIZONTAL);
        controlsLayout.setGravity(Gravity.CENTER);

        Button btnPrev = new Button(this);
        btnPrev.setText("Anterior");
        btnPrev.setOnClickListener(v -> mostrarAnterior());
        
        textContador = new TextView(this);
        textContador.setTextColor(0xFFFFFFFF);
        textContador.setPadding(32, 0, 32, 0);

        Button btnNext = new Button(this);
        btnNext.setText("Siguiente");
        btnNext.setOnClickListener(v -> mostrarSiguiente());

        controlsLayout.addView(btnPrev);
        controlsLayout.addView(textContador);
        controlsLayout.addView(btnNext);
        mainLayout.addView(controlsLayout);

        Button btnClose = new Button(this);
        btnClose.setText("Cerrar Mente Visual");
        btnClose.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        closeParams.setMargins(0, 64, 0, 0);
        btnClose.setLayoutParams(closeParams);
        mainLayout.addView(btnClose);

        setContentView(mainLayout);

        cargarRecuerdos();
    }

    private void cargarRecuerdos() {
        if(!authorized())return;
        read.execute(()->{
            List<HipocampoSemantico.RecuerdoMultimodal> result=null;
            try {
                if(!authorized())return;
                EmbeddingsIndex index=EmbeddingsIndex.get(this);
                result=new HipocampoSemantico(this,index).obtenerTodosLosRecuerdos();
            }catch(RuntimeException unavailable){}
            final List<HipocampoSemantico.RecuerdoMultimodal> data=result;
            runOnUiThread(()->{
                if(!authorized())return;
                recuerdos=data;
                if(data==null||data.isEmpty()){textConcepto.setText("Sin recuerdos visibles");textTeoria.setText("");textContador.setText("0 / 0");return;}
                indiceActual=0;mostrarRecuerdoActual();
            });
        });
    }

    private void mostrarRecuerdoActual() {
        if(!authorized()||recuerdos==null||recuerdos.isEmpty())return;
        HipocampoSemantico.RecuerdoMultimodal rm=recuerdos.get(indiceActual);
        textConcepto.setText(rm.concepto==null?"":rm.concepto);
        textTeoria.setText(rm.teoria);
        textContador.setText((indiceActual+1)+" / "+recuerdos.size());
        imageView.setImageDrawable(null);
        long id=operation.incrementAndGet();
        read.execute(()->{
            android.graphics.Bitmap decoded=null;
            try {
                if(!authorized()||operation.get()!=id)return;
                java.io.File file=new java.io.File(rm.rutaImagenFisica).getCanonicalFile();
                java.io.File files=new java.io.File(getFilesDir(),"recuerdos_visuales").getCanonicalFile();
                if(file.toPath().startsWith(files.toPath()) && file.isFile()&&file.length()<=PrivateUiInput.MAX_IMAGE){
                    BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeFile(file.getPath(),bounds);
                    int largest=Math.max(bounds.outWidth,bounds.outHeight),sample=1;
                    if(bounds.outWidth>0&&bounds.outHeight>0){
                        while(largest/sample>1600)sample*=2;
                        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=sample;
                        decoded=BitmapFactory.decodeFile(file.getPath(),options);
                    }
                }
            }catch(Exception invalid){}
            final android.graphics.Bitmap bitmap=decoded;
            runOnUiThread(()->{
                if(!authorized()||operation.get()!=id){if(bitmap!=null)bitmap.recycle();return;}
                imageView.setImageBitmap(bitmap);
            });
        });
    }

    private void mostrarSiguiente() {
        if (recuerdos != null && !recuerdos.isEmpty() && indiceActual < recuerdos.size() - 1) {
            indiceActual++;
            mostrarRecuerdoActual();
        }
    }

    private void mostrarAnterior() {
        if (recuerdos != null && !recuerdos.isEmpty() && indiceActual > 0) {
            indiceActual--;
            mostrarRecuerdoActual();
        }
    }
}
