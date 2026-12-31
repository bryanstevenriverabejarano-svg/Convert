package salve.core.research;
import org.junit.Test;
import static org.junit.Assert.*;

public class CommonsExactPhotoTest {
 private static final String PAGE="{\"query\":{\"redirects\":[{\"from\":\"Iguana\",\"to\":\"Iguana (género)\"}],\"pages\":[{\"ns\":0,\"title\":\"Iguana (género)\",\"fullurl\":\"https://es.wikipedia.org/wiki/Iguana_(g%C3%A9nero)\",\"pageimage\":\"Iguana_test.jpg\",\"thumbnail\":{\"source\":\"https://thumb.wikimedia.org/wikipedia/commons/thumb/a/ab/Iguana_test.jpg/640px-Iguana_test.jpg?utm_source=es.wikipedia.org\",\"width\":640,\"height\":480}}]}}";
 private static final String ATTR="{\"query\":{\"pages\":[{\"ns\":6,\"title\":\"File:Iguana test.jpg\",\"imageinfo\":[{\"mime\":\"image/jpeg\",\"descriptionurl\":\"https://commons.wikimedia.org/wiki/File:Iguana_test.jpg\",\"extmetadata\":{\"LicenseShortName\":{\"value\":\"CC BY-SA 4.0\"},\"LicenseUrl\":{\"value\":\"https://creativecommons.org/licenses/by-sa/4.0\"},\"Artist\":{\"value\":\"<span>Fictional test author</span>\"}}}]}]}}";
 @Test public void actualDisplayOnlySubjectAndScope(){
  assertEquals("iguana",PublicVisualResearch.exactPhotoSubject("Muestra una foto real de una iguana."));
  assertEquals("Martín pescador",PublicVisualResearch.exactPhotoSubject("Muéstrame una fotografía de un Martín pescador"));
  assertNull(PublicVisualResearch.exactPhotoSubject("Muestra una foto de mi casa"));
  assertNull(PublicVisualResearch.exactPhotoSubject("Analiza la foto de una iguana"));
  assertNull(PublicVisualResearch.exactPhotoSubject("Muéstrame una foto de una iguana y explica su dieta"));
  assertNull(PublicVisualResearch.exactPhotoSubject("Muestra una foto de https://example.com"));
 }
 @Test public void exactRedirectAndCompleteAttribution(){
  CommonsExactPhoto.Photo item=CommonsExactPhoto.parsePage("Iguana",PAGE);assertNotNull(item);assertEquals("Iguana_test.jpg",item.file);assertTrue(item.thumbnail.contains("thumb.wikimedia.org"));
  CommonsExactPhoto.Attribution a=CommonsExactPhoto.parseAttribution(item,ATTR);assertNotNull(a);assertEquals("Fictional test author",a.author);assertEquals("CC BY-SA 4.0",a.license);assertEquals("https://creativecommons.org/licenses/by-sa/4.0/",a.licenseUrl);
  assertNull(CommonsExactPhoto.parsePage("Ajeno",PAGE));assertNull(CommonsExactPhoto.parsePage("Iguana",PAGE.replace("\"height\":480","\"height\":4096")));
 }
 @Test public void malformedHostSubjectImageAndAttributionAreRejected(){
  assertNull(CommonsExactPhoto.pageApi("https://evil.example/",640));assertNull(CommonsExactPhoto.pageApi("Iguana & action=edit",640));assertNull(CommonsExactPhoto.sourceApi("../private.jpg"));
  assertNull(CommonsExactPhoto.parsePage("Iguana",PAGE.replace("thumb.wikimedia.org","thumb.wikimedia.org.example.net")));
  assertNull(CommonsExactPhoto.parsePage("Iguana",PAGE.replace("https://thumb.wikimedia.org","http://thumb.wikimedia.org")));
  assertNull(CommonsExactPhoto.parsePage("Iguana",PAGE.replace("utm_source=","token=")));
  assertNull(CommonsExactPhoto.parsePage("Iguana",PAGE.replace("640px-Iguana_test.jpg","640px-Other.jpg")));
  CommonsExactPhoto.Photo item=CommonsExactPhoto.parsePage("Iguana",PAGE);assertNotNull(item);
  assertNull(CommonsExactPhoto.parseAttribution(item,ATTR.replace("Fictional test author","")));
  assertNull(CommonsExactPhoto.parseAttribution(item,ATTR.replace("creativecommons.org","creativecommons.org.example.net")));
  assertNull(CommonsExactPhoto.parseAttribution(item,ATTR.replace("/licenses/by-sa/4.0","/licenses/by/4.0")));
  assertNull(CommonsExactPhoto.parseAttribution(item,ATTR.replace("image/jpeg","image/svg+xml")));
  assertNull(CommonsExactPhoto.parseAttribution(item,ATTR.replace("File:Iguana_test.jpg","File:Other.jpg")));
 }
}
