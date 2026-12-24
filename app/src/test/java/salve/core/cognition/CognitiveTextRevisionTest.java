package salve.core.cognition;
import org.junit.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.ModelResult;
import static org.junit.Assert.*;
public class CognitiveTextRevisionTest {
 @Test public void revisionCannotRepeatAnExecutedToolAndReceiptsStayImmutable(){
  AtomicInteger called=new AtomicInteger();Map<String,CognitiveTurn.Tool> tools=new LinkedHashMap<>();
  tools.put("test.action",new CognitiveTurn.Tool("synthetic",args->{called.incrementAndGet();return new CognitiveTurn.Receipt("synthetic receipt");}));
  String action="{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"test.action\",\"arguments\":{}}}";
  CognitiveTurn.Outcome original=CognitiveTurn.run((r,repair,remaining)->ModelResult.success(r.size()==0?action:"{\"mode\":\"respond\",\"message\":\"listo\",\"action\":null}",0),tools,()->false);
  CognitiveTurn.Outcome rejected=CognitiveTurn.reviseText((r,repair,remaining)->{assertEquals(0,remaining);assertEquals(1,r.size());return ModelResult.success(action,0);},original,()->false);
  assertFalse(rejected.result.isSuccess());assertEquals(1,called.get());assertEquals(1,rejected.receipts().size());
 }
}
