package salve.core;

import okhttp3.*;
import org.junit.Test;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import salve.core.research.PublicWebImage;
import static org.junit.Assert.*;

public class PublicWebImageReadTest {
    private static final String PAGE = "https://example.org/article";
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a0+0AAAAASUVORK5CYII=");
    private static Response response(Request request, int code, String type, byte[] body, String location) {
        Response.Builder out = new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").header("Content-Type", type)
                .body(ResponseBody.create(body, MediaType.get(type)));
        if (location != null) out.header("Location", location);
        return out.build();
    }
    private static WikipediaResearchClient.Page candidate() {
        WikipediaResearchClient.Page page = new WikipediaResearchClient.Page(PAGE, "Geología");
        page.images.addAll(PublicWebImage.extract("<img src='/sample.png' alt='Formación geológica' width='300'>", PAGE));
        return page;
    }
    @Test public void actualFetchedCandidateReceivesBytesWithoutCredentials() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        OkHttpClient transport = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            assertNull(chain.request().header("Authorization"));
            assertNull(chain.request().header("Cookie"));
            assertEquals("https://example.org/sample.png", chain.request().url().toString());
            return response(chain.request(), 200, "image/png", PNG, null);
        }).build();
        WikipediaResearchClient.Page page = candidate();
        PublicWebImage.Raster raster = new WikipediaResearchClient(transport)
                .readPublicImage(page, page.images.get(0), () -> false);
        assertEquals(1, requests.get());
        assertEquals(PAGE, raster.pageUrl);
        assertArrayEquals(PNG, raster.bytes);
    }
    @Test public void recordedReferenceUsesOnlyExactPublicUrlAndRejectsPrivate() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        OkHttpClient transport = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            assertEquals("https://example.org/sample.png", chain.request().url().toString());
            assertNull(chain.request().header("Authorization"));
            return response(chain.request(), 200, "image/png", PNG, null);
        }).build();
        WikipediaResearchClient reader = new WikipediaResearchClient(transport);
        try { reader.readRecordedPublicImage("https://127.0.0.1/x.png", () -> false); fail(); }
        catch (IOException expected) { }
        assertEquals(0,requests.get());
        assertArrayEquals(PNG,reader.readRecordedPublicImage("https://example.org/sample.png", () -> false).bytes);
        assertEquals(1,requests.get());
    }
    @Test public void redirectToPrivateOrSignedDestinationCannotBeFetched() {
        for (String location : new String[]{"https://127.0.0.1/x.png", "https://example.org/x.png?token=abc"}) {
            AtomicInteger requests = new AtomicInteger();
            OkHttpClient transport = new OkHttpClient.Builder().addInterceptor(chain -> {
                requests.incrementAndGet();
                return response(chain.request(), 302, "text/plain", new byte[0], location);
            }).build();
            WikipediaResearchClient.Page page = candidate();
            try { new WikipediaResearchClient(transport).readPublicImage(page, page.images.get(0), () -> false); fail(); }
            catch (IOException expected) { }
            assertEquals(1, requests.get());
        }
    }
    @Test public void invalidContentAndForgedSourceAreNotAccepted() {
        AtomicInteger requests = new AtomicInteger();
        OkHttpClient transport = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            return response(chain.request(), 200, "image/png", "not a raster! 12345".getBytes(), null);
        }).build();
        WikipediaResearchClient reader = new WikipediaResearchClient(transport);
        WikipediaResearchClient.Page page = candidate(), unrelated = new WikipediaResearchClient.Page(PAGE, "x");
        try { reader.readPublicImage(unrelated, page.images.get(0), () -> false); fail(); }
        catch (IOException expected) { }
        assertEquals(0, requests.get());
        try { reader.readPublicImage(page, page.images.get(0), () -> false); fail(); }
        catch (IOException expected) { }
        assertEquals(1, requests.get());
    }
    @Test public void htmlReadingDoesNotAutomaticallyFetchImages() {
        AtomicInteger requests = new AtomicInteger();
        OkHttpClient transport = new OkHttpClient.Builder().addInterceptor(chain -> {
            requests.incrementAndGet();
            return response(chain.request(), 200, "text/html",
                    "<article>Geología<img src='/sample.png' alt='Formación geológica' /></article>".getBytes(), null);
        }).build();
        WikipediaResearchClient.ResearchBatch batch = new WikipediaResearchClient(transport).researchResult(PAGE, () -> false);
        assertEquals(1, requests.get());
        assertEquals(1, batch.pages.get(0).images.size());
    }
}
