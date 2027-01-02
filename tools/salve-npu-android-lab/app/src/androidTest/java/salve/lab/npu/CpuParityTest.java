package salve.lab.npu;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class CpuParityTest {
 @Test public void recurrentQdqCpuParity() throws Exception {
   for(String m:new String[]{"salve_step_u8_qdq.onnx","salve_step_u16_qdq.onnx"}){
      Runner.Result r=Runner.run(InstrumentationRegistry.getInstrumentation().getTargetContext(),false,m);
      assertEquals(3000,r.total);assertEquals(r.toString(),r.total,r.correct);
      android.util.Log.i("SALVE_NPU_LAB","EMULATOR "+r);
   }
 }
}

