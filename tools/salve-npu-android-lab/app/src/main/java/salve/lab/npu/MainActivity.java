package salve.lab.npu;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import android.view.View;
import android.util.Log;
import java.util.concurrent.*;
public final class MainActivity extends Activity {
 private final ExecutorService exec=Executors.newSingleThreadExecutor();
 private Future<?> current;private TextView log;private Button cpu,npu,stop;
 @Override public void onCreate(Bundle b){super.onCreate(b);
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(24,32,24,24);
  TextView title=new TextView(this);title.setText("Salve · Laboratorio de núcleo recurrente\nPrueba aislada, no modifica Salve ni sus recuerdos.");title.setTextSize(20);layout.addView(title);
  cpu=new Button(this);cpu.setText("Probar referencia CPU");layout.addView(cpu);
  npu=new Button(this);npu.setText("Probar Hexagon HTP (sin CPU fallback)");layout.addView(npu);
  stop=new Button(this);stop.setText("Detener");stop.setEnabled(false);layout.addView(stop);
  log=new TextView(this);log.setText("Solo operaciones sintéticas. Mantén el teléfono fresco.");layout.addView(log);setContentView(layout);
  cpu.setOnClickListener(v->run(false));npu.setOnClickListener(v->run(true));stop.setOnClickListener(v->{if(current!=null)current.cancel(true);});
  if(!getPackageName().endsWith(".htp") && !getPackageName().endsWith(".htp2"))npu.setVisibility(View.GONE);
 }
 private void run(boolean htp){
  cpu.setEnabled(false);npu.setEnabled(false);stop.setEnabled(true);log.setText("Ejecutando "+(htp?"HTP estricto":"CPU")+"…");
  current=exec.submit(()->{try{
   for(String m:new String[]{"salve_step_u8_qdq.onnx","salve_step_u16_qdq.onnx"}){
    Runner.Result result=Runner.run(this,htp,m);
    String line=result.toString();Log.i("SALVE_NPU_LAB",line);runOnUiThread(()->log.append("\n"+line));
    if(result.correct!=result.total)throw new IllegalStateException("Regresión numérica: detener.");
   }
   Log.i("SALVE_NPU_LAB","COMPLETE");runOnUiThread(()->log.append("\nCompletado."));
  }catch(Exception e){String msg="No validado: "+e.getClass().getSimpleName()+": "+e.getMessage();Log.e("SALVE_NPU_LAB",msg);runOnUiThread(()->log.append("\n"+msg));}
  finally{runOnUiThread(()->{cpu.setEnabled(true);npu.setEnabled(true);stop.setEnabled(false);});}});
 }
 @Override protected void onDestroy(){if(current!=null)current.cancel(true);exec.shutdownNow();super.onDestroy();}
}

