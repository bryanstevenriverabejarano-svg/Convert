package salve.core;
import org.junit.Test;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
public class LegacyFaceAuthenticationTest {
 @Test public void noFaceSignalIsAProofOfOwner() {
  AtomicReference<Boolean> allowed=new AtomicReference<>();
  new ReconocimientoFacial(null).verificarRostro(null,allowed::set);
  assertEquals(Boolean.FALSE,allowed.get());
 }
}
