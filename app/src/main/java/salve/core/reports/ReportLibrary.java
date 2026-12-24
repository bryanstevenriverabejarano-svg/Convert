package salve.core.reports;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * La biblioteca de informes de Salve: cada PDF lleva al lado una ficha (.json) con título, tipo y un
 * resumen, para verlos como una lista ordenada en vez de nombres de archivo. Los PDF antiguos sin
 * ficha siguen apareciendo, con la fecha sacada de su nombre. Solo java.io: se prueba en la JVM.
 */
public final class ReportLibrary {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^Categoría:\\s*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("\\.pdf$");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9 ]+");

    public enum Category {
        CODE("Mi código"), RESEARCH("Investigación"), SLEEP("Sueño"), CHAT("Pedido en el chat"),
        JOURNAL("Registro"), OTHER("Otros");
        public final String label;
        Category(String label) { this.label = label; }
    }

    public static final class Entry {
        public final File pdf;
        public final String title, preview;
        public final Category category;
        public final long createdAt;
        /** La mejora concreta que el informe propone para su código («MEJORA PARA MI CÓDIGO»), o "". */
        public final String improvement;
        Entry(File pdf, String title, Category category, String preview, long createdAt) {
            this(pdf, title, category, preview, createdAt, "");
        }
        Entry(File pdf, String title, Category category, String preview, long createdAt, String improvement) {
            this.pdf = pdf; this.title = title; this.category = category; this.preview = preview; this.createdAt = createdAt;
            this.improvement = improvement == null ? "" : improvement;
        }
    }

    private ReportLibrary() { }

    private static final Pattern STAMP = Pattern.compile("informe-(\\d{10,})\\.pdf");

    /** Título, tipo y resumen a partir del texto con el que se generó el PDF. */
    public static Entry describe(File pdf, String body, long createdAt) {
        String text = body == null ? "" : body.replace("\r\n", "\n").trim();
        String[] lines = text.split("\n");
        String first = lines.length > 0 ? lines[0].trim() : "";
        String second = lines.length > 1 ? lines[1].trim() : "";
        String title;
        Category category;
        if (first.startsWith("INFORME AUTÓNOMO DE SALVE")) {
            String cat = REGEX_1.matcher(second).replaceFirst("");
            String n = normalize(cat);
            category = n.contains("investig") ? Category.RESEARCH : n.contains("sueno") ? Category.SLEEP : Category.OTHER;
            title = cat.isEmpty() ? "Informe autónomo" : cat;
        } else if (first.startsWith("INFORME DE SALVE:")) {
            category = Category.JOURNAL;
            title = "Tarea: " + first.substring("INFORME DE SALVE:".length()).trim();
        } else if (first.startsWith("INFORME DE SALVE")) {
            title = second.isEmpty() ? "Informe de Salve" : second;
            String n = normalize(title);
            category = n.contains("codigo") || n.contains("parche") ? Category.CODE : Category.CHAT;
        } else {
            title = first.isEmpty() ? "Informe" : cut(first, 80);
            category = Category.OTHER;
        }
        return new Entry(pdf, cut(title, 90), category, preview(lines), createdAt,
                salve.core.selfpr.EvolutionSignals.improvementOf(analysisOnly(text)));
    }

    private static String analysisOnly(String text) {
        int evidence = text.indexOf("\nEVIDENCIA REGISTRADA\n");
        return evidence >= 0 ? text.substring(0, evidence) : text;
    }

    /** Lo primero con contenido después de la cabecera y del aviso de «Estado». */
    static String preview(String[] lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 2; i < lines.length && sb.length() < 220; i++) {
            String l = lines[i].trim();
            if (l.isEmpty() || l.startsWith("Estado:") || l.startsWith("Fuente:") || l.equals(l.toUpperCase(Locale.ROOT)) && l.length() < 60)
                continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(l);
        }
        return cut(sb.toString(), 200);
    }

    public static File metaFile(File pdf) {
        return new File(pdf.getParentFile(), REGEX_2.matcher(pdf.getName()).replaceFirst(".json"));
    }

    private static final int MAX_META_BYTES = 16 * 1024;
    private static final int MAX_REPORT_CHARS = 100_000;
    private static final String V2 = "informe-v2-";
    private static final long MAX_PDF_BYTES = 64L * 1024 * 1024;

    private static byte[] metaBytes(Entry entry) throws java.io.IOException {
        JsonObject o = new JsonObject();
        o.addProperty("title", cut(entry.title, 90));
        o.addProperty("category", entry.category.name());
        o.addProperty("preview", cut(entry.preview, 200));
        o.addProperty("created", entry.createdAt);
        o.addProperty("state", "confirmed");
        if (!entry.improvement.isEmpty()) o.addProperty("improvement", cut(entry.improvement, 1000));
        byte[] bytes = o.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_META_BYTES) throw new java.io.IOException("Ficha demasiado grande");
        return bytes;
    }

    /** Ficha atómica para informes antiguos; no modifica el PDF. */
    public static boolean writeMeta(Entry entry) {
        java.nio.file.Path stage = null;
        try {
            File dest = metaFile(entry.pdf);
            if (!safeParent(entry.pdf) || !regularOrMissing(dest)
                    || !Files.isRegularFile(entry.pdf.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false;
            stage = Files.createTempFile(dest.getParentFile().toPath(), ".meta-", ".part");
            Files.write(stage, metaBytes(entry));
            Files.move(stage, dest.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception ignored) {
            salve.core.SafeLog.w("Salve/Informes", "No se guardaron los datos del informe", ignored);
            return false;
        } finally { removeStage(stage); }
    }

    /** Publica PDF y ficha juntos lógicamente: la ficha primero, el PDF visible al final.
     * En un cierre abrupto solo puede quedar una ficha huérfana que list() nunca muestra.
     * Los archivos anteriores no se sustituyen. */
    public static File publish(File directory, File generated, String body, java.util.function.BooleanSupplier current)
            throws java.io.IOException {
        return publish(directory, generated, body, current, () -> java.util.UUID.randomUUID().toString(), ReportLibrary::metaBytes);
    }

    interface MetaEncoder { byte[] encode(Entry entry) throws java.io.IOException; }

    static synchronized File publish(File directory, File generated, String body, java.util.function.BooleanSupplier current,
            java.util.function.Supplier<String> ids, MetaEncoder encode) throws java.io.IOException {
        if (directory == null || generated == null || body == null || body.trim().isEmpty()
                || body.length() > MAX_REPORT_CHARS || current == null || !current.getAsBoolean())
            throw new java.io.IOException("Informe inválido o cancelado");
        if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Biblioteca inaccesible");
        if (!directory.isDirectory() || Files.isSymbolicLink(directory.toPath())
                || !Files.isRegularFile(generated.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || generated.length() < 5 || generated.length() > MAX_PDF_BYTES)
            throw new java.io.IOException("PDF provisional inválido");
        try (java.io.InputStream in = Files.newInputStream(generated.toPath())) {
            if (in.read() != '%' || in.read() != 'P' || in.read() != 'D' || in.read() != 'F' || in.read() != '-')
                throw new java.io.IOException("Archivo no PDF");
        }
        String id = ids.get();
        if (id == null || !id.matches("[0-9a-f-]{36}")) throw new java.io.IOException("ID inválido");
        File pdf = new File(directory, V2 + id + ".pdf");
        File meta = metaFile(pdf);
        if (Files.exists(pdf.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || Files.exists(meta.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new java.io.IOException("Identificador de informe ya usado");
        java.nio.file.Path stagePdf = null, stageMeta = null;
        boolean metaCommitted = false, committed = false;
        try {
            stagePdf = Files.createTempFile(directory.toPath(), ".report-", ".pdf.part");
            stageMeta = Files.createTempFile(directory.toPath(), ".report-", ".json.part");
            Files.copy(generated.toPath(), stagePdf, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            if (Files.size(stagePdf) != generated.length()) throw new java.io.IOException("Copia incompleta");
            byte[] metadata = encode.encode(describe(pdf, body, System.currentTimeMillis()));
            if (metadata == null || metadata.length == 0 || metadata.length > MAX_META_BYTES)
                throw new java.io.IOException("Ficha inválida");
            Files.write(stageMeta, metadata);
            if (!current.getAsBoolean()) throw new java.io.IOException("Informe cancelado");
            Files.move(stageMeta, meta.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            metaCommitted = true;
            if (!current.getAsBoolean()) throw new java.io.IOException("Informe cancelado");
            Files.move(stagePdf, pdf.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            committed = true;
            return pdf;
        } finally {
            removeStage(stagePdf);
            removeStage(stageMeta);
            if (metaCommitted && !committed) removeStage(meta.toPath());
        }
    }

    private static void removeStage(java.nio.file.Path stage) {
        if (stage != null) try { Files.deleteIfExists(stage); } catch (java.io.IOException ignored) { }
    }

    private static boolean safeParent(File pdf) {
        return pdf != null && pdf.getParentFile() != null
                && !Files.isSymbolicLink(pdf.getParentFile().toPath());
    }
    private static boolean regularOrMissing(File file) {
        java.nio.file.Path path = file.toPath();
        return !Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS);
    }
    private static String textField(JsonObject o, String key, String fallback) throws java.io.IOException {
        if (!o.has(key)) return fallback;
        com.google.gson.JsonElement e=o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
            throw new java.io.IOException("Campo de ficha inválido");
        return e.getAsString();
    }
    public static Entry read(File pdf) {
        if (!safeParent(pdf) || !Files.isRegularFile(pdf.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
        long created = pdf.lastModified();
        Matcher m = STAMP.matcher(pdf.getName());
        if (m.matches()) try { created = Long.parseLong(m.group(1)); } catch (NumberFormatException ignored) { }
        File meta = metaFile(pdf);
        if (meta.isFile() && !Files.isSymbolicLink(meta.toPath())) {
            try {
                if (meta.length() <= 0 || meta.length() > MAX_META_BYTES) throw new java.io.IOException("Ficha fuera de límite");
                byte[] bytes;
                try (java.io.InputStream in = Files.newInputStream(meta.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    java.io.ByteArrayOutputStream bounded = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[1024]; int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (bounded.size() + n > MAX_META_BYTES) throw new java.io.IOException("Ficha fuera de límite");
                        bounded.write(buffer, 0, n);
                    }
                    bytes = bounded.toByteArray();
                }
                JsonObject o = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
                if (pdf.getName().startsWith(V2) && !"confirmed".equals(textField(o,"state","")))
                    throw new java.io.IOException("Ficha no confirmada");
                Category c = Category.OTHER;
                try { c = Category.valueOf(textField(o,"category","OTHER")); } catch (IllegalArgumentException ignored) { }
                long cardCreated = created;
                if (o.has("created")) {
                    com.google.gson.JsonElement e = o.get("created");
                    if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
                        throw new java.io.IOException("Fecha inválida");
                    cardCreated = e.getAsBigDecimal().longValueExact();
                    if (cardCreated < 0) throw new java.io.IOException("Fecha inválida");
                }
                String title=textField(o,"title","");
                if(title.trim().isEmpty()) throw new java.io.IOException("Título inválido");
                return new Entry(pdf, cut(title, 90), c,
                        cut(textField(o,"preview",""), 200), cardCreated,
                        cut(textField(o,"improvement",""), 1000));
            } catch (Exception broken) { /* ficha rota: como un PDF antiguo */ }
        }
        return pdf.getName().startsWith(V2) ? null : new Entry(pdf, "Informe", Category.OTHER, "", created);
    }

    /** Todos los informes, el más reciente primero; {@code only} = null para todos. */
    public static List<Entry> list(File directory, Category only) {
        List<Entry> out = new ArrayList<>();
        File[] files = directory == null || Files.isSymbolicLink(directory.toPath()) ? null : directory.listFiles((d, n) -> n.startsWith("informe-") && n.endsWith(".pdf"));
        if (files != null) for (File f : files) {
            if (!f.isFile() || Files.isSymbolicLink(f.toPath())) continue;
            Entry e = read(f);
            if (e != null && (only == null || e.category == only)) out.add(e);
        }
        out.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        return out;
    }

    /** Borra el PDF y su ficha. */
    public static boolean delete(Entry entry) {
        if (entry == null || !safeParent(entry.pdf)) return false;
        File meta = metaFile(entry.pdf);
        if (!entry.pdf.getName().startsWith("informe-") || !entry.pdf.getName().endsWith(".pdf")
                || !regularOrMissing(entry.pdf) || !regularOrMissing(meta)) return false;
        try {
            Files.deleteIfExists(entry.pdf.toPath());
            Files.deleteIfExists(meta.toPath());
            return true;
        } catch (java.io.IOException | RuntimeException failed) { return false; }
    }

    // ───────── pedirlo hablando: «abre tu biblioteca», «registro de ejecución ábrelo» ─────────

    public static final String TAB_LIBRARY = "biblioteca", TAB_EXECUTION = "ejecucion";
    private static final Pattern OPEN_LIBRARY = Pattern.compile(
            "^(?:salve )?(?:(?:abre|abreme|abrir|ver|muestra|muestrame|ensename|ensenanos|quiero ver|ir a) )?"
            + "(?:la |el |tu |tus |mi |mis |los |las )?(?:biblioteca(?: de informes| de pdf)?|informes(?: pdf)?|pdfs?(?: de (?:mejoras|informes))?)"
            + "(?: (?:abrela|abrelos|abrelo|abre(?:la|los|lo)?|por favor|porfa))*$");
    private static final Pattern OPEN_JOURNAL = Pattern.compile(
            "^(?:salve )?(?:(?:abre|abreme|abrir|ver|muestra|muestrame|ensename) )?(?:el |tu |las )?"
            + "(?:registro de ejecucion|notas de esta tarea|notas de la tarea)"
            + "(?: (?:abrelo|abrela|abre(?:lo|la)?|por favor|porfa))*$");

    /** {@link #TAB_LIBRARY}, {@link #TAB_EXECUTION} o null si no es una orden de abrir. */
    public static String openRequest(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        String raw = input.trim();
        if (raw.startsWith("\"") || raw.startsWith("«") || raw.startsWith("“")
                || raw.startsWith("‘") || raw.startsWith("'") || raw.startsWith("`")
                || raw.indexOf('?') >= 0 || raw.indexOf('¿') >= 0
                || input.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT)) return null;
        String s = FastText.collapseSpaces(REGEX_3.matcher(normalize(input)).replaceAll(" ")).trim();
        if (OPEN_LIBRARY.matcher(s).matches()) return TAB_LIBRARY;
        if (OPEN_JOURNAL.matcher(s).matches()) return TAB_EXECUTION;
        return null;
    }

    static String normalize(String s) {
        return FastText.fold(s);
    }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "…" : s; }
}
