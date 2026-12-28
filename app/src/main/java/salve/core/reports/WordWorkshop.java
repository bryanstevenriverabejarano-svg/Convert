package salve.core.reports;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;
import java.util.zip.*;

/** Private, bounded Word workshop. Model text never grants authority or supplies paths. */
public final class WordWorkshop {
    private static final String DIRECTORY="word-workshop";
    private static final Pattern COMMAND=Pattern.compile("^(?:salve[ ,:]+)?(?:crea|genera|redacta|escribe|prepara|elabora|haz)(?:me)?\\s+(?:(?:un|una)\\s+)?(?:informe|reporte|documento|archivo)\\s+(?:en\\s+)?(?:word|docx)\\s*(?::\\s*|\\s+)(\\S.*)$", Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern FILE=Pattern.compile("informe-[a-f0-9]{12}\\.docx");
    private static final String DOC="word/document.xml";
    private static final Set<String> PARTS=new HashSet<>(Arrays.asList("[Content_Types].xml","_rels/.rels",DOC));
    private static final int MAX_BYTES=1024*1024;
    public static final String MIME=WordReportDraft.MIME;
    private WordWorkshop() {}

    public static String brief(String input) {
        if(input==null||input.length()>12000) return "";
        Matcher m=COMMAND.matcher(input.trim());
        if(!m.matches()) return "";
        String b=m.group(1).trim();
        if(b.matches("(?is).*\\b(?:solo conversemos|no (?:crees|generes|guardes|elabores) (?:nada|un archivo|un informe))\\b.*")) return "";
        return b;
    }
    public static boolean listRequested(String input) {
        return input!=null&&input.trim().matches("(?iu)^(?:salve[ ,:]+)?(?:abre |muestra |muéstrame |muestrame |lista )?(?:mis |los )?archivos (?:word|docx)[.!]?$");
    }
    public enum Route { NONE, DENIED, VOICE, LIST, DRAFT }
    public static Route route(String input, boolean fictional, boolean authorized, boolean voice) {
        boolean list=listRequested(input);
        if(!list && brief(input).isEmpty()) return Route.NONE;
        if(fictional || !authorized) return Route.DENIED;
        if(voice)return Route.VOICE;
        return list?Route.LIST:Route.DRAFT;
    }
    public static String literal(String brief) {
        Matcher m=Pattern.compile("(?is)^(?:con este texto|texto literal)\\s*:\\s*(\\S.*)$").matcher(brief);
        return m.matches()?m.group(1):null;
    }
    public static String prompt(String brief,String feedback) {
        return "Redacta un borrador de informe Word. Solo puedes usar los datos expresos del encargo, sin memoria ni referencias inventadas. "
                +"Distingue hechos facilitados, inferencias y desconocidos. No consultes fuentes, no ejecutes comandos ni incluyas datos nuevos como hechos. "
                +"Si faltan datos, indícalo expresamente. Responde con TITULO: [título] en la primera línea, "
                +"CONTENIDO: en la segunda, y texto con párrafos y encabezados # o ##. Sin bloques de código. "
                +"Encargo literal: «"+brief+"»."
                +(feedback.isEmpty()?"":"\nCorrige la estructura del borrador.");
    }
    public static final class Draft {
        public final String id, filename, preview;
        private final WordReportDraft renderer;
        private Draft(String source) {
            renderer=WordReportDraft.draft(source);
            id=UUID.randomUUID().toString().replace("-","").substring(0,12);
            filename="informe-"+id+".docx";
            preview=renderer.preview();
        }
    }
    public static Draft exact(String source) {
        if(source==null||source.isEmpty()) throw new IllegalArgumentException("empty");
        return new Draft(source);
    }
    public static Draft model(String output) {
        if(output==null||output.length()>15000) throw new IllegalArgumentException("size");
        Matcher m=Pattern.compile("(?s)^TITULO:[ ]*([^\\r\\n]+)\\r?\\nCONTENIDO:[ ]*\\r?\\n(\\S.*)$").matcher(output.trim());
        if(!m.matches()||m.group(1).length()>120||m.group(2).length()>12000) throw new IllegalArgumentException("structure");
        return new Draft("# "+m.group(1).trim()+"\n\nBorrador redactado por el modelo a partir del encargo. No constituye verificación externa de los hechos.\n\n"+m.group(2));
    }
    public static final class Receipt {
        public final String filename,sha256;
        public final int bytes;
        private Receipt(String name,String hash,int size){filename=name;sha256=hash;bytes=size;}
    }
    private static Path directory(File files,boolean create)throws IOException {
        Path root=files.toPath().toRealPath(), dir=root.resolve(DIRECTORY);
        if(create&&!Files.exists(dir,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(dir);
        if(Files.isSymbolicLink(dir)||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) throw new IOException("invalid directory");
        Path real=dir.toRealPath();
        if(!real.getParent().equals(root)) throw new IOException("outside root");
        return real;
    }
    private static String hash(Path path)throws IOException {
        MessageDigest d;
        try {d=MessageDigest.getInstance("SHA-256");} catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        try(InputStream in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
            byte[] buf=new byte[4096];int n,total=0;
            while((n=in.read(buf))!=-1) {total+=n;if(total>MAX_BYTES)throw new IOException("size"); d.update(buf,0,n);}
        }
        StringBuilder s=new StringBuilder();for(byte b:d.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    private static Map<String,String> parts(Path path)throws IOException {
        Map<String,String> parts=new HashMap<>();
        try(ZipFile zip=new ZipFile(path.toFile(), StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> it=zip.entries();
            while(it.hasMoreElements()) {
                ZipEntry e=it.nextElement();String name=e.getName();
                if(!PARTS.contains(name)||parts.containsKey(name)||e.isDirectory()||e.getSize()<0||e.getSize()>MAX_BYTES) throw new IOException("invalid package");
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                try(InputStream in=zip.getInputStream(e)) {
                    byte[] b=new byte[4096];int n;
                    while((n=in.read(b))!=-1){if(data.size()+n>MAX_BYTES)throw new IOException("entry limit");data.write(b,0,n);}
                }
                if(data.size()!=e.getSize())throw new IOException("entry size");
                java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(data.toByteArray());
                if(crc.getValue()!=e.getCrc())throw new IOException("CRC");
                parts.put(name,StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data.toByteArray())).toString());
            }
        }
        if(!parts.keySet().equals(PARTS))throw new IOException("missing package parts");
        return parts;
    }
    // Only the renderer's exact inert XML grammar is accepted, without invoking an XML parser,
    // resolving entities, accessing networks or interpreting arbitrary OOXML.
    private static String verifiedText(Path path)throws IOException {
        Map<String,String> p=parts(path);
        String doc=p.get(DOC);
        String prefix=WordReportDraft.XML+"<w:document xmlns:w=\""+WordReportDraft.W+"\"><w:body>";
        String suffix=WordReportDraft.SECTION+"</w:body></w:document>";
        if(!doc.startsWith(prefix)||!doc.endsWith(suffix)||!p.get("[Content_Types].xml").equals(WordReportDraft.typesXml())||!p.get("_rels/.rels").equals(WordReportDraft.relsXml()))throw new IOException("unknown XML");
        String para="<w:p><w:r>", end="</w:r></w:p>", start="<w:t xml:space=\"preserve\">", stop="</w:t>";
        int pos=prefix.length(), limit=doc.length()-suffix.length();
        StringBuilder preview=new StringBuilder();int lines=0;
        while(pos<limit) {
            if(++lines>600||!doc.startsWith(para,pos))throw new IOException("paragraph");
            if(lines>1)preview.append('\n');
            pos+=para.length();
            if(doc.startsWith(WordReportDraft.HEADING,pos)){pos+=WordReportDraft.HEADING.length();preview.append("# ");}
            while(true){
                if(!doc.startsWith(start,pos))throw new IOException("text");
                pos+=start.length();int j=doc.indexOf(stop,pos);
                if(j<0||j>limit)throw new IOException("text end");
                String escaped=doc.substring(pos,j);
                // Recognise the renderer's four entities in a single pass.
                for(int k=0;k<escaped.length();) {
                    char c=escaped.charAt(k);
                    if(c=='<')throw new IOException("markup");
                    if(c!='&'){preview.append(c);k++;continue;}
                    if(escaped.startsWith("&amp;",k)){preview.append('&');k+=5;}
                    else if(escaped.startsWith("&lt;",k)){preview.append('<');k+=4;}
                    else if(escaped.startsWith("&gt;",k)){preview.append('>');k+=4;}
                    else if(escaped.startsWith("&#13;",k)){preview.append('\r');k+=5;}
                    else throw new IOException("entity");
                }
                if(preview.length()>24000)throw new IOException("text limit");
                pos=j+stop.length();
                if(doc.startsWith("<w:tab/>",pos)){pos+=8;preview.append('\t');continue;}
                break;
            }
            if(!doc.startsWith(end,pos))throw new IOException("paragraph end");
            pos+=end.length();
        }
        if(pos!=limit||lines==0)throw new IOException("body");
        try {WordReportDraft.draft(preview.toString());}catch(IllegalArgumentException e){throw new IOException("invalid text",e);}
        return preview.toString();
    }
    private static Path path(File files,Receipt r)throws IOException{
        if(r==null||!FILE.matcher(r.filename).matches()||r.bytes<=0||r.bytes>MAX_BYTES||!r.sha256.matches("[a-f0-9]{64}"))throw new IOException("receipt");
        Path p=directory(files,false).resolve(r.filename);
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(p)||Files.size(p)!=r.bytes||!hash(p).equals(r.sha256))throw new IOException("file changed");
        return p;
    }
    public static Receipt write(File files,Draft draft,BooleanSupplier authorized)throws IOException {
        if(!authorized.getAsBoolean())throw new IOException("authorization");
        byte[] bytes=draft.renderer.renderConfirmed(true);
        if(!authorized.getAsBoolean())throw new IOException("authorization");
        Path p=directory(files,true).resolve(draft.filename), marker=p.resolveSibling(draft.filename+".receipt");boolean created=false, marked=false;
        try {
            try(OutputStream out=Files.newOutputStream(p,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){created=true;out.write(bytes);}
            Receipt receipt=new Receipt(draft.filename,hash(p),bytes.length);
            String preview=verifiedText(path(files,receipt));
            if(!preview.equals(draft.preview.replace("\r\n","\n").replaceAll("(?m)^## ","# ")))throw new IOException("preview changed");
            if(!authorized.getAsBoolean())throw new IOException("authorization revoked");
            try(OutputStream out=Files.newOutputStream(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
                marked=true;out.write((receipt.sha256+"|"+receipt.bytes).getBytes(StandardCharsets.UTF_8));
            }
            if(!authorized.getAsBoolean())throw new IOException("authorization revoked");
            return receipt;
        }catch(IOException|RuntimeException e){if(marked)Files.deleteIfExists(marker);if(created)Files.deleteIfExists(p);throw e;}
    }
    public static File verifiedFile(File files,Receipt r)throws IOException{Path p=path(files,r);verifiedText(p);return p.toFile();}
    public static String read(File files,Receipt r)throws IOException{return verifiedText(path(files,r));}
    private static Receipt recorded(File files,String name)throws IOException {
        if(name==null||!FILE.matcher(name).matches())throw new IOException("name");
        Path marker=directory(files,false).resolve(name+".receipt");
        if(Files.isSymbolicLink(marker)||!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||Files.size(marker)>80)throw new IOException("receipt missing");
        String raw;
        try(InputStream in=Files.newInputStream(marker,LinkOption.NOFOLLOW_LINKS)){
            byte[] data=new byte[81];int n=0,c;while((c=in.read())!=-1){if(n==80)throw new IOException("receipt size");data[n++]=(byte)c;}
            raw=new String(data,0,n,StandardCharsets.UTF_8);
        }
        if(!raw.matches("[a-f0-9]{64}\\|[0-9]{1,7}"))throw new IOException("receipt syntax");
        String[] parts=raw.split("\\|",-1);
        return new Receipt(name,parts[0],Integer.parseInt(parts[1]));
    }
    public static Receipt restore(File files,String name,String sha,int bytes)throws IOException{
        Receipt r=recorded(files,name);
        if(!r.sha256.equals(sha)||r.bytes!=bytes)throw new IOException("receipt mismatch");
        verifiedFile(files,r);return r;
    }
    public static List<Receipt> list(File files)throws IOException{
        if(!Files.exists(files.toPath().resolve(DIRECTORY),LinkOption.NOFOLLOW_LINKS))return Collections.emptyList();
        List<Path> paths=new ArrayList<>();
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(directory(files,false))){
            for(Path p:entries)if(FILE.matcher(p.getFileName().toString()).matches()&&Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))paths.add(p);
        }
        paths.sort(Comparator.comparingLong((Path p)->p.toFile().lastModified()).reversed());
        List<Receipt> result=new ArrayList<>();
        for(Path p:paths){if(result.size()>=8)break;try{Receipt r=recorded(files,p.getFileName().toString());verifiedFile(files,r);result.add(r);}catch(IOException ignored){}}
        return Collections.unmodifiableList(result);
    }
}
