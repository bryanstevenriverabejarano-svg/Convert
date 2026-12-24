package salve.avatar;

import com.google.gson.Gson;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One bounded atomic file. State changes only after a successful disk replacement. Single IO owner. */
public final class AvatarWardrobeRepository {
    public static final int MAX_DESIGNS = 24;
    private static final long MAX_BYTES = 32_768;
    private static final Object IO_LOCK=new Object();
    private final File file;
    private byte[] expectedBytes;
    private List<AvatarDesignSpec> designs = new ArrayList<>();
    private String selectedId = AvatarDesignSpec.CORE_ID;
    public AvatarWardrobeRepository(File file) throws IOException {
        this.file = file;
        synchronized(IO_LOCK) {
            checkPath();
            if (file.exists()) read();
        }
    }
    public List<AvatarDesignSpec> list() {
        List<AvatarDesignSpec> result = new ArrayList<>(); result.add(AvatarDesignSpec.core()); result.add(AvatarDesignSpec.kuro()); result.add(AvatarDesignSpec.shiro()); result.add(AvatarDesignSpec.original()); result.addAll(designs);
        return Collections.unmodifiableList(result);
    }
    public AvatarDesignSpec selected() { return find(selectedId); }
    public AvatarDesignSpec find(String id) {
        if (AvatarDesignSpec.CORE_ID.equals(id)) return AvatarDesignSpec.core();
        if (AvatarDesignSpec.KURO_ID.equals(id)) return AvatarDesignSpec.kuro();
        if (AvatarDesignSpec.SHIRO_ID.equals(id)) return AvatarDesignSpec.shiro();
        if (AvatarDesignSpec.ORIGINAL_ID.equals(id)) return AvatarDesignSpec.original();
        for (AvatarDesignSpec design : designs) if (design.id.equals(id)) return design;
        throw new IllegalArgumentException("No existe ese diseño guardado.");
    }
    public AvatarDesignSpec create(AvatarDesignRequest request) throws IOException {return create(request,()->true);}
    public synchronized AvatarDesignSpec create(AvatarDesignRequest request,java.util.function.BooleanSupplier wanted)throws IOException {
        requireWanted(wanted);
        if (request.kind != AvatarDesignRequest.Kind.CREATE) throw new IllegalArgumentException("No es una creación de diseño.");
        if (designs.size() >= MAX_DESIGNS) throw new IllegalArgumentException("El armario admite 24 diseños. Elimina uno antes de crear otro.");
        for (AvatarDesignSpec existing : list())
            if (AvatarDesignSpec.normalizedName(existing.name).equals(AvatarDesignSpec.normalizedName(request.name)))
                throw new IllegalArgumentException("Ya hay un diseño con ese nombre. Usa otro para conservar ambos.");
        AvatarDesignSpec design = new AvatarDesignSpec(UUID.randomUUID().toString(), request.name, request.template, request.palette, request.pattern);
        List<AvatarDesignSpec> next = new ArrayList<>(designs); next.add(design);
        persist(next, request.wear ? design.id : selectedId,wanted);
        return design;
    }
    public AvatarDesignSpec select(String id) throws IOException {return select(id,()->true);}
    public synchronized AvatarDesignSpec select(String id,java.util.function.BooleanSupplier wanted)throws IOException {
        requireWanted(wanted);AvatarDesignSpec next=find(id);persist(designs,id,wanted);return next;
    }
    public void delete(String id) throws IOException {delete(id,()->true);}
    public synchronized void delete(String id,java.util.function.BooleanSupplier wanted)throws IOException {
        requireWanted(wanted);
        if (AvatarDesignSpec.isBundled(id)) throw new IllegalArgumentException("Los vestidos incluidos siempre se conservan.");
        find(id);
        List<AvatarDesignSpec> next = new ArrayList<>(designs); next.removeIf(d -> d.id.equals(id));
        persist(next, selectedId.equals(id) ? AvatarDesignSpec.CORE_ID : selectedId,wanted);
    }
    private static void requireWanted(java.util.function.BooleanSupplier wanted)throws IOException {
        if(wanted==null||!wanted.getAsBoolean())throw new IOException("Cambio cancelado antes de publicar.");
    }
    private void persist(List<AvatarDesignSpec> next, String selected,java.util.function.BooleanSupplier wanted) throws IOException {
        Map<String, Object> root = new LinkedHashMap<>(); root.put("version", 3); root.put("selected", selected);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AvatarDesignSpec design : next) {
            Map<String, Object> row = new LinkedHashMap<>(); row.put("id", design.id); row.put("name", design.name);
            row.put("template", design.template); row.put("color", design.palette.name()); row.put("pattern", design.pattern.name()); rows.add(row);
        }
        root.put("designs", rows);
        byte[] bytes = new Gson().toJson(root).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("El archivo del armario supera su límite.");
        synchronized(IO_LOCK) {
            requireUnchanged();
            File parent = file.getAbsoluteFile().getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("No pude abrir la carpeta del armario.");
            File temporary = File.createTempFile("wardrobe-", ".tmp", parent);
            try {
                try (FileOutputStream stream = new FileOutputStream(temporary)) { stream.write(bytes); stream.getFD().sync(); }
                // Refuse to overwrite a newer or unsafe file even after the consent callback.
                requireWanted(wanted);
                requireUnchanged();
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                expectedBytes = bytes; designs = new ArrayList<>(next); selectedId = selected;
            } finally { if (temporary.exists()) temporary.delete(); }
        }
    }
    private void checkPath()throws IOException {
        File parent=file.getAbsoluteFile().getParentFile();
        if(Files.isSymbolicLink(parent.toPath()) || Files.isSymbolicLink(file.toPath())
                || Files.exists(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Ruta de armario no válida.");
    }
    private void requireUnchanged()throws IOException {
        checkPath();
        byte[] current=file.exists()?readBounded(file):null;
        if(!java.util.Arrays.equals(expectedBytes,current))throw new IOException("El armario cambió en disco; vuelve a abrirlo.");
    }
    private static byte[] readBounded(File file)throws IOException{
        try(java.io.InputStream in=Files.newInputStream(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS);java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];int n;
            while((n=in.read(buffer))!=-1){if(data.size()+n>MAX_BYTES)throw new IOException("Armario supera límite.");data.write(buffer,0,n);}
            return data.toByteArray();
        }
    }
    private void read() throws IOException {
        if (file.length() > MAX_BYTES) throw new IOException("El archivo del armario supera su límite.");
        List<AvatarDesignSpec> loaded = new ArrayList<>();
        String selected = null;
        int version = 0;
        byte[] original=readBounded(file);
        try (JsonReader reader = new JsonReader(new StringReader(new String(original,StandardCharsets.UTF_8)))) {
            reader.setStrictness(Strictness.STRICT); reader.beginObject();
            java.util.Set<String> keys = new java.util.HashSet<>();
            while (reader.hasNext()) {
                String key = reader.nextName();
                if (!keys.add(key)) throw new IOException("Campo duplicado en el armario.");
                switch (key) {
                    case "version":
                        if (reader.peek() != JsonToken.NUMBER) throw new IOException("Versión no válida.");
                        version = reader.nextInt();
                        if (version != 1 && version != 2 && version != 3) throw new IOException("Versión de armario no compatible.");
                        break;
                    case "selected":
                        if (reader.peek() != JsonToken.STRING) throw new IOException("Selección de armario no válida.");
                        selected = reader.nextString(); break;
                    case "designs":
                        reader.beginArray();
                        while (reader.hasNext()) {
                            if (loaded.size() >= MAX_DESIGNS) throw new IOException("Demasiados diseños guardados.");
                            Map<String, String> row = new LinkedHashMap<>(); reader.beginObject();
                            while (reader.hasNext()) {
                                String field = reader.nextName();
                                if (row.containsKey(field) || reader.peek() != JsonToken.STRING) throw new IOException("Diseño guardado no válido.");
                                row.put(field, reader.nextString());
                            }
                            reader.endObject();
                            if (row.size() != 5) throw new IOException("Campos de diseño no válidos.");
                            AvatarDesignSpec design = new AvatarDesignSpec(row.get("id"), row.get("name"), row.get("template"),
                                    AvatarDesignSpec.Palette.valueOf(row.get("color")), AvatarDesignSpec.Pattern.valueOf(row.get("pattern")));
                            if (AvatarDesignSpec.isBundled(design.id)) throw new IOException("El original no se sustituye.");
                            for(AvatarDesignSpec builtin:java.util.Arrays.asList(AvatarDesignSpec.core(),AvatarDesignSpec.kuro(),AvatarDesignSpec.shiro(),AvatarDesignSpec.original()))
                                if(AvatarDesignSpec.normalizedName(design.name).equals(AvatarDesignSpec.normalizedName(builtin.name)))throw new IOException("Nombre de diseño incluido reservado.");
                            for (AvatarDesignSpec old : loaded)
                                if (old.id.equals(design.id) || AvatarDesignSpec.normalizedName(old.name).equals(AvatarDesignSpec.normalizedName(design.name)))
                                    throw new IOException("Diseño duplicado en el armario.");
                            loaded.add(design);
                        }
                        reader.endArray(); break;
                    default: throw new IOException("Campo desconocido en el armario.");
                }
            }
            reader.endObject();
            if (keys.size() != 3 || selected == null || reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Armario incompleto.");
            designs = loaded; selectedId = selected; find(selected); expectedBytes=original;
            // Older versions cannot distinguish the default from an explicit choice: preserve both.
        } catch (IllegalArgumentException | IllegalStateException | NullPointerException invalid) {
            throw new IOException("El archivo del armario no es válido; se ha conservado para recuperarlo.", invalid);
        }
    }
}
