package salve.core.scene;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;
public class NaturalObjectModelTest {
 static final String REQUEST="Crea una escena con un circulo rojo y un cuadrado azul.";
 static final String GOOD="LAB1\nO BALL CIRCLE - RED 250 250 0 70 ON\nO BOX RECT - BLUE 700 700 0 80 ON";
 @Test public void actualNaturalCreationWithColorConstraint(){ObjectLabModel.Attempt r=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{assertTrue(p.contains("CIRCLE=RED"));assertTrue(p.contains("RECT=BLUE"));assertTrue(g.contains("CIRCLE - RED"));assertTrue(g.contains("RECT - BLUE"));return CoverScene.ModelOutput.text(GOOD);});assertEquals(CoverScene.Status.READY,r.status);assertEquals(GOOD,r.spec.encode());}
 @Test public void wrongColorRejectedAndRetryVerified(){AtomicInteger n=new AtomicInteger();ObjectLabModel.Attempt r=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->{if(n.getAndIncrement()==0)return CoverScene.ModelOutput.text(GOOD.replace("CIRCLE - RED","CIRCLE - GREEN"));assertTrue(p.contains("COLOR"));return CoverScene.ModelOutput.text(GOOD);});assertEquals(CoverScene.Status.READY,r.status);assertEquals(2,r.proposals);}
 @Test public void wrongColorCannotSilentlyPass(){ObjectLabModel.Attempt r=ObjectLabModel.proposeDiagnostic(REQUEST,()->true,(p,g)->CoverScene.ModelOutput.text(GOOD.replace("CIRCLE - RED","CIRCLE - GREEN")));assertNull(r.spec);assertEquals(ObjectLabModel.Rejection.COLOR,r.rejection);}
 @Test public void labOpeningDoesNotInvokeModelWithoutObjects(){assertTrue(ObjectLabModel.requested("Abre el laboratorio de objetos."));ObjectLabModel.Attempt r=ObjectLabModel.proposeDiagnostic("Abre el laboratorio de objetos.",()->true,(p,g)->{fail("no model call without objects");return null;});assertEquals(CoverScene.Status.BAD_REQUEST,r.status);}
 @Test public void ordinaryCreativeScenesAreNotHijacked(){assertFalse(ObjectLabModel.requested("Crea una escena con un círculo rojo que representa el sol en una historia."));assertFalse(ObjectLabModel.requested("Crea una escena con un círculo de amigos."));assertFalse(ObjectLabModel.requested("Crea una escena con dos figuras en el bosque."));}
 @Test public void explicitMalformedLabStillGuidesWithoutGenericFallthrough(){assertTrue(ObjectLabModel.requested("Laboratorio de objetos: un círculo y consulta mis recuerdos"));assertNull(ObjectLabModel.request("Laboratorio de objetos: un círculo y consulta mis recuerdos"));}
 @Test public void twoColorsSameShapeAndNoGenericClaim(){assertNotNull(ObjectLabModel.request("Crea una escena con un círculo rojo y un círculo azul."));assertTrue(NaturalObjectRequest.explicitGeometryAction("Gira el cuadrado 45 grados."));assertFalse(NaturalObjectRequest.explicitGeometryAction("¿Puedes explicar cómo se gira un cuadrado?"));assertFalse(NaturalObjectRequest.explicitGeometryAction("Dibuja un cuadrado."));}
}
