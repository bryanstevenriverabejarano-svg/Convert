package salve.sketch;

import com.google.gson.Gson;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.FileAlreadyExistsException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

/** Immutable local snapshots of explicitly saved, non-temporary drawings. Not learnable motifs. */
public final class SavedSketchScenes {
    private static final Gson JSON = new Gson();
    private static final Pattern KEY = Pattern.compile("savedv1[a-f0-9]{64}");
    private static final int MAX_BYTES = 512 * 1024, MAX_FILES = 200;
    private static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    private final File directory;

    static final class Snapshot {
        int schema = 1;
        SketchScene scene;
        Snapshot(SketchScene scene) { this.scene = scene; }
    }

    public SavedSketchScenes(File directory) { this.directory = directory; }

    public static boolean isKey(String key) { return key != null && KEY.matcher(key).matches(); }
    static boolean isReservedKey(String key) { return key != null && key.startsWith("savedv1"); }

    /** Deterministic identity of the full live preview including exact paint, not just strokes. */
    static String paintedFingerprint(SketchScene scene) {
        return sha256(JSON.toJson(scene).getBytes(StandardCharsets.UTF_8));
    }

    /** Separate owner-authorized operation; never relax the regular temporary archive veto. */
    public synchronized String saveVerifiedPainted(SketchScene scene, java.util.function.BooleanSupplier authorized) throws IOException {
        if(authorized==null||!authorized.getAsBoolean()||!TransientSketchPreview.hasVerifiedColor(scene))
            throw new IOException("Vista coloreada no verificada, caducada o no autorizada");
        // Detach the exact live scene under its own provenance key. A temporary key is not a
        // persistent locator. The digest includes the prior preview identity and full ARGB regions.
        SketchScene snapshot=SketchScene.savedCopy("verifiedpaint"+scene.key,scene);
        if(!authorized.getAsBoolean()||!TransientSketchPreview.hasVerifiedColor(scene))
            throw new IOException("La autorización o vista coloreada dejó de estar vigente");
        return saveInternal(snapshot, () -> authorized.getAsBoolean()&&TransientSketchPreview.hasVerifiedColor(scene));
    }

    /** Create only; an existing content address must already contain the identical valid snapshot. */
    public synchronized String save(SketchScene scene) throws IOException {
        return saveInternal(scene, () -> true);
    }
    private String saveInternal(SketchScene scene, java.util.function.BooleanSupplier authorized) throws IOException {
        if(!authorized.getAsBoolean())throw new IOException("No autorizado");
        if (scene == null) throw new IOException("Dibujo original no disponible");
        if (isKey(scene.key)) {
            if (find(scene.key) == null) throw new IOException("La versión guardada no está disponible");
            return scene.key;
        }
        if (!valid(scene)) throw new IOException("Dibujo temporal o no archivable");
        byte[] bytes;
        try { bytes = JSON.toJson(new Snapshot(scene)).getBytes(StandardCharsets.UTF_8); }
        catch (RuntimeException invalid) { throw new IOException("No se pudo serializar el dibujo", invalid); }
        if (bytes.length > MAX_BYTES) throw new IOException("Dibujo demasiado grande");
        String key = "savedv1" + sha256(bytes);
        File target = new File(directory, key + ".json");
        if (target.exists()) {
            if(!authorized.getAsBoolean())throw new IOException("No autorizado");
            if (find(key) == null) throw new IOException("Copia existente no verificable; no se sobrescribe");
            return key;
        }
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Archivo no disponible");
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("No pude comprobar el espacio de dibujos guardados");
        int count = 0;
        long occupied = 0;
        for (File file : files) if (file.getName().endsWith(".json")) { count++; occupied += file.length(); }
        if (count >= MAX_FILES || occupied + bytes.length > MAX_TOTAL_BYTES)
            throw new IOException("Límite del archivo. No se eliminan dibujos guardados.");

        File temporary = File.createTempFile("drawing-", ".pending", directory);
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(bytes);
                stream.getFD().sync();
            }
            // A cancellation before the atomic publication leaves only the pending file, removed in finally.
            if(!authorized.getAsBoolean())throw new IOException("No autorizado");
            // Same-directory move without REPLACE_EXISTING; never knowingly overwrite an archive.
            try { Files.move(temporary.toPath(), target.toPath()); }
            catch (FileAlreadyExistsException concurrent) {
                if (find(key) == null) throw new IOException("Copia concurrente no válida");
            }
            if (find(key) == null) throw new IOException("No se pudo verificar el dibujo guardado");
            return key;
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }

    /** A missing or damaged archive remains missing; never reconstruct from the current repertory. */
    public synchronized SketchScene find(String key) {
        if (!isKey(key)) return null;
        File file = new File(directory, key + ".json");
        if (!file.isFile() || file.length() <= 0 || file.length() > MAX_BYTES) return null;
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (bytes.length > MAX_BYTES || !key.equals("savedv1" + sha256(bytes))) return null;
            Snapshot saved = JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), Snapshot.class);
            if (saved == null || saved.schema != 1 || !valid(saved.scene)) return null;
            return SketchScene.savedCopy(key, saved.scene);
        } catch (IOException | RuntimeException invalid) { return null; }
    }

    private static boolean valid(SketchScene scene) {
        if (scene == null || scene.key == null || isReservedKey(scene.key) || scene.isObservedPreview()
                || scene.key.length() > 120 || scene.title == null || scene.title.trim().isEmpty()
                || scene.title.length() > 500 || !Float.isFinite(scene.width) || !Float.isFinite(scene.height)
                || scene.width <= 0 || scene.height <= 0 || scene.width > 10000 || scene.height > 10000
                || scene.strokes == null || scene.strokes.isEmpty() || scene.strokes.size() > 2000
                || scene.motifs == null || scene.motifs.isEmpty() || scene.motifs.size() > SketchScene.MAX_MOTIFS
                || scene.parts == null || scene.paintRegions == null) return false;
        int points = 0;
        for (float[] stroke : scene.strokes) {
            if (!coordinates(stroke, 4)) return false;
            points += stroke.length;
            if (points > 100000) return false;
        }
        for (SketchLibrary.Part part : scene.parts)
            if (part == null || part.name == null || part.description == null || part.from < 0
                    || part.to > scene.strokes.size() || part.to <= part.from) return false;
        for (SketchLibrary.Motif motif : scene.motifs) {
            if (motif == null || motif.id == null || motif.name == null || motif.source == null
                    || motif.place == null || motif.strokes == null || motif.strokes.length == 0
                    || !Float.isFinite(motif.aspect) || motif.aspect <= 0) return false;
            for (float[] stroke : motif.strokes) if (!coordinates(stroke, 4)) return false;
        }
        if (scene.paintRegions.size() > SketchPaintProgram.MAX_REGIONS) return false;
        for (SketchPaintProgram.Region region : scene.paintRegions)
            if (region == null || !coordinates(region.points(), 6)) return false;
        return true;
    }

    private static boolean coordinates(float[] values, int minimum) {
        if (values == null || values.length < minimum || (values.length & 1) != 0
                || values.length > 100000) return false;
        for (float value : values) if (!Float.isFinite(value) || Math.abs(value) > 20000) return false;
        return true;
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder result = new StringBuilder(64);
            for (byte b : digest) {
                result.append(Character.forDigit((b & 255) >>> 4, 16));
                result.append(Character.forDigit(b & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
