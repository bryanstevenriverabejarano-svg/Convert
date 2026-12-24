package salve.core.conversation;
import org.junit.Test;
import salve.core.ModelResult;
import static org.junit.Assert.*;
public class CreativeCompletionTest {
 @Test public void partFailureCannotBeMarkedComplete() {
  ModelResult failure=ModelResult.failure(ModelResult.Status.ERROR,"synthetic",3);
  ModelResult outcome=CreativeCompletion.finish("Parte uno",1,2,true,failure,5);
  assertEquals(ModelResult.Status.PARTIAL,outcome.getStatus());assertEquals("Parte uno",outcome.getText());assertFalse(outcome.isSuccess());
 }
 @Test public void cancelAfterLastPartIsStillPartial(){
  assertEquals(ModelResult.Status.PARTIAL,CreativeCompletion.finish("Texto",2,2,false,ModelResult.success("Texto",1),5).getStatus());
  assertTrue(CreativeCompletion.finish("Texto",2,2,true,ModelResult.success("Texto",1),5).isSuccess());
 }
}
