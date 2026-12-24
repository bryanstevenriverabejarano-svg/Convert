package salve.core;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WikipediaResearchClientTest {
    private final WikipediaResearchClient client = new WikipediaResearchClient();

    @Test
    public void extractsAtMostThreeHttpsUrls() {
        List<String> urls = client.extractUrls("Lee https://a.org/uno, https://b.org/dos "
                + "https://c.org/tres y https://d.org/cuatro");
        assertEquals(3, urls.size());
        assertEquals("https://a.org/uno", urls.get(0));
    }

    @Test
    public void removesExecutableMarkupAndLimitsText() {
        String html = "<style>secreto</style><script>alert(1)</script><p>Contenido útil</p>";
        String text = WikipediaResearchClient.extractText(html, "text/html");
        assertEquals("Contenido útil", text);
        assertFalse(text.contains("alert"));

        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 3_000; i++) longText.append('a');
        assertEquals(WikipediaResearchClient.MAX_EXTRACT_CHARS,
                WikipediaResearchClient.extractText(longText.toString(), "text/plain").length());
    }

    @Test
    public void ignoresHttpAndPrivateUrlsInQuestions() {
        List<String> urls = client.extractUrls("http://public.org/no https://127.0.0.1/no https://ok.org/si");
        assertEquals(1, urls.size());
        assertTrue(urls.get(0).contains("ok.org"));
    }

    @Test public void cancellationAndInvalidDestinationAreReportedBeforeNetwork() {
        assertEquals(WikipediaResearchClient.Status.CANCELLED,
                client.researchResult("https://example.org/", () -> true).status);
        assertEquals(WikipediaResearchClient.Status.ERROR,
                client.researchResult("https://127.0.0.1/private", () -> false).status);
        assertEquals(WikipediaResearchClient.Status.ERROR,
                client.researchResult("http://example.org/unsupported", () -> false).status);
    }

    @Test public void publicHyperlinksAreBoundedResolvedAndDeduplicated() {
        List<String> links = WikipediaResearchClient.extractLinks("<a href='/next?a=1&amp;b=2'>one</a>"
                + "<a href='/next?a=1&amp;b=2'>duplicate</a><a href='javascript:alert(1)'>bad</a>"
                + "<a href='https://127.0.0.1/private'>private</a>", "https://example.org/base");
        assertEquals(1, links.size()); assertEquals("https://example.org/next?a=1&b=2", links.get(0));
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 30; i++) many.append("<a href='/").append(i).append("'>next</a>");
        assertEquals(12, WikipediaResearchClient.extractLinks(many.toString(), "https://example.org/").size());
    }
    @Test(timeout = 2000) public void malformedTagsCannotCauseUnboundedLinkScanning() {
        assertTrue(WikipediaResearchClient.extractLinks("<a ".repeat(100_000), "https://example.org/").isEmpty());
    }
    @Test public void unclosedExecutableMarkupIsNotPresentedAsVisibleText() {
        assertEquals("Texto", WikipediaResearchClient.extractText("<p>Texto</p><script>neverRun()", "text/html"));
    }
    @Test public void inactiveMarkupCannotBecomeVisibleEvidence() {
        assertEquals("Texto",WikipediaResearchClient.extractText("<script><article>FICTICIO</article></script><p>Texto</p>","text/html"));
        assertTrue(WikipediaResearchClient.extractLinks("<script><a href='https://example.org/falso'>x</a></script>","https://example.org/").isEmpty());
    }
    @Test public void numericExcerptAndLateCancellationAreNotSuccess() throws Exception {
        assertTrue(WikipediaResearchClient.wikipediaPages("{\"query\":{\"pages\":[{\"index\":1,\"extract\":42,\"fullurl\":\"https://es.wikipedia.org/wiki/x\"}]}}",200,80).isEmpty());
        java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean();
        WikipediaResearchClient.ResearchBatch batch=new WikipediaResearchClient.ResearchBatch(WikipediaResearchClient.Status.COMPLETE,java.util.Collections.singletonList(new WikipediaResearchClient.Page("https://example.org/a","x")),0);
        assertEquals(WikipediaResearchClient.Status.CANCELLED,WikipediaResearchClient.deliverPages(batch,cancel::get,p->cancel.set(true)).status);
    }
}
