package salve.core.reading;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class ArchivedStoryNoticeTest {
 @Test public void twoTitlesAskWithoutGuessing(){
  String s=ArchivedStoryNotice.clarify(Arrays.asList("La guía del archivo","La guía de los árboles"));assertTrue(s.contains("La guía del archivo"));assertTrue(s.contains("La guía de los árboles"));assertFalse(s.contains("Bryan"));
 }
 @Test public void summaryIsNotOriginalOrAuthorProof(){
  String s=ArchivedStoryNotice.missing("El invierno","Un viaje por el bosque.");assertTrue(s.contains("no encuentro ahora el texto original"));assertTrue(s.contains("Según el resumen"));assertTrue(s.contains("No puedo confirmar quién"));
  assertTrue(ArchivedStoryNotice.missing("El invierno",null).contains("No quiero inventar"));
 }
 @Test public void compareOnlyOnExplicitPlural(){
  assertTrue(ArchivedStoryNotice.compare("Compara ambas obras"));assertTrue(ArchivedStoryNotice.compare("las dos historias"));assertFalse(ArchivedStoryNotice.compare("¿Quién te contó ese cuento?"));
 }
 @Test public void boundsAndSanitization(){
  String s=ArchivedStoryNotice.clarify(Arrays.asList("A\nB".repeat(100),"C"));assertFalse(s.contains("\n"));assertTrue(s.length()<250);assertEquals("",ArchivedStoryNotice.clarify(Collections.singletonList("A")));
 }
}
