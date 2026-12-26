package salve.core;

import android.content.Context;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import salve.core.web.*;

/** General public discovery plus actual page reads. No API key or private context in queries. */
public final class WebResearchClient extends WikipediaResearchClient {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("La fuente pública devolvió HTTP [0-9]{3}\\.");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^0-9]");

    private final Context context;
    private final SearchEngine selected;
    private final String braveKey; // clave del dueño; null si no hay
    private final boolean compareSources;
    private final boolean explanationSources;
    private static boolean asksComparison(String question) {
        String q = salve.core.text.FastText.stripMarks(java.text.Normalizer.normalize(
                question == null ? "" : question, java.text.Normalizer.Form.NFD)).toLowerCase(Locale.ROOT);
        return q.matches("(?s).*\\b(?:contrasta|contrastar|compara|comparar|dos fuentes|varias fuentes|fuentes independientes)\\b.*");
    }
    public WebResearchClient(Context context) { this(context, ""); }
    public WebResearchClient(Context context, String question) {
        this.context = context.getApplicationContext(); selected = WebSearchSettings.load(this.context, question);
        braveKey = WebSearchKeyStore.braveKey(this.context);
        compareSources = asksComparison(question);
        explanationSources=salve.core.research.ResearchSourceQuality.asksExplanation(question);
    }
    WebResearchClient(okhttp3.OkHttpClient client, SearchEngine selected) { this(client, selected, null); }
    WebResearchClient(okhttp3.OkHttpClient client, SearchEngine selected, String braveKey) {
        this(client, selected, braveKey, false);
    }
    WebResearchClient(okhttp3.OkHttpClient client, SearchEngine selected, String braveKey, boolean compareSources) {
        super(client); context = null; this.selected = selected; this.braveKey = braveKey; this.compareSources = compareSources;
        this.explanationSources=false;
    }
    @Override public ResearchBatch researchResult(String question, BooleanSupplier stopped) {
        return researchResult(question, stopped, null);
    }
    @Override public ResearchBatch researchResult(String question, BooleanSupplier stopped, java.util.function.Consumer<Page> consumer) {
        if (question == null || question.trim().isEmpty() || question.length() > MAX_QUERY_CHARS || question.contains("://"))
            return deliverPages(super.researchResult(question, stopped), stopped, consumer);
        String explicit = SearchEngine.explicitEngine(question);
        SearchEngine engine = explicit == null ? selected : new SearchEngine(explicit, "");
        String query = SearchEngine.cleanQuery(question);
        if (engine.id.equals("wikipedia")) return deliverPages(topicalBatch(query, super.researchResult(query, stopped)), stopped, consumer);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        List<Page> pages = new ArrayList<>();
        Set<String> hosts = new HashSet<>(), readUrls = new HashSet<>();
        final boolean diversify = compareSources && engine.id.equals("auto");
        int totalFailures = 0;
        List<String> attempts = new ArrayList<>();
        List<SearchEngine> choices = new ArrayList<>();
        if (engine.id.equals("auto")) {
            // Con clave propia, la API oficial va primero: no hay CAPTCHA ni HTML que adivinar.
            if (braveKey != null) choices.add(new SearchEngine("brave", ""));
            choices.add(new SearchEngine("google", "")); choices.add(new SearchEngine("bing", ""));
            choices.add(new SearchEngine("duckduckgo", ""));
        } else choices.add(engine);
        String lastUrl = "";
        try {
            for (SearchEngine candidate : choices) {
                checkSearch(stopped, deadline);
                lastUrl = candidate.url(query);
                try {
                    List<String> urls;
                    if (candidate.id.equals("brave")) {
                        if (braveKey == null) { attempts.add("brave: falta tu clave de la API (Buscadores web → Brave Search API)"); continue; }
                        Page api = readApiJson(BraveSearchApi.requestUrl(query), BraveSearchApi.KEY_HEADER, braveKey, stopped, deadline);
                        urls = BraveSearchApi.links(api.text);
                        if (urls.isEmpty()) { attempts.add("brave: sin resultados para esta consulta"); continue; }
                    } else {
                        Page document = readDocument(lastUrl, stopped, deadline);
                        if (SearchEngine.interactionRequired(document.url, document.text)) {
                            attempts.add(candidate.id + ": requiere intervención en el navegador"); continue;
                        }
                        urls = SearchEngine.links(document.text, document.url, salve.core.research.ResearchSourceQuality::candidate);
                        if (urls.isEmpty()) { attempts.add(candidate.id + ": no devolvió enlaces legibles; puede requerir JavaScript o consentimiento"); continue; }
                    }
                    int failures = 0, offTopic = 0;
                    int before = pages.size();
                    for (String url : urls) {
                        checkSearch(stopped, deadline);
                        if (pages.size() == MAX_PAGES) break;
                        if (!salve.core.research.ResearchSourceQuality.candidate(url)) { failures++; continue; }
                        if (!readUrls.add(url)) continue;
                        if (diversify && hosts.contains(host(url))) continue;
                        try {
                            Page page = readPage(url, stopped, deadline);
                            if (salve.core.research.ResearchSourceQuality.usable(page.url, page.title, page.text)) {
                                if (!salve.core.research.ResearchSourceQuality.topical(query, page.title, page.text)
                                        || (explanationSources&&salve.core.research.ResearchSourceQuality.imageCatalog(page.title,page.text))) {
                                    offTopic++; failures++; continue;
                                }
                                if (pages.stream().anyMatch(old -> old.url.equals(page.url))
                                        || diversify && hosts.contains(host(page.url))) continue;
                                pages.add(page);
                                hosts.add(host(page.url));
                                if (consumer != null) {
                                    long analysisStarted = System.nanoTime();
                                    consumer.accept(page); // Analyze now, before requesting the next link.
                                    deadline += System.nanoTime() - analysisStarted; // Model time is not network time.
                                } else if (context != null) SearchLive.reading(page.url, page.title);
                            }
                            else failures++;
                        }
                        catch (java.io.IOException failed) { failures++; }
                    }
                    totalFailures += failures;
                    if (offTopic > 0) attempts.add(candidate.id + ": " + offTopic + " páginas fuera del tema descartadas");
                    if (!pages.isEmpty() && (!diversify || hosts.size() >= 2 || pages.size() == MAX_PAGES)) {
                        String info = "Búsqueda mediante " + candidate.id + "; " + pages.size() + " páginas relacionadas leídas."
                                + (attempts.isEmpty() ? "" : " Intentos previos: " + String.join("; ", attempts));
                        remember(lastUrl, info);
                        return new ResearchBatch(totalFailures == 0 ? Status.COMPLETE : Status.PARTIAL, pages, totalFailures, info);
                    }
                    if (pages.size() > before)
                        attempts.add(candidate.id + ": busco otro dominio para contrastar");
                    else if (offTopic == 0) attempts.add(candidate.id + ": los resultados no pudieron leerse");
                } catch (java.io.IOException failed) {
                    // Our transport emits fixed messages, never credentials, response bodies or private context.
                    String reason = failed.getMessage();
                    boolean http = reason != null && REGEX_1.matcher(reason).matches();
                    if (candidate.id.equals("brave") && http)
                        attempts.add(BraveSearchApi.failure(Integer.parseInt(REGEX_2.matcher(reason).replaceAll(""))));
                    else attempts.add(candidate.id + ": " + (http ? reason : "fallo de conexión o tiempo agotado"));
                }
            }
            checkSearch(stopped, deadline);
            if (engine.id.equals("auto")) {
                ResearchBatch fallback = topicalBatch(query, super.researchResult(query, stopped));
                if (fallback.status == Status.CANCELLED) throw new CancellationException();
                for (Page page : fallback.pages) {
                    checkSearch(stopped, deadline);
                    if (pages.size() >= MAX_PAGES) break;
                    if (pages.stream().anyMatch(old -> old.url.equals(page.url))
                            || diversify && hosts.contains(host(page.url))) continue;
                    pages.add(page);
                    hosts.add(host(page.url));
                    if (consumer != null) {
                        long analysisStarted = System.nanoTime();
                        consumer.accept(page);
                        deadline += System.nanoTime() - analysisStarted;
                    }
                }
                if (!pages.isEmpty()) {
                    String info = "Búsqueda parcial; se intentó Wikipedia como respaldo. " + String.join("; ", attempts);
                    remember(lastUrl, info);
                    return new ResearchBatch(Status.PARTIAL, pages, totalFailures + attempts.size(), info);
                }
            }
            String info = String.join("; ", attempts) + ". Abre IA y cámara → Buscadores web → Abrir última búsqueda para continuar en el navegador.";
            remember(lastUrl, info);
            return new ResearchBatch(pages.isEmpty() ? Status.ERROR : Status.PARTIAL, pages, Math.max(1, totalFailures + attempts.size()), info);
        } catch (CancellationException cancelled) { return new ResearchBatch(Status.CANCELLED, pages, 0); }
        catch (SearchTimeout timeout) {
            String info = "Se agotó el tiempo de búsqueda. " + String.join("; ", attempts);
            remember(lastUrl, info); return new ResearchBatch(Status.BUDGET_EXHAUSTED, pages, attempts.size(), info);
        }
    }
    private static String host(String url) {
        try {
            String h = java.net.URI.create(url).getHost();
            if (h == null) return "";
            return h.toLowerCase(Locale.ROOT).replaceFirst("^(?:www|amp)\\.", "");
        } catch (RuntimeException invalid) { return ""; }
    }

    private ResearchBatch topicalBatch(String query, ResearchBatch batch) {
        if (batch == null || batch.status == Status.CANCELLED || batch.pages.isEmpty()) return batch;
        List<Page> accepted = new ArrayList<>();
        for (Page page : batch.pages)
            if (salve.core.research.ResearchSourceQuality.topical(query, page.title, page.text)
                    && !(explanationSources&&salve.core.research.ResearchSourceQuality.imageCatalog(page.title,page.text))) accepted.add(page);
        int omitted = batch.pages.size() - accepted.size();
        if (omitted == 0) return batch;
        return new ResearchBatch(accepted.isEmpty() ? Status.EMPTY : Status.PARTIAL,
                accepted, batch.failures + omitted, batch.diagnostic + " Resultados fuera del tema: " + omitted);
    }

    private void remember(String url, String diagnostic) { if (context != null) WebSearchSettings.lastSearch(context, url, diagnostic); }
    private static void checkSearch(BooleanSupplier stopped, long deadline) {
        if (Thread.currentThread().isInterrupted() || stopped != null && stopped.getAsBoolean()) throw new CancellationException();
        if (System.nanoTime() >= deadline) throw new SearchTimeout();
    }
    private static final class SearchTimeout extends RuntimeException { }
}
