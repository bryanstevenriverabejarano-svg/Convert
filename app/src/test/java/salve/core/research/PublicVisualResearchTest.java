package salve.core.research;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import salve.core.WikipediaResearchClient;
import static org.junit.Assert.*;

public class PublicVisualResearchTest {
    @Test public void boundedRasterCandidatesDoNotExecutePageMarkupOrUsePrivateDestinations() {
        List<PublicWebImage> found = PublicWebImage.extract(
                "<script><img src='/bad.png' alt='Geología'></script>"
                + "<img src='http://example.org/http.png' alt='Geología'>"
                + "<img src='https://127.0.0.1/a.png' alt='Geología'>"
                + "<img src='/signed.png?token=abc' alt='Geología'>"
                + "<img src='/icon.png' alt='Logo' width='16'>"
                + "<img src='/drawing.svg' alt='Geología'>"
                + "<img src='/rocks.jpg' alt='Rocas volcánicas' width='500'>",
                "https://example.org/article");
        assertEquals(1, found.size());
        assertEquals("https://example.org/rocks.jpg", found.get(0).imageUrl);
        assertEquals("Rocas volcánicas", found.get(0).alt);
        assertNull(PublicWebImage.publicRasterUrl("https://example.org/a.png?x-amz-signature=secret"));
        assertFalse(PublicWebImage.validRaster("image/svg+xml", new byte[20]));
    }
    @Test public void articleImagesAreNotCrowdedOutByGlobalNavigation() {
        StringBuilder nav = new StringBuilder("<header><nav>");
        for (int i = 0; i < 20; i++) nav.append("<img src='/news").append(i)
                .append(".jpg' alt='Noticia de tecnología'>");
        nav.append("</nav></header><main><article><img src='/moon.jpg' alt='Imagen de la Luna contra un fondo negro'>")
                .append("</article></main>");
        List<PublicWebImage> found = PublicWebImage.extract(nav.toString(), "https://example.org/article");
        assertEquals(1, found.size());
        assertEquals("https://example.org/moon.jpg", found.get(0).imageUrl);
        assertEquals(1, PublicWebImage.extract("<nav><img src='/promo.png' alt='Promoción'></nav>"
                + "<div><img src='/real.jpg' alt='La Luna'></div>", "https://example.org/article").size());
    }
    @Test public void choosesBoundedResponsiveThumbnailInsteadOfOriginal() {
        List<PublicWebImage> found = PublicWebImage.extract(
                "<img src='/original.jpg' srcset='/small.jpg 320w, /medium.jpg 768w, /large.jpg 2000w' alt='Glaciar'>",
                "https://example.org/article");
        assertEquals(1, found.size());
        assertEquals("https://example.org/medium.jpg", found.get(0).imageUrl);
        assertNull(PublicWebImage.publicRasterUrl("https://example.org/a.png?sig=private"));
    }
    @Test public void visualResearchRequiresExplicitRequestAndTopicalSource() {
        String request = "Investiga por qué se forman los glaciares. Analiza una imagen pública de un glaciar con tus ojos.";
        WikipediaResearchClient.Page unrelated = new WikipediaResearchClient.Page(
                "https://example.org/grammar", "Desde es una preposición", 200, 200, "Desde");
        unrelated.images.addAll(PublicWebImage.extract("<img src='/some.png' alt='Desde'>", unrelated.url));
        WikipediaResearchClient.Page page = new WikipediaResearchClient.Page(
                "https://example.net/glaciares", "Los glaciares se forman por capas de nieve.", 200, 300, "Glaciares");
        page.images.addAll(PublicWebImage.extract("<img src='/ice.jpg' alt='Glaciares en una montaña'>", page.url));
        assertNull(PublicVisualResearch.select("Explica los glaciares", Arrays.asList(unrelated,page), Collections.emptyList()));
        assertNull(PublicVisualResearch.select(request, Collections.singletonList(unrelated), Collections.emptyList()));
        PublicVisualResearch.Selection picked = PublicVisualResearch.select(request, Arrays.asList(unrelated,page), Collections.emptyList());
        assertNotNull(picked);
        assertEquals(page.url, picked.page.url);
        assertFalse(picked.textValidated);
        PublicVisualResearch.Selection verified = PublicVisualResearch.select(request, Arrays.asList(page),
                Collections.singletonList(new PublicResearchCoordinator.Source(1,page.url,page.text)));
        assertTrue(verified.textValidated);
    }
    @Test public void directUrlDoesNotReplaceTopicWithItsHostName() {
        String q = "Investiga https://example.org/article. Analiza una imagen pública de glaciares.";
        WikipediaResearchClient.Page page = new WikipediaResearchClient.Page(
                "https://example.org/article", "Los glaciares son masas de hielo", 200, 300, "Glaciares");
        page.images.addAll(PublicWebImage.extract("<img src='/ice.jpg' alt='Glaciares de montaña'>", page.url));
        assertNotNull(PublicVisualResearch.select(q, Collections.singletonList(page), Collections.emptyList()));
    }
    @Test public void personLookupAndNegativeVisualRequestsDoNotEnableImageFetch() {
        assertFalse(PublicVisualResearch.requested("Busca información de Mireya Prado y analiza una foto"));
        assertFalse(PublicVisualResearch.requested("Investiga los glaciares; no analices imagen alguna"));
        assertFalse(PublicVisualResearch.requested("Investiga los glaciares"));
    }
    @Test(timeout=2000) public void malformedImageTagsAreBounded() {
        assertTrue(PublicWebImage.extract("<img ".repeat(100_000), "https://example.org/").isEmpty());
    }
}
