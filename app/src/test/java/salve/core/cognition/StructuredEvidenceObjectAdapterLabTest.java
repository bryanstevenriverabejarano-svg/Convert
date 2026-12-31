package salve.core.cognition;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.LongSupplier;
import salve.core.scene.ObjectLab;
import static salve.core.cognition.StructuredEvidenceReceiptLab.*;
public class StructuredEvidenceObjectAdapterLabTest {
 private static Snapshot receipt(ObjectLab.Engine engine,LongSupplier owner){
  long stamp=owner.getAsLong(),rev=engine.revision();if(stamp<=0)return null;
  List<Field> fields=new ArrayList<>();
  for(ObjectLab.Node node:engine.snapshot()){
   fields.add(new Field(node.id,"color",node.color.name()));
   fields.add(new Field(node.id,"x",Integer.toString(node.x)));
   fields.add(new Field(node.id,"y",Integer.toString(node.y)));
   fields.add(new Field(node.id,"rotation",Integer.toString(node.rotation)));
   fields.add(new Field(node.id,"scale",Integer.toString(node.scale)));
   fields.add(new Field(node.id,"visible",Boolean.toString(node.visible)));
  }
  if(fields.isEmpty()||owner.getAsLong()!=stamp||engine.revision()!=rev)return null;
  return new Snapshot("lab-scene",rev,stamp,10,Origin.OBSERVED_TOOL,Kind.OBSERVATION,true,true,fields);
 }
 @Test public void actualObjectLabReceiptsRejectGuessAndStaleArtifact(){
  AtomicLong owner=new AtomicLong(100);
  ObjectLab.Spec spec=ObjectLab.Spec.parse("LAB1\nO BALL CIRCLE - RED 250 250 0 70 ON\nO BOX RECT - BLUE 700 700 0 80 ON",Collections.emptyList());assertNotNull(spec);
  ObjectLab.Engine engine=new ObjectLab.Engine(spec,()->owner.get()==100);
  Snapshot a=receipt(engine,owner::get);assertNotNull(a);
  Proposal correct=new Proposal(a.source,a.revision,a.digest(),"BALL","color","RED");
  Proposal wrong=new Proposal(a.source,a.revision,a.digest(),"BALL","color","BLUE");
  assertTrue(validate(List.of(a),correct,owner::get).isPresent());assertTrue(validate(List.of(a),wrong,owner::get).isEmpty());
  ObjectLab.Receipt moved=engine.touch(engine.revision(),ObjectLab.Gesture.DRAG,250,250,400,400);
  assertEquals(ObjectLab.Outcome.APPLIED,moved.outcome);
  Snapshot b=receipt(engine,owner::get);assertNotNull(b);assertTrue(b.revision>a.revision);
  assertTrue(validate(List.of(b),correct,owner::get).isEmpty());
  Proposal position=new Proposal(b.source,b.revision,b.digest(),"BALL","x","400");
  assertTrue(validate(List.of(b),position,owner::get).isPresent());
  owner.set(0);assertNull(receipt(engine,owner::get));assertTrue(validate(List.of(b),position,owner::get).isEmpty());
 }
}
