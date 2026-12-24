package salve.core.evaluation;

import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One atomic completed receipt: no grade or detail can advance independently. */
public final class ExamReceiptStore {
    public static final int VERSION = 3;
    private static final int MAX_BYTES = 100_000;
    private ExamReceiptStore() {}

    public static String sha256(byte[] bytes) {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    /** Digest actual file bytes, not its name; do not compare unverified model identities. */
    public static String modelHash(File model, BooleanSupplier stopped) throws IOException {
        if (model == null || !model.isFile()) return "";
        long len = model.length(), modified = model.lastModified();
        try (InputStream input = Files.newInputStream(model.toPath())) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[256 * 1024];
            for (int n; (n = input.read(buf)) != -1;) {
                if (stop(stopped)) throw new IOException("Examen cancelado");
                digest.update(buf, 0, n);
            }
            if (stop(stopped) || model.length() != len || model.lastModified() != modified)
                throw new IOException("El modelo cambió durante la lectura");
            return hex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static String hex(byte[] digest) {
        char[] chars = "0123456789abcdef".toCharArray(), out = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) { int v = digest[i] & 255; out[2*i]=chars[v>>>4]; out[2*i+1]=chars[v&15]; }
        return new String(out);
    }
    private static boolean stop(BooleanSupplier stopped) {
        return Thread.currentThread().isInterrupted() || (stopped != null && stopped.getAsBoolean());
    }
    private static File target(File files) { return new File(new File(files, "exam"), "ultimo.json"); }

    public static JsonObject read(File files) {
        File f=target(files);
        if (!f.isFile() || f.length()>MAX_BYTES) return null;
        try (InputStream in=Files.newInputStream(f.toPath())) {
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
            byte[] block=new byte[4096];
            for (int n; (n=in.read(block))!=-1;) {
                if (data.size()+n>MAX_BYTES) return null;
                data.write(block,0,n);
            }
            JsonObject receipt=JsonParser.parseString(new String(data.toByteArray(),StandardCharsets.UTF_8)).getAsJsonObject();
            return valid(receipt)?receipt:null;
        } catch(Exception e) { return null; }
    }

    private static boolean valid(JsonObject r) {
        try {
            if (r.get("exam_version").getAsInt()!=VERSION || !r.get("complete").getAsBoolean()
                    || !r.get("simulated_tools").getAsBoolean()
                    || r.get("report").getAsString().isEmpty()
                    || r.get("run_id").getAsString().isEmpty()
                    || r.get("fixture_sha256").getAsString().length()!=64
                    || r.get("runtime_signature").getAsString().isEmpty()
                    || r.get("duration_ms").getAsLong()<0) return false;
            JsonArray cases=r.getAsJsonArray("cases");
            if (cases.size()==0 || cases.size()!=r.get("case_count").getAsInt()) return false;
            double mark=r.get("mark").getAsDouble();
            if (!Double.isFinite(mark) || mark<0 || mark>10) return false;
            java.util.HashSet<String> ids=new java.util.HashSet<>();
            for(JsonElement item:cases) {
                JsonObject c=item.getAsJsonObject();
                if(!ids.add(c.get("id").getAsString()) || !c.get("failed").isJsonArray()) return false;
            }
            return true;
        } catch (RuntimeException bad) { return false; }
    }

    public static Double comparableMark(JsonObject previous,String fixture,String model,String runtime) {
        if (previous==null || !valid(previous) || model==null || model.length()!=64) return null;
        try {
            return fixture.equals(previous.get("fixture_sha256").getAsString())
                    && model.equals(previous.get("model_sha256").getAsString())
                    && runtime.equals(previous.get("runtime_signature").getAsString())
                    ? previous.get("mark").getAsDouble() : null;
        } catch(RuntimeException missing) { return null; }
    }

    public static synchronized boolean publish(File files,JsonObject receipt,BooleanSupplier stopped) {
        if (!valid(receipt) || stop(stopped)) return false;
        byte[] data=receipt.toString().getBytes(StandardCharsets.UTF_8);
        if(data.length>MAX_BYTES)return false;
        File dest=target(files), dir=dest.getParentFile();
        if (!dir.isDirectory()&&!dir.mkdirs()) return false;
        File pending=new File(dir, ".receipt-"+UUID.randomUUID()+".pending");
        try {
            try(FileOutputStream stream=new FileOutputStream(pending)) { stream.write(data);stream.getFD().sync(); }
            if(stop(stopped)) return false;
            Files.move(pending.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch(IOException failure) { return false; }
        finally { try { Files.deleteIfExists(pending.toPath()); }catch(IOException ignored){} }
    }
}
