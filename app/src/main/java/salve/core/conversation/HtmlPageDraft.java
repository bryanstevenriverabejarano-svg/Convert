package salve.core.conversation;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Static, inert HTML subset and bounded, exclusive app-local export. Never renders or executes HTML. */
public final class HtmlPageDraft {
    public static final String DIRECTORY = "html-workshop";
    private static final int MAX_BYTES = 16_384;
    private static final Pattern COMMAND = Pattern.compile(
            "^(?:salve[ ,:]+)?(?:crea|genera|escribe|programa|haz)\\s+"
            + "(?:(?:un|una)\\s+)?(?:p[aá]gina(?:\\s+web)?|archivo|documento)\\s+(?:en\\s+)?html\\s*(?::\\s*|\\s+)(\\S.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    private static final Pattern TOKEN = Pattern.compile("<[^<>]*>");
    private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9]*)([^<>]*)>");
    private static final Pattern LANG = Pattern.compile("lang\\s*=\\s*(?:\"[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8})?\"|'[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8})?')");
    private static final Pattern CHARSET = Pattern.compile("charset\\s*=\\s*(?:\"utf-8\"|'utf-8')(?:\\s*/)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern FILE = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}-[a-f0-9]{12}\\.html");
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Set<String> VOID = new HashSet<>(Arrays.asList("meta", "br", "hr"));
    private static final Set<String> BODY = new HashSet<>(Arrays.asList(
            "main","section","article","header","footer","nav","div","span","h1","h2","h3","h4","h5","h6",
            "p","ul","ol","li","dl","dt","dd","table","caption","thead","tbody","tfoot","tr","th","td",
            "strong","em","b","i","small","mark","code","pre","blockquote","br","hr","sup","sub"));
    private static final Set<String> STRUCTURAL = new HashSet<>(Arrays.asList("html","head","title","meta","body"));
    private HtmlPageDraft() { }

    public static String brief(String input) {
        if (input == null || input.length() > 900) return "";
        Matcher m = COMMAND.matcher(input.trim());
        if (!m.matches()) return "";
        String brief = m.group(1).trim();
        String folded=Normalizer.normalize(brief,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        if(folded.matches("(?s).*\\b(?:solo conversemos|solo quiero hablar|no (?:crees|generes|escribas|hagas) (?:nada|un archivo|una pagina|codigo))\\b.*")) return "";
        return brief.length() <= 800 ? brief : "";
    }

    public static boolean listRequested(String input) {
        if(input==null||input.length()>100) return false;
        String t=Normalizer.normalize(input.trim(),Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT);
        return t.matches("^(?:salve[ ,:]+)?(?:abre |muestra |muestrame |lista )?(?:mis |los )?archivos html[.!]?$");
    }

    /** Send only the explicit brief to the local model: no memories, tokens or previous conversations. */
    public static String prompt(String brief, String feedback) {
        return "Escribe el HTML original completo para este encargo: «" + brief + "». "
                + "Devuelve sólo un documento <!doctype html>, <html lang=\"es\"><head><meta charset=\"utf-8\">"
                + "<title>título</title></head><body>contenido real</body></html>. "
                + "Usa contenido original según el encargo y etiquetas semánticas h1, h2, p, main, section, article, "
                + "ul, ol, li, table, tr, td, strong, em. Cierra todas las etiquetas salvo meta, br y hr. "
                + "No uses atributos salvo lang y charset; sin scripts, estilos, vínculos, imágenes, formularios, "
                + "recursos externos, comandos ni credenciales. No incluyas explicaciones fuera del documento."
                + ((feedback == null || feedback.isEmpty()) ? "" : "\nCorrige este defecto estructural: " + feedback);
    }

    public static final class Draft {
        public final String id, title, filename, html, sha256;
        public final int bytes;
        private Draft(String id, String title, String html) {
            this.id=id; this.title=title; this.html=html;
            filename=slug(title)+"-"+id+".html";
            byte[] data=html.getBytes(StandardCharsets.UTF_8);
            bytes=data.length; sha256=digest(data);
        }
    }

    public static final class Receipt {
        public final String filename, sha256;
        public final int bytes;
        private Receipt(String filename, String sha256, int bytes) {
            this.filename=filename; this.sha256=sha256; this.bytes=bytes;
        }
    }

    public static Draft parse(String response) {
        if (response == null || response.length() > MAX_BYTES) throw invalid("Documento vacío o demasiado largo.");
        String html=response.trim();
        if (html.startsWith("```html\n") && html.endsWith("```"))
            html=html.substring(8,html.length()-3).trim();
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(html) || html.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES || CONTROL.matcher(html).find())
            throw invalid("Documento fuera de presupuesto o con caracteres de control.");
        String title=validate(html);
        return new Draft(UUID.randomUUID().toString().replace("-","").substring(0,12),title,html);
    }

    static String slug(String title) {
        String s=Normalizer.normalize(title,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-+|-+$","");
        if(s.length()>40) s=s.substring(0,40).replaceAll("-+$","");
        return s.isEmpty()?"pagina":s;
    }

    private static String validate(String html) {
        if(CONTROL.matcher(html).find()) throw invalid("Documento con caracteres de control.");
        // Deliberately strict static subset, not a browser or a general HTML sanitizer.
        // No comments, declarations, foreign namespaces, URL-bearing attributes or active elements.
        Matcher stream=TOKEN.matcher(html);
        ArrayDeque<String> stack=new ArrayDeque<>();
        StringBuilder title=new StringBuilder(),bodyText=new StringBuilder();
        boolean doctype=false,root=false,head=false,body=false,meta=false,titled=false,bodyElement=false;
        int offset=0,tags=0;
        while(stream.find()) {
            String text=html.substring(offset,stream.start());
            checkText(text,stack,title,bodyText);
            offset=stream.end();
            if(++tags>500) throw invalid("Demasiadas etiquetas.");
            String token=stream.group();
            if(token.equalsIgnoreCase("<!doctype html>") && !doctype && !root && stack.isEmpty() && tags==1) {
                doctype=true; continue;
            }
            Matcher m=TAG.matcher(token);
            if(!doctype || !m.matches()) throw invalid("Etiqueta o declaración no admitida.");
            String tag=m.group(2).toLowerCase(Locale.ROOT),attr=m.group(3).trim();
            if(!BODY.contains(tag)&&!STRUCTURAL.contains(tag)) throw invalid("Elemento no permitido en HTML estático.");
            if(!m.group(1).isEmpty()) {
                if(!attr.isEmpty()||stack.isEmpty()||!stack.pop().equals(tag))
                    throw invalid("Cierre de etiqueta incorrecto.");
                continue;
            }
            String parent=stack.peek();
            if("html".equals(tag)) {
                if(root||parent!=null||(!attr.isEmpty()&&!LANG.matcher(attr).matches())) throw invalid("Raíz html inválida.");
                root=true;
            } else if("head".equals(tag)) {
                if(!"html".equals(parent)||head||body||!attr.isEmpty()) throw invalid("Cabecera inválida.");
                head=true;
            } else if("title".equals(tag)) {
                if(!"head".equals(parent)||titled||!attr.isEmpty()) throw invalid("Título inválido.");
                titled=true;
            } else if("meta".equals(tag)) {
                if(!"head".equals(parent)||meta||!CHARSET.matcher(attr).matches()) throw invalid("Sólo se permite meta charset UTF-8.");
                meta=true;
            } else if("body".equals(tag)) {
                if(!"html".equals(parent)||!head||body||!attr.isEmpty()) throw invalid("Cuerpo inválido.");
                body=true;
            } else {
                if(!stack.contains("body")||(!attr.isEmpty()&&!(VOID.contains(tag)&&"/".equals(attr))))
                    throw invalid("Contenido fuera del cuerpo o atributo no permitido.");
                bodyElement=true;
            }
            if(!VOID.contains(tag)) {
                stack.push(tag);
                if(stack.size()>32) throw invalid("Anidación excesiva.");
            }
        }
        checkText(html.substring(offset),stack,title,bodyText);
        if(!stack.isEmpty()||!doctype||!root||!head||!body||!meta||!titled||!bodyElement
                ||title.toString().replaceAll("(?i)&nbsp;|&#160;|&#x0*a0;", " ").trim().isEmpty()||title.length()>120||bodyText.toString().replaceAll("(?i)&nbsp;|&#160;|&#x0*a0;", " ").trim().isEmpty())
            throw invalid("Faltan título, codificación, contenido o cierres del documento.");
        return title.toString().trim();
    }

    private static void checkText(String text, ArrayDeque<String> stack, StringBuilder title, StringBuilder body) {
        if(text.indexOf('<')>=0) throw invalid("Texto o etiqueta incompleta.");
        if("title".equals(stack.peek())) title.append(text);
        else if(stack.contains("body")) body.append(text);
        else if(!text.trim().isEmpty()) throw invalid("Texto fuera de título o cuerpo.");
    }

    /** Creates a fresh, exclusive file only AFTER the caller's explicit confirmation. */
    public static Receipt write(File appFiles, Draft draft) throws IOException {
        if(draft==null||!FILE.matcher(draft.filename).matches()) throw new IOException("Nombre no permitido.");
        Path dir=directory(appFiles,true),dest=dir.resolve(draft.filename).normalize();
        if(!dest.getParent().equals(dir)) throw new IOException("Destino fuera del taller.");
        boolean created=false;
        try {
            byte[] bytes=draft.html.getBytes(StandardCharsets.UTF_8);
            try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
                created=true; out.write(bytes);
            }
            Receipt receipt=new Receipt(draft.filename,draft.sha256,draft.bytes);
            read(appFiles,receipt); // actual bytes, size, hash and structural checks before claiming success
            return receipt;
        } catch(IOException | RuntimeException failed) {
            if(created) try { Files.deleteIfExists(dest); } catch(IOException ignored) { }
            if(failed instanceof IOException) throw (IOException)failed;
            throw new IOException("No se pudo verificar el archivo.",failed);
        }
    }

    /** Recent fixed-folder archive so a real file remains discoverable after process restart. */
    public static java.util.List<Receipt> list(File appFiles) throws IOException {
        if(!Files.exists(appFiles.toPath().resolve(DIRECTORY),LinkOption.NOFOLLOW_LINKS))
            return java.util.Collections.emptyList();
        Path dir=directory(appFiles,false);
        java.util.List<Path> paths=new java.util.ArrayList<>();
        try(java.nio.file.DirectoryStream<Path> entries=Files.newDirectoryStream(dir)) {
            for(Path file:entries) {
                if(FILE.matcher(file.getFileName().toString()).matches()
                        && Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) paths.add(file);
            }
        }
        paths.sort(java.util.Comparator.comparingLong(HtmlPageDraft::modified).reversed());
        java.util.List<Receipt> out=new java.util.ArrayList<>();
        for(Path file:paths) {
            if(out.size()>=8) break;
            try {
                long n=Files.size(file);
                if(n<=0||n>MAX_BYTES) continue;
                byte[] bytes=readBounded(file,MAX_BYTES);
                if(bytes.length!=n) continue;
                validate(decode(bytes));
                out.add(new Receipt(file.getFileName().toString(),digest(bytes),bytes.length));
            } catch(IOException|RuntimeException invalid) { /* don't publish a corrupt file */ }
        }
        return java.util.Collections.unmodifiableList(out);
    }

    private static long modified(Path file) {
        try { return Files.getLastModifiedTime(file,LinkOption.NOFOLLOW_LINKS).toMillis(); }
        catch(IOException unavailable) { return 0L; }
    }

    private static Path directory(File appFiles, boolean create) throws IOException {
        Path root=appFiles.toPath().toRealPath();
        Path dir=root.resolve(DIRECTORY);
        if(create&&!Files.exists(dir,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(dir);
        if(Files.isSymbolicLink(dir)||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Carpeta HTML inválida.");
        Path actual=dir.toRealPath();
        if(!actual.getParent().equals(root)) throw new IOException("Carpeta fuera del taller.");
        return actual;
    }

    private static Path receiptPath(File appFiles, Receipt receipt) throws IOException {
        if(receipt==null||receipt.filename==null||!FILE.matcher(receipt.filename).matches()||receipt.bytes<=0||receipt.bytes>MAX_BYTES)
            throw new IOException("Recibo inválido.");
        Path dir=directory(appFiles,false),file=dir.resolve(receipt.filename).normalize();
        if(!file.getParent().equals(dir)||Files.isSymbolicLink(file)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)
                ||Files.size(file)!=receipt.bytes)
            throw new IOException("Archivo HTML no disponible.");
        return file;
    }

    private static byte[] readBounded(Path file,int maximum) throws IOException {
        try(java.io.InputStream in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)) {
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
            byte[] chunk=new byte[2048]; int count;
            while((count=in.read(chunk))!=-1) {
                if(data.size()+count>maximum) throw new IOException("El archivo HTML cambió.");
                data.write(chunk,0,count);
            }
            return data.toByteArray();
        }
    }

    private static byte[] checkedBytes(Path file, Receipt receipt) throws IOException {
        byte[] bytes=readBounded(file,receipt.bytes);
        if(bytes.length!=receipt.bytes||!digest(bytes).equals(receipt.sha256))
            throw new IOException("El archivo HTML cambió.");
        try { validate(decode(bytes)); }
        catch(IllegalArgumentException invalid) { throw new IOException("HTML no válido.",invalid); }
        return bytes;
    }

    public static File verifiedFile(File appFiles, Receipt receipt) throws IOException {
        Path file=receiptPath(appFiles,receipt);
        checkedBytes(file,receipt);
        return file.toFile();
    }

    public static String read(File appFiles, Receipt receipt) throws IOException {
        return decode(checkedBytes(receiptPath(appFiles,receipt),receipt));
    }

    /** Restore only an exact, previously recorded receipt; no model-provided path is accepted. */
    public static Receipt restore(File appFiles, String filename, String sha256, int bytes) throws IOException {
        if(sha256==null||!sha256.matches("[a-f0-9]{64}")) throw new IOException("Huella inválida.");
        Receipt receipt=new Receipt(filename,sha256,bytes);
        verifiedFile(appFiles,receipt);
        return receipt;
    }

    private static String decode(byte[] bytes) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    private static IllegalArgumentException invalid(String reason) { return new IllegalArgumentException(reason); }
    private static String digest(byte[] bytes) {
        try {
            StringBuilder hex=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes)) hex.append(String.format(Locale.ROOT,"%02x",b&255));
            return hex.toString();
        } catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
