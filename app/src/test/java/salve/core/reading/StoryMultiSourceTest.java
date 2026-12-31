package salve.core.reading;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class StoryMultiSourceTest {
 @Test public void actualObservedDuplicateAnchorRetainsBothSources(){
  List<String> titles=Arrays.asList("El polvo de los siglos flotaba","Salve La guia de la Torre de Babel","La Guía de Babel (1)");
  assertEquals(Arrays.asList(1,2),StorySourceEvidence.selectCandidates("Que recuerdas del cuento de Babel y de la persona que te lo conto?","El polvo de los siglos flotaba",titles));
 }
 @Test public void uniqueLongTitleStillWins(){
  List<String> titles=Arrays.asList("El viaje de Atlas","Atlas y su mar","El guardián de los siglos");
  assertEquals(Collections.singletonList(0),StorySourceEvidence.selectCandidates("Que recuerdas del cuento El viaje de Atlas?",null,titles));
 }
 @Test public void lowercaseProperAnchorAndDifferentDomains(){
  List<String> titles=Arrays.asList("El atlas de las aves","La misión de Nébula","Nébula y los espejos");
  assertEquals(Arrays.asList(1,2),StorySourceEvidence.selectCandidates("Que recuerdas del relato de nebula?","El atlas de las aves",titles));
 }
 @Test public void twoCompetingNamedCuesAreNotSilentlyMerged(){
  List<String> titles=Arrays.asList("El viaje de Atlas","Atlas y su mar","La misión de Nébula");
  assertTrue(StorySourceEvidence.selectCandidates("Que recuerdas del cuento de Atlas y del cuento de Nébula?",null,titles).isEmpty());
 }
 @Test public void moreThanTwoCandidatesNeverArbitrarilyTruncated(){
  assertTrue(StorySourceEvidence.selectCandidates("Que recuerdas del cuento de Atlas?",null,Arrays.asList("El viaje de Atlas","Atlas y su mar","Atlas vuelve")).isEmpty());
 }
 @Test public void ordinaryStoriesAndCreativeRequestsUnaffected(){
  List<String> titles=Arrays.asList("La guía de Babel","Babel y sus secretos");
  assertTrue(StorySourceEvidence.selectCandidates("Inventa una historia de Babel",null,titles).isEmpty());
  assertTrue(StorySourceEvidence.selectCandidates("Que es Babel?",null,titles).isEmpty());
  assertTrue(StorySourceEvidence.selectCandidates("Que recuerdas del relato de la niña?",null,titles).isEmpty());
 }
 @Test public void boundedExcerptsKeepSourceOffsetAndSeparateEvidence(){
  String source="Texto inicial. ".repeat(80)+"La biblioteca fue reconstruida tras el incendio. "+"Texto final. ".repeat(90);
  List<StorySourceEvidence.Span> spans=StorySourceEvidence.excerpt(source,"biblioteca incendio","Obra A",500);
  int sum=0;boolean hit=false;
  for(StorySourceEvidence.Span p:spans){sum+=p.text.length();assertEquals(source.substring(p.start,p.end),p.text);hit|=p.text.contains("biblioteca");}
  assertTrue(hit);assertTrue(sum<=500);
  String a=StorySourceEvidence.context("Obra A",1,false,source,"biblioteca incendio",500), b=StorySourceEvidence.context("Obra B",2,true,"Otra obra, otro desenlace.","biblioteca incendio",500);
  assertTrue(a.contains("Obra A"));assertFalse(a.contains("Obra B"));assertTrue(b.contains("Obra B"));assertTrue((a+b).length()<2500);
 }
}