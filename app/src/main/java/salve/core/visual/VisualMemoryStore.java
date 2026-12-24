package salve.core.visual;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Private, bounded archive. Files are never chosen from model-generated paths. */
public final class VisualMemoryStore {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(foto|imagen|fotografia|selfie)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\b(ultima foto|ultima imagen|ultima fotografia)\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\bultima (foto|imagen|fotografia)[?!. ]*$");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(recuerdas? (mi|la|esa) (foto|imagen|fotografia)|esa foto|esa imagen|mi foto)[?!. ]*$");

    public static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_RECORDS = 200;
    private static final int MAX_SCENE_BYTES = 256 * 1024;
    private static final int MAX_METADATA_BYTES = 65536;
    private static final long MAX_ARCHIVE_BYTES = 100L * 1024 * 1024;
    private static final Object LOCK = new Object();
    private final File root;
    private final Gson gson = new Gson();

    public VisualMemoryStore(File root) { this.root = root; }

    public File imageFile(String id) {
        if (!VisualMemoryRecord.validId(id)) throw new IllegalArgumentException("Identificador de foto inválido");
        return checkedPath(id + ".jpg");
    }

    /** La escena de una foto (objetos y relaciones). «.scene» y no «.json»: no cuenta como registro. */
    public File sceneFile(String id) {
        if (!VisualMemoryRecord.validId(id)) throw new IllegalArgumentException("Identificador de foto inválido");
        return checkedPath(id + ".scene");
    }

    public void saveScene(String id, String json) throws IOException {
        synchronized (LOCK) {
            ensureRoot(true);
            if (json == null || json.length() > MAX_SCENE_BYTES) throw new IOException("Escena demasiado grande");
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_SCENE_BYTES) throw new IOException("Escena demasiado grande");
            if (!VisualMemoryRecord.validId(id)) throw new IOException("Identificador de escena inválido");
            File target = pathForWrite(id + ".scene");
            checkQuota(target, bytes.length, ".scene");
            atomicWrite(target, bytes);
        }
    }

    /** null si esa foto aún no tiene escena. */
    public String readScene(String id) {
        synchronized (LOCK) {
            try {
                ensureRoot(false);
                File f = sceneFile(id);
                if (!f.isFile()) return null;
                return new String(readBounded(f, MAX_SCENE_BYTES), StandardCharsets.UTF_8);
            } catch (IOException | IllegalArgumentException unreadable) { return null; }
        }
    }

    public VisualMemoryRecord save(VisualMemoryRecord record, byte[] jpeg) throws IOException {
        synchronized (LOCK) {
            if (record == null) throw new IOException("Falta la foto");
            ensureRoot(true);
            VisualMemoryRecord previous = read(record.id);
            if (previous != null) {
                if (previous.revision > record.revision) record = previous;
                else if (previous.createdAt != record.createdAt || (previous.localOnly && !record.localOnly)
                        || previous.revision == record.revision && !gson.toJson(previous).equals(gson.toJson(record)))
                    throw new IOException("Revisión visual conflictiva; se conserva el registro anterior");
            }
            File image = pathForWrite(record.id + ".jpg");
            if (jpeg != null && (jpeg.length == 0 || jpeg.length > MAX_IMAGE_BYTES))
                throw new IOException("Foto demasiado grande");
            if (image.isFile() && jpeg != null && !java.util.Arrays.equals(readBounded(image, MAX_IMAGE_BYTES), jpeg))
                throw new IOException("La imagen no coincide con el original");
            File metadata = pathForWrite(record.id + ".json");
            byte[] encoded = gson.toJson(record).getBytes(StandardCharsets.UTF_8);
            if (encoded.length > MAX_METADATA_BYTES) throw new IOException("Metadatos demasiado grandes");
            boolean newImage = !image.isFile();
            if (newImage && jpeg == null) throw new IOException("Falta la imagen original");
            if (newImage) checkQuota(image,jpeg.length,".jpg");
            boolean written=false;
            try {
                if(newImage) { atomicWrite(image,jpeg); written=true; }
                checkQuota(metadata,encoded.length,".json");
                atomicWrite(metadata,encoded);
                return record;
            } catch(IOException failure) {
                if(written)try { Files.deleteIfExists(image.toPath()); }catch(IOException cleanup){failure.addSuppressed(cleanup);}
                throw failure;
            }
        }
    }

    public VisualMemoryRecord read(String id) throws IOException {
        synchronized (LOCK) {
            if (!VisualMemoryRecord.validId(id)) throw new IllegalArgumentException("Identificador de foto inválido");
            ensureRoot(false);
            File metadata = pathForWrite(id + ".json");
            if (!metadata.isFile()) return null;
            try {
                VisualMemoryRecord record = parseMetadata(new String(readBounded(metadata, MAX_METADATA_BYTES),
                        StandardCharsets.UTF_8));
                if (!id.equals(record.id)) throw new IOException("Foto inconsistente");
                return record;
            } catch (RuntimeException invalid) { throw new IOException("Metadatos de foto inválidos", invalid); }
        }
    }

    public static VisualMemoryRecord validated(VisualMemoryRecord raw) {
        if (raw == null) throw new IllegalArgumentException("Falta la foto");
        return new VisualMemoryRecord(raw.id, raw.createdAt, raw.revision, raw.question, raw.analysis,
                raw.personName, raw.relationship, raw.position, raw.localOnly);
    }

    public List<VisualMemoryRecord> list() {
        synchronized (LOCK) {
            List<VisualMemoryRecord> records = new ArrayList<>();
            if (Files.isSymbolicLink(root.toPath())) return records;
            File[] files = root.listFiles();
            if (files != null) for (File file : files) {
                String name = file.getName();
                if (!name.endsWith(".json")) continue;
                String id = name.substring(0, name.length() - 5);
                if (!VisualMemoryRecord.validId(id)) continue;
                try { VisualMemoryRecord r = read(id); if (r != null) records.add(r); }
                catch (IOException ignored) { /* One corrupt entry must not hide the rest. */ }
            }
            records.sort(Comparator.comparingLong((VisualMemoryRecord r) -> r.createdAt).reversed()
                    .thenComparing(r -> r.id));
            return records;
        }
    }

    /** Only explicit, unambiguous recall selects pixels; other questions use retrieved summaries. */
    public VisualMemoryRecord recall(String query) {
        String text = VisualMemoryRecord.normalize(query);
        if (!REGEX_1.matcher(text).matches()) return null;
        List<VisualMemoryRecord> records = list();
        if (records.isEmpty()) return null;
        List<VisualMemoryRecord> matches = new ArrayList<>();
        for (VisualMemoryRecord record : records) {
            String name = VisualMemoryRecord.normalize(record.personName);
            if (text.contains(record.id) || (!name.isEmpty() && java.util.regex.Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote(name) + "(?![\\p{L}\\p{N}])").matcher(text).find()))
                matches.add(record);
        }
        boolean latest = REGEX_2.matcher(text).matches();
        if (latest && !matches.isEmpty()) return matches.get(0);
        if (latest && REGEX_3.matcher(text).matches()) return records.get(0);
        if (matches.size() == 1) return matches.get(0);
        if (matches.isEmpty() && records.size() == 1
                && REGEX_4.matcher(text).matches()) return records.get(0);
        return null;
    }

    private File checkedPath(String name) {
        File file = new File(root, name);
        if (Files.isSymbolicLink(root.toPath()) || Files.isSymbolicLink(file.toPath())
                || Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("Ruta visual no válida");
        return file;
    }
    private File pathForWrite(String name) throws IOException {
        try { return checkedPath(name); }
        catch (IllegalArgumentException unsafe) { throw new IOException("Ruta visual no válida"); }
    }
    private void ensureRoot(boolean create) throws IOException {
        if (Files.isSymbolicLink(root.toPath())) throw new IOException("Archivo visual no válido");
        if (Files.exists(root.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(root.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw new IOException("Archivo visual no válido");
        } else if (create && !root.mkdirs()) throw new IOException("No se pudo crear el archivo visual");
    }
    private void checkQuota(File target,int bytes,String suffix) throws IOException {
        long size=0;int count=0;
        File[] files=root.listFiles();
        if(files==null)throw new IOException("Archivo visual no disponible");
        for(File f:files) {
            if(!Files.isRegularFile(f.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))continue;
            if(f.getName().endsWith(suffix))count++;
            if(!f.equals(target))size+=Files.size(f.toPath());
        }
        if((!target.exists()&&count>=MAX_RECORDS)||size+bytes>MAX_ARCHIVE_BYTES)
            throw new IOException("El archivo visual ha alcanzado su límite de espacio");
    }
    byte[] readImage(String id)throws IOException {
        synchronized(LOCK) {
            if(!VisualMemoryRecord.validId(id))throw new IOException("Identificador de foto inválido");
            ensureRoot(false);
            return readBounded(pathForWrite(id+".jpg"),MAX_IMAGE_BYTES);
        }
    }
    private static byte[] readBounded(File file,int limit)throws IOException {
        try(java.io.InputStream in=Files.newInputStream(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS);
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream()) {
            byte[] buffer=new byte[4096];int n;
            while((n=in.read(buffer))!=-1) {
                if(data.size()+n>limit)throw new IOException("Archivo visual demasiado grande");
                data.write(buffer,0,n);
            }
            return data.toByteArray();
        }
    }
    private static VisualMemoryRecord parseMetadata(String json)throws IOException {
        java.util.Map<String,String> strings=new java.util.HashMap<>();
        java.util.Set<String> seen=new java.util.HashSet<>();
        long created=0,revision=0; boolean localOnly=false;
        try(com.google.gson.stream.JsonReader reader=new com.google.gson.stream.JsonReader(new java.io.StringReader(json))) {
            reader.setStrictness(com.google.gson.Strictness.STRICT);reader.beginObject();
            while(reader.hasNext()) {
                String key=reader.nextName();
                if(!seen.add(key))throw new IOException("Campo visual duplicado");
                switch(key) {
                    case "createdAt": case "revision":
                        if(reader.peek()!=com.google.gson.stream.JsonToken.NUMBER)throw new IOException("Fecha o revisión visual no válida");
                        String number=reader.nextString();
                        if(!number.matches("[1-9][0-9]{0,18}"))throw new IOException("Fecha o revisión visual no válida");
                        if(key.equals("createdAt"))created=Long.parseLong(number);else revision=Long.parseLong(number);
                        break;
                    case "localOnly":
                        if(reader.peek()!=com.google.gson.stream.JsonToken.BOOLEAN)throw new IOException("Privacidad visual no válida");
                        localOnly=reader.nextBoolean();break;
                    case "id":case "question":case "analysis":case "personName":case "relationship":case "position":
                        if(reader.peek()!=com.google.gson.stream.JsonToken.STRING)throw new IOException("Texto visual no válido");
                        strings.put(key,reader.nextString());break;
                    default:throw new IOException("Campo visual desconocido");
                }
            }
            reader.endObject();
            if(seen.size()!=9||reader.peek()!=com.google.gson.stream.JsonToken.END_DOCUMENT)throw new IOException("Metadatos visuales incompletos");
            return new VisualMemoryRecord(strings.get("id"),created,revision,strings.get("question"),strings.get("analysis"),
                    strings.get("personName"),strings.get("relationship"),strings.get("position"),localOnly);
        }
    }
    private static void atomicWrite(File file, byte[] bytes) throws IOException {
        File temporary = File.createTempFile("visual-", ".tmp", file.getParentFile());
        try {
            Files.write(temporary.toPath(), bytes);
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { temporary.delete(); }
    }
}
