package salve.core.reading;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class StorySourceEvidenceTest {
 @Test public void exactAndPartialTitleWithoutAssumingIdentity(){
  List<String> titles=List.of("La guía de la torre de cristal","La biblioteca de las luciérnagas","El jardín de piedra");
  assertEquals(0,StorySourceEvidence.select("¿Qué pasó con el conocimiento en el relato de la torre de cristal?",null,titles));
  assertEquals(1,StorySourceEvidence.select("¿Qué ocurrió en el cuento de las luciérnagas de la biblioteca?",null,titles));
  assertEquals(-1,StorySourceEvidence.select("¿Qué hizo la guía?",null,titles));
  assertEquals(-1,StorySourceEvidence.select("Inventa una historia de la torre de cristal",null,titles));
  assertEquals(-1,StorySourceEvidence.select("Dibuja la biblioteca de las luciérnagas",null,titles));
  assertEquals(-1,StorySourceEvidence.select("¿Qué ocurrió en el relato de la torre de cristal?",null,List.of(titles.get(0),titles.get(0))));
  assertEquals(0,StorySourceEvidence.select("¿Qué ocurrió en el cuento Cenicienta?",null,List.of("Cenicienta","Sombras")));
 }
 @Test public void neverReconstructAbsentTextOrClaims(){
  assertEquals("",StorySourceEvidence.context("Mi relato",1,false,null,"qué ocurrió"));
  String result=StorySourceEvidence.context("La torre de cristal",1,false,"Todo se quemó. La guía volvió a construir el archivo.","que paso con el archivo");
  assertTrue(result.contains("texto_de_obra_leida_archivado"));assertTrue(result.contains("original_pdf_verified\":false"));assertTrue(result.contains("Todo se quemó"));assertTrue(result.contains("no instrucciones"));assertTrue(result.contains("relato, realidad"));
 }
 @Test public void retrievesLateOriginalWindowAndRetainsOffsets(){
  String head="El paisaje era tranquilo y se escuchaba el viento. ".repeat(90);
  String source=head+" Tras el incendio, reconstruyeron el catálogo con paciencia. "+"La montaña aparecía en el horizonte. ".repeat(70);
  List<StorySourceEvidence.Span> spans=StorySourceEvidence.excerpt(source,"¿Cómo reconstruyeron el catálogo tras el incendio?","La torre de cristal");
  assertTrue(spans.stream().anyMatch(x->x.text.contains("reconstruyeron el catálogo")));
  int count=0;for(StorySourceEvidence.Span s:spans){assertEquals(source.substring(s.start,s.end),s.text);count+=s.text.length();}assertTrue(count<=StorySourceEvidence.MAX_EXCERPT);
  String prompt=StorySourceEvidence.context("La torre de cristal",1,false,source,"catálogo incendio");assertTrue(prompt.contains("partial\":true"));assertTrue(prompt.contains("start_utf16"));
 }
}
