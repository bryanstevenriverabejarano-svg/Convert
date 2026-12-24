package salve.sketch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import salve.core.text.FastText;

/**
 * Busca imágenes de referencia en Wikimedia Commons (libres, sin clave) para que Salve pueda
 * dibujar algo que no conoce: «dibuja un cochinillo» → busca el término (también en inglés, vía
 * Wikipedia), prefiere dibujos vectoriales (líneas limpias) y, si no hay, fotos.
 *
 * Sólo construye URLs y lee las respuestas JSON; la descarga la hace quien implementa {@link Http}.
 * La consulta lleva únicamente el nombre del objeto, nunca datos personales.
 */
public final class ImageReferenceSearch {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(File|Archivo|Openverse|Wikipedia \\w+):\\s*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("\\.[A-Za-z0-9]{2,4}$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[0-9.]+");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\.(local|localhost|lan|home|internal|intranet|corp|arpa|test|invalid)$");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("^(File|Archivo):");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("\\s*\\(.*\\)$");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\.(png|jpe?g)$");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("[{}]");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile(".*\\b(skull|skeleton|anatomy|range|distribution|track|footprint|cr[aá]neo|esqueleto|huella)\\b.*");
    private static final java.util.regex.Pattern REGEX_10 = java.util.regex.Pattern.compile("(?i)^\\s*(a|an|the|of|de|del)\\s+");
    private static final java.util.regex.Pattern REGEX_11 = java.util.regex.Pattern.compile("[\\r\\n\"«»]+");
    private static final java.util.regex.Pattern REGEX_12 = java.util.regex.Pattern.compile("(?i)^(un|una|unos|unas|el|la|los|las)\\s+");

    public interface Http { byte[] get(String url, int maxBytes) throws IOException; }

    public static final class Candidate {
        public final String title, imageUrl, pageUrl;
        public final boolean drawing;
        /** De dónde viene («Wikimedia Commons», «Google Imágenes»…), para contarlo con honestidad. */
        public final String source;
        /** Imagen ya vista en la ventana (miniatura de Google): no se vuelve a descargar. */
        final byte[] bytes;
        /** Posición de la miniatura en la ventana en directo para señalarla; -1 si no está en pantalla. */
        public final int screenIndex;
        Candidate(String title, String imageUrl, String pageUrl, boolean drawing) {
            this(title, imageUrl, pageUrl, drawing, sourceOf(title, imageUrl), null, -1);
        }
        private Candidate(String title, String imageUrl, String pageUrl, boolean drawing, String source, byte[] bytes, int screenIndex) {
            this.title=safeTitle(title);this.imageUrl=imageUrl;this.pageUrl=publicHttps(pageUrl)?pageUrl:""; this.drawing = drawing;
            this.source = source; this.bytes = bytes; this.screenIndex = screenIndex;
        }
        /**
         * Miniatura que Salve está viendo en Google Imágenes dentro de la ventana en directo. Su
         * identificador es una huella de la imagen, no la imagen, para no repetirla al mejorar.
         * @param alt texto alternativo que Google da a la miniatura
         */
        public static Candidate fromScreen(String alt, byte[] bytes, String pageUrl, int screenIndex) {
            if(bytes==null||bytes.length==0||bytes.length>MAX_BYTES||screenIndex<0||screenIndex>1024)throw new IllegalArgumentException("Miniatura fuera de presupuesto");
            String title = alt == null || alt.trim().isEmpty() ? "miniatura " + (screenIndex + 1) : safeTitle(alt);
            boolean drawing = title.toLowerCase(Locale.ROOT).matches(".*" + DRAWING_WORDS + ".*");
            return new Candidate(title, "google-imagenes:" + fingerprint(bytes), pageUrl == null ? "" : pageUrl, drawing,
                    "Google Imágenes", bytes.clone(), screenIndex);
        }
        /** La misma referencia, pero ya sabiendo (por lo que vio) si es un dibujo. */
        public Candidate seenAs(boolean isDrawing) {
            return new Candidate(title, imageUrl, pageUrl, isDrawing, source, bytes, screenIndex);
        }
        public boolean fromScreen() { return bytes != null; }
        /** Nombre legible del archivo («Pig icon»). */
        public String label() {
            return REGEX_2.matcher(REGEX_1.matcher(title).replaceFirst("")).replaceFirst("").replace('_', ' ');
        }
    }

    /** Palabras que dicen que una imagen es un dibujo y no una foto. */
    static final String DRAWING_WORDS = "\\b(dibujos?|drawings?|silhouette|silueta|outline|line ?art|lineart|clip ?art|icon[oa]?s?"
            + "|sketch|boceto|contorno|vector|vectorial|ilustraci[oó]n|illustration|para colorear|coloring|colouring|cartoon"
            + "|caricatura)\\b";

    static String sourceOf(String title, String imageUrl) {
        if (title != null && title.startsWith("Openverse")) return "Openverse";
        if (title != null && title.startsWith("Wikipedia")) return "Wikipedia";
        return imageUrl != null && imageUrl.startsWith("google-imagenes:") ? "Google Imágenes" : "Wikimedia Commons";
    }

    static String fingerprint(byte[] bytes) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12; i++) hex.append(String.format(Locale.ROOT, "%02x", d[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static final String COMMONS = "https://commons.wikimedia.org/w/api.php";
    private static final String UNSUITABLE = "(?i).*\\b(map|mapa|flag|bandera|coat of arms|escudo|logo\\w*|logotip\\w*|wordmark|brand(?:ing)?|trademark|"
            + "diagram|diagrama|chart|gr[aá]fico|locator|blank|template|plantilla|stamp|sello|text|signature|firma|qr|seal|emblem)\\b.*";

    private static final int MAX_BYTES=3_000_000,MAX_RESULTS=20,MAX_JSON=400_000;
    private final Http http;
    private final ThreadLocal<java.util.concurrent.atomic.AtomicBoolean> searchActive=new ThreadLocal<>();
    private byte[] boundedGet(String url,int max)throws IOException{
        java.util.concurrent.atomic.AtomicBoolean active=searchActive.get();
        if(Thread.currentThread().isInterrupted()||(active!=null&&!active.get()))throw new IOException("Consulta cancelada");
        if(!publicHttps(url)||max<1||max>MAX_BYTES)throw new IOException("Solicitud fuera de límites");
        byte[] body=http.get(url,max);
        if(Thread.currentThread().isInterrupted()||(active!=null&&!active.get()))throw new IOException("Consulta cancelada");
        if(body==null||body.length>max)throw new IOException("Respuesta fuera de presupuesto");
        return body;
    }
    private static String safeTitle(String value){if(value==null)return "";return value.substring(0,Math.min(256,value.length())).replaceAll("[\\p{Cntrl}]+"," ").trim();}


    public ImageReferenceSearch(Http http) { this.http = http; }

    /** Por qué fuente empezar («commons», «wikipedia», «openverse»): lo decide su laboratorio de habilidades. */
    private volatile String first = "commons";

    public ImageReferenceSearch startWith(String source) {
        first = "wikipedia".equals(source) || "openverse".equals(source) ? source : "commons";
        return this;
    }

    /** Hasta {@code max} referencias: primero dibujos vectoriales, luego fotos. */
    public List<Candidate> search(String subject, int max) throws IOException {
        return search(subject, null, max, null);
    }

    /**
     * Busca primero siluetas y dibujos de línea (su forma se reconoce con pocas líneas), luego dibujos
     * vectoriales cualesquiera y por último fotos.
     * @param englishHint nombre en inglés que ella pensó (si Wikipedia no da traducción)
     * @param exclude URLs ya usadas para este objeto: al mejorar un dibujo no repite la misma referencia
     */
    public synchronized List<Candidate> search(String subject, String englishHint, int max, java.util.Collection<String> exclude)
            throws IOException {
        log.clear();if(max<=0||Thread.currentThread().isInterrupted())return new ArrayList<>();max=Math.min(max,MAX_RESULTS);
        String es=withoutRequestWords(clean(subject));if(!queryTerm(es))return new ArrayList<>();
        // «improved gorilla»: la petición («mejóralo») no es parte del objeto y estropea la búsqueda.
        String hint = englishHint == null ? "" : withoutRequestWords(clean(englishHint));
        String main=queryTerm(hint)?hint:es;
        Set<String> seen = new java.util.HashSet<>();
        if(exclude!=null){int count=0;for(String item:exclude){if(count++>=1000)break;if(item!=null&&item.length()<=2048)seen.add(item);}}
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(budgetMs);
        java.util.concurrent.atomic.AtomicBoolean active=new java.util.concurrent.atomic.AtomicBoolean(true);
        // Todas las fuentes a la vez: una que tarda o no responde ya no bloquea a las demás.
        List<Query> wave = new ArrayList<>();
        wave.add(new Query("es→en", () -> {
            String en = englishTerm(es);
            return en == null ? java.util.Collections.<Candidate>emptyList() : commons(en + " filetype:drawing", 8);
        }));
        wave.add(new Query("silueta", () -> commons(main + " silhouette filetype:drawing", 6)));
        wave.add(new Query("line art", () -> commons(main + " line art filetype:drawing", 6)));
        wave.add(new Query("dibujos", () -> commons(main + " filetype:drawing", 8)));
        wave.add(new Query("fotos", () -> commons(main + " filetype:bitmap", 6)));
        wave.add(new Query("commons simple", () -> commonsList(main, 6)));
        wave.add(new Query("wikipedia en", () -> wikipediaImage("en", main)));
        wave.add(new Query("wikipedia es", () -> wikipediaImage("es", es)));
        wave.add(new Query("openverse", () -> openverse(main, 8)));
        if (!hint.isEmpty() && !hint.equals(es)) wave.add(new Query("dibujos es", () -> commons(es + " filetype:drawing", 6)));
        // Prioridad al juntar resultados: la fuente que mejor le ha funcionado (su laboratorio) va primero;
        // después siluetas y dibujos de línea, dibujos, fotos y el resto.
        List<Query> order = new ArrayList<>(wave);
        if ("wikipedia".equals(first) || "openverse".equals(first))
            order.sort((x, y) -> Boolean.compare(!x.name.startsWith(first), !y.name.startsWith(first)));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(
                Math.min(PARALLEL, wave.size()), r -> { Thread t = new Thread(r, "salve-referencias"); t.setDaemon(true); return t; });
        IOException last = null;
        List<Candidate> out = new ArrayList<>();
        try {
            for(Query q:wave)q.future=pool.submit(()->{searchActive.set(active);try{if(!active.get()||Thread.currentThread().isInterrupted())throw new IOException("Consulta cancelada");return q.call.call();}finally{searchActive.remove();}});
            for (Query q : order) {
                long left=java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
                try {
                    List<Candidate> found = left <= 0 && !q.future.isDone() ? null
                            : q.future.get(Math.max(1, left), java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (found == null) { note(q.name + ": sin tiempo"); continue; }
                    addAll(out, seen, found, max);
                } catch (java.util.concurrent.TimeoutException slow) {
                    note(q.name + ": no respondió en " + (budgetMs / 1000) + " s");
                    last = new IOException("las fuentes de imágenes no respondieron a tiempo");
                } catch (java.util.concurrent.ExecutionException failed) {
                    Throwable cause = failed.getCause();
                    note(q.name+": respuesta no disponible");last=new IOException("Una fuente no respondió con datos utilizables");
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();throw new IOException("Consulta cancelada");
                }
            }
        } finally {active.set(false);for(Query q:wave)if(q.future!=null)q.future.cancel(true);pool.shutdownNow();}
        if (out.isEmpty() && last != null) throw last; // sin red o todo caído: que se sepa
        return out;
    }

    /** Peticiones simultáneas y presupuesto total de la búsqueda. */
    static final int PARALLEL = 5;
    private volatile long budgetMs = 28_000;

    /** Para pruebas o redes muy lentas. */
    public ImageReferenceSearch budget(long ms) { budgetMs=Math.max(1000,Math.min(28_000,ms)); return this; }

    private interface Source { List<Candidate> get() throws IOException; }

    private static final class Query {
        final String name;
        final java.util.concurrent.Callable<List<Candidate>> call;
        java.util.concurrent.Future<List<Candidate>> future;
        Query(String name, Source source) { this.name = name; this.call = source::get; }
    }

    private void addAll(List<Candidate> out, Set<String> seen, List<Candidate> found, int max) {
        for (Candidate c : found) {
            if (out.size() >= max) return;
            if (seen.add(c.imageUrl)) out.add(c);
        }
    }

    /** Descarga la imagen de una referencia, de cualquier servidor público por HTTPS. */
    public byte[] download(Candidate c, int maxBytes) throws IOException {
        if(Thread.currentThread().isInterrupted())throw new IOException("Consulta cancelada");
        if(maxBytes<=0||maxBytes>MAX_BYTES)throw new IOException("Presupuesto inválido");
        if(c!=null&&c.bytes!=null){
            if (c.bytes.length > maxBytes) throw new IOException("Demasiado grande");
            byte[] copy=c.bytes.clone();
            if(Thread.currentThread().isInterrupted())throw new IOException("Consulta cancelada");
            return copy; // ya la vio en la ventana: no pide nada a nadie
        }
        if (c == null || !allowedImage(c.imageUrl)) throw new IOException("Origen no permitido");
        return boundedGet(c.imageUrl,maxBytes);
    }

    /** Miniatura de Commons por nombre de archivo: redirige a upload.wikimedia.org. */
    private static final String FILE_PATH = "https://commons.wikimedia.org/wiki/Special:FilePath/";

    /**
     * ¿Se puede pedir esta imagen? Cualquier servidor público por HTTPS: no importa de dónde venga,
     * sino si cumple con lo pedido (eso lo deciden el calco y su mirada). Solo se cierra la puerta a
     * direcciones de la red de casa o del propio móvil, que una respuesta ajena no debe poder tocar.
     */
    static boolean allowedImage(String url) {
        if(!publicHttps(url))return false;
        try{java.net.URI uri=new java.net.URI(url);if("commons.wikimedia.org".equalsIgnoreCase(uri.getHost())&&uri.getPath().startsWith("/wiki/Special:FilePath/")){
            String name=uri.getPath().substring("/wiki/Special:FilePath/".length());
            return !name.isEmpty()&&name.length()<=200&&!name.equals(".")&&!name.equals("..")&&!name.contains("/")&&!name.contains("\\")&&!name.contains("%")&&!name.matches(".*[\\p{Cntrl}].*")&&"width=480".equals(uri.getQuery());
        }return true;}catch(java.net.URISyntaxException bad){return false;}
    }

    /** HTTPS a un nombre de dominio público: ni IPs escritas a mano, ni localhost, ni nombres de red local. */
    public static boolean publicHttps(String url) {
        if (url == null || url.length() > 2048) return false;
        try {
            java.net.URI uri = new java.net.URI(url);
            String host = uri.getHost();
            if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))return false;
            host = host.toLowerCase(Locale.ROOT);
            if(host.endsWith(".")||host.startsWith("[")||REGEX_3.matcher(host).matches()||!host.contains(".")||host.length()>253)return false; // IPs y nombres sueltos
            return !REGEX_4.matcher(host).matches();
        } catch (java.net.URISyntaxException bad) { return false; }
    }

    /** ¿Esta dirección IP es de la red de casa o del propio móvil? (para filtrar lo que resuelve el DNS) */
    public static boolean privateAddress(java.net.InetAddress address) {
        if(address==null||address.isLoopbackAddress()||address.isSiteLocalAddress()||address.isLinkLocalAddress()||address.isAnyLocalAddress()||address.isMulticastAddress())return true;
        byte[] b=address.getAddress();
        if(b.length==4){
            int x=b[0]&255,y=b[1]&255,z=b[2]&255;
            return x==0||x>=224||(x==100&&(y&0xc0)==64)||(x==192&&((y==0&&z<=2)||(y==88&&z==99)))
                ||(x==198&&(y==18||y==19||(y==51&&z==100)))||(x==203&&y==0&&z==113);
        }
        if(b.length==16){
            int x=b[0]&255,y=b[1]&255,z=b[2]&255,w=b[3]&255;
            return (x&0xe0)!=0x20||(x==0x20&&y==2)||(x==0x20&&y==1&&((z==0&&w==0)||(z==0x0d&&w==0xb8)));
        }
        return true;
    }

    /**
     * La miniatura que da la API, venga del servidor que venga, si se puede pedir por HTTPS
     * («//…» y «http://…» se pasan a https). Si no (vacía, red local, rara) → null.
     */
    static String wikimediaThumb(String thumb) {
        if (thumb == null) return null;
        String t = thumb.trim();
        if (t.startsWith("//")) t = "https:" + t;
        else if (t.startsWith("http://")) t = "https://" + t.substring(7);
        return publicHttps(t) && !t.contains("..") ? t : null;
    }

    /** «File:Gorilla silhouette.svg» → su miniatura de 480 px, sin depender de que la API traiga {@code thumburl}. */
    static String filePathThumb(String title) {
        String name = title == null ? "" : REGEX_5.matcher(title).replaceFirst("").trim().replace(' ', '_');
        if(name.isEmpty()||name.length()>200||name.contains("/")||name.contains("\\")||name.contains("%")||name.matches(".*[\\p{Cntrl}].*"))return null;
        return FILE_PATH + encode(name).replace("+", "%20") + "?width=480";
    }

    /** Nombre del artículo de Wikipedia en inglés para el término español (Commons está sobre todo en inglés). */
    String englishTerm(String es) throws IOException {
        String json = text(boundedGet(esWikipediaUrl(es), 200_000));
        return parseEnglishTitle(json);
    }

    List<Candidate> commons(String query, int limit) throws IOException {
        try {
            String body = text(boundedGet(commonsUrl(query, limit), 400_000));
            StringBuilder why = new StringBuilder();
            List<Candidate> found = parseCommons(body, why);
            note("«" + query.replace(" filetype:", " ·") + "»: " + found.size() + why
                    + (found.isEmpty() && why.length() == 0 ? snippet(body) : ""));
            return found;
        } catch (IOException error) {
            note("«" + query.replace(" filetype:", " ·") + "»: error de consulta");
            throw error;
        }
    }

    private final List<String> log = java.util.Collections.synchronizedList(new ArrayList<>());
    private void note(String message){java.util.concurrent.atomic.AtomicBoolean active=searchActive.get();if(active!=null&&!active.get())return;synchronized(log){if(log.size()<64)log.add(safeTitle(message));}}

    /** Principio de una respuesta vacía: dice si fue un error, un límite o de verdad nada. */
    static String snippet(String body) {
        String t=body==null?"":body.trim();
        if (t.isEmpty()) return " (respuesta vacía)";
        if (t.startsWith("{\"batchcomplete\"") && t.length() < 40) return "";
        if(t.toLowerCase(Locale.ROOT).contains("too many requests"))return " (límite de solicitudes)";return " (respuesta sin resultados utilizables)";
    }

    /** Commons en dos pasos (lista de archivos y luego sus miniaturas), por si la búsqueda combinada falla. */
    List<Candidate> commonsList(String term, int limit) throws IOException {
        String body = text(boundedGet(COMMONS + "?action=query&format=json&formatversion=2&list=search&srnamespace=6&srlimit="
                + limit + "&srsearch=" + encode(term), 300_000));
        List<String> titles = new ArrayList<>();
        try {
            JsonObject q = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("query");
            if(q!=null)for(JsonElement e:q.getAsJsonArray("search")){if(titles.size()>=20)break;String title=e.getAsJsonObject().get("title").getAsString();if(title.length()<=200&&title.startsWith("File:"))titles.add(title);}
        } catch (RuntimeException malformed) { /* sin resultados */ }
        if (titles.isEmpty()) { note("Commons lista «" + term + "»: 0" + snippet(body)); return new ArrayList<>(); }
        StringBuilder why = new StringBuilder();
        List<Candidate> found = parseCommons(text(boundedGet(COMMONS + "?action=query&format=json&formatversion=2"
                + "&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=480&titles=" + encode(String.join("|", titles)), 300_000)), why);
        note("Commons lista «" + term + "»: " + found.size() + why);
        return found;
    }

    /** La imagen principal del artículo de Wikipedia («Gorilla» → su foto). */
    List<Candidate> wikipediaImage(String lang, String term) throws IOException {
        String body = text(boundedGet("https://" + lang + ".wikipedia.org/w/api.php?action=query&format=json&formatversion=2"
                + "&prop=pageimages&piprop=thumbnail&pithumbsize=480&redirects=1&titles=" + encode(term), 200_000));
        List<Candidate> out = new ArrayList<>();
        try {
            JsonObject q = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("query");
            if(q!=null)for(JsonElement p:q.getAsJsonArray("pages")){if(out.size()>=MAX_RESULTS)break;
                JsonObject page = p.getAsJsonObject();
                if (!page.has("thumbnail")) continue;
                String url = page.getAsJsonObject("thumbnail").get("source").getAsString();
                if (!publicHttps(url)) continue;
                out.add(new Candidate("Wikipedia " + lang + ": " + page.get("title").getAsString(), url,
                        "https://" + lang + ".wikipedia.org/wiki/" + page.get("title").getAsString().replace(' ', '_'),
                        url.toLowerCase(Locale.ROOT).contains(".svg")));
            }
        } catch (RuntimeException malformed) { /* sin imagen */ }
        note("Wikipedia " + lang + " «" + term + "»: " + out.size() + (out.isEmpty() ? snippet(body) : ""));
        return out;
    }

    /** Openverse: buscador de imágenes con licencia libre (sin clave). Sólo usa sus miniaturas. */
    List<Candidate> openverse(String term, int limit) throws IOException {
        String body = text(boundedGet("https://api.openverse.org/v1/images/?page_size=" + limit + "&q=" + encode(term), 300_000));
        List<Candidate> out = new ArrayList<>();
        try {
            JsonArray results = JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("results");
            if(results!=null)for(JsonElement e:results){if(out.size()>=MAX_RESULTS)break;
                JsonObject r = e.getAsJsonObject();
                String thumb = r.has("thumbnail") && !r.get("thumbnail").isJsonNull() ? r.get("thumbnail").getAsString() : null;
                if (!allowedImage(thumb)) continue;
                String title = r.has("title") && !r.get("title").isJsonNull() ? r.get("title").getAsString() : term;
                if (title.matches(UNSUITABLE)) continue;
                String page = r.has("foreign_landing_url") && !r.get("foreign_landing_url").isJsonNull()
                        ? r.get("foreign_landing_url").getAsString() : "";
                out.add(new Candidate("Openverse: " + title, thumb, page, false));
            }
        } catch (RuntimeException malformed) { /* sin resultados */ }
        note("Openverse «" + term + "»: " + out.size() + (out.isEmpty() ? snippet(body) : ""));
        return out;
    }

    /** Qué buscó y cuántas imágenes dio cada búsqueda (para contárselo a Bryan si falla). */
    public String diagnostic() { synchronized (log) { return String.join("; ", log); } }

    static String esWikipediaUrl(String es) {
        return "https://es.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrlimit=1"
                + "&prop=langlinks&lllang=en&gsrsearch=" + encode(es);
    }

    static String commonsUrl(String query, int limit) {
        return COMMONS + "?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrlimit="
                + Math.max(1, Math.min(20, limit)) + "&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=480&gsrsearch=" + encode(query);
    }

    static String parseEnglishTitle(String json) {
        if(json==null||json.length()>MAX_JSON)return null;
        try{
            JsonObject query = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("query");
            if (query == null) return null;
            for (JsonElement p : query.getAsJsonArray("pages")) {
                JsonArray links = p.getAsJsonObject().getAsJsonArray("langlinks");
                if (links == null) continue;
                for (JsonElement l : links) {
                    JsonObject link = l.getAsJsonObject();
                    if ("en".equals(link.get("lang").getAsString()) && link.has("title"))
                        {String translated=clean(REGEX_6.matcher(link.get("title").getAsString()).replaceAll(""));return queryTerm(translated)?translated:null;}
                }
            }
        } catch (RuntimeException malformed) { /* respuesta inesperada: sin traducción */ }
        return null;
    }

    static List<Candidate> parseCommons(String json) { return parseCommons(json, null); }

    /**
     * Archivos de una búsqueda de Commons. Si un archivo llega sin {@code imageinfo} o sin miniatura
     * (pasa cuando Commons corta el lote o no generó el tamaño pedido), no se pierde: se pide su
     * miniatura por nombre. Cada página se lee por separado: una rara ya no tira el lote entero.
     * @param why si no es null, cuenta por qué se descartó cada archivo (para el diagnóstico)
     */
    static List<Candidate> parseCommons(String json, StringBuilder why) {
        List<Candidate> out = new ArrayList<>();
        if(json==null||json.length()>MAX_JSON)return out;
        java.util.Map<String, Integer> dropped = new java.util.LinkedHashMap<>();
        int recovered = 0, foreign = 0;
        try {
            JsonObject query = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("query");
            if (query == null) return out;
            List<JsonObject> pages = new ArrayList<>();
            JsonElement all = query.get("pages");
            if (all != null && all.isJsonArray()) for (JsonElement p : all.getAsJsonArray()) { if (p.isJsonObject()) pages.add(p.getAsJsonObject()); }
            else if (all != null && all.isJsonObject()) for (java.util.Map.Entry<String, JsonElement> p : all.getAsJsonObject().entrySet())
                if (p.getValue().isJsonObject()) pages.add(p.getValue().getAsJsonObject()); // formatversion=1
            pages.sort((a, b) -> Integer.compare(index(a), index(b)));
            for(JsonObject page:pages){if(out.size()>=MAX_RESULTS)break;
                try {
                    String title = text(page, "title");
                    if (title.isEmpty() || page.has("missing")) { count(dropped, "sin archivo"); continue; }
                    if (title.matches(UNSUITABLE)) { count(dropped, "mapa/logo/texto"); continue; }
                    JsonObject i = null;
                    JsonElement info = page.get("imageinfo");
                    if (info != null && info.isJsonArray() && info.getAsJsonArray().size() > 0
                            && info.getAsJsonArray().get(0).isJsonObject()) i = info.getAsJsonArray().get(0).getAsJsonObject();
                    String mime = i == null ? "" : text(i, "mime");
                    String thumb = i == null ? "" : text(i, "thumburl");
                    String lower = title.toLowerCase(Locale.ROOT);
                    boolean svg = mime.startsWith("image/svg") || (mime.isEmpty() && lower.endsWith(".svg"));
                    boolean raster = mime.equals("image/png") || mime.equals("image/jpeg")
                            || (mime.isEmpty() && REGEX_7.matcher(lower).matches());
                    if (!svg && !raster) { count(dropped,"formato no permitido"); continue; }
                    String given = thumb;
                    thumb = wikimediaThumb(thumb);
                    if (thumb != null && !thumb.startsWith("https://upload.wikimedia.org/")) foreign++;
                    if (thumb == null) {
                        // Sin miniatura utilizable: se pide la del archivo a Commons por su nombre.
                        thumb = filePathThumb(title);
                        if (thumb == null) { count(dropped, "sin miniatura"); continue; }
                        recovered++;
                    }
                    String pageUrl = i == null ? "" : text(i, "descriptionurl");
                    out.add(new Candidate(title, thumb, pageUrl, svg));
                } catch (RuntimeException odd) { count(dropped, "página rara"); }
            }
        } catch (RuntimeException malformed) { count(dropped, "respuesta no JSON"); }
        if (why != null) {
            if (recovered > 0) why.append(" (").append(recovered).append(" sin miniatura válida en la API, pedidas por nombre)");
            if (foreign > 0) why.append(" (").append(foreign).append(" de otro servidor)");
            if (!dropped.isEmpty()) why.append(" [descartados: ").append(REGEX_8.matcher(dropped.toString()).replaceAll("").replace("=", "×")).append("]");
        }
        return out;
    }

    private static int index(JsonObject page) {
        JsonElement i = page.get("index");
        try { return i != null && i.isJsonPrimitive() ? i.getAsInt() : 99; } catch (RuntimeException odd) { return 99; }
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static void count(java.util.Map<String, Integer> map, String reason) { map.merge(reason, 1, Integer::sum); }

    /**
     * Puntuación de un trazado como referencia: líneas claras y en cantidad razonable; los dibujos
     * vectoriales ganan a las fotos. 0 = no sirve.
     */
    public static float score(Candidate candidate, ImageTracer.Result traced) {
        if(candidate==null||traced==null||!traced.isUsable())return 0;
        int strokes = traced.strokes.size();
        if (strokes > 220) return 0; // casi todo ruido o texto
        float s = Math.min(strokes, 25) / 25f + Math.min(1f, (traced.geometry.lines + traced.geometry.curves) / 20f);
        if (strokes > 65) s *= .6f; // se puede quedar con los contornos largos, pero vale menos
        if (strokes < 2) s *= .5f;
        if (candidate.drawing) s *= 1.6f;
        String title = candidate.title.toLowerCase(Locale.ROOT);
        if (title.matches(".*" + DRAWING_WORDS + ".*")) s *= 1.35f;
        if (REGEX_9.matcher(title).matches()) s *= .3f;
        return s;
    }

    /**
     * Se queda con los contornos más largos (la forma del objeto) y descarta el detalle menudo: una
     * foto de un gorila da cientos de bordes de pelo; su silueta está en los más largos.
     */
    public static ImageTracer.Result focus(ImageTracer.Result traced, int maxStrokes) {
        if(traced==null)return null;if(maxStrokes<1||maxStrokes>220)throw new IllegalArgumentException("Límite de trazos inválido");if(traced.strokes.size()<=maxStrokes)return traced;
        List<float[]> sorted = new ArrayList<>(traced.strokes);
        sorted.sort((a, b) -> Float.compare(length(b), length(a)));
        java.util.Set<float[]> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        keep.addAll(sorted.subList(0, maxStrokes));
        List<float[]> kept = new ArrayList<>();
        for (float[] s : traced.strokes) if (keep.contains(s)) kept.add(s); // conserva el orden de trazado
        float aspect=ImageTracer.aspectOf(kept,traced.aspect);
        return new ImageTracer.Result(kept,aspect,ImageTracer.geometryForStrokes(kept,aspect));
    }

    private static float length(float[] s) {
        float d = 0;
        for (int i = 2; i + 1 < s.length; i += 2) d += (float) Math.hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1]);
        return d;
    }

    /** Palabras de la petición, no del objeto: «gorila mejorado», «improved gorilla drawing». */
    private static final java.util.regex.Pattern REQUEST_WORDS = java.util.regex.Pattern.compile(
            "\\b(improved|improve|better|enhanced|refined|detailed|nicer|prettier|realistic|version"
            + "|mejorad[oa]s?|mejor|mejora|detallad[oa]s?|bonit[oa]s?|realista|versi[oó]n)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    static String withoutRequestWords(String term) {
        if (term == null) return "";
        String t = FastText.collapseSpaces(REGEX_10.matcher(REQUEST_WORDS.matcher(term).replaceAll(" ")).replaceAll(" ")).trim();
        return t.isEmpty() ? term.trim() : t; // si no queda nada, mejor la palabra original que nada
    }

    private static boolean queryTerm(String term){return term!=null&&term.length()>=1&&term.length()<=60&&term.matches("[\\p{L}][\\p{L} \\x27-]{0,59}");}
    static String clean(String subject) {
        if(subject==null||subject.length()>256)return "";
        String s = REGEX_12.matcher(REGEX_11.matcher(subject).replaceAll(" ").trim()).replaceFirst("").trim();
        s = s.length() > 60 ? s.substring(0, 60).trim() : s;
        return s.toLowerCase(Locale.ROOT);
    }

    private static String encode(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new IllegalStateException(impossible); }
    }

    private static String text(byte[] body) { return body == null ? "" : new String(body, StandardCharsets.UTF_8); }
}
