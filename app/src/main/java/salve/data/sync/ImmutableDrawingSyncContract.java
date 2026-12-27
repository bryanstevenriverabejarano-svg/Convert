package salve.data.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Unwired, pure contract for encrypted immutable drawing backups.
 * No Android, pCloud adapter, credentials, worker, live restore or file writes.
 * A production adapter must guarantee create-if-absent atomically; the existing
 * mutable CloudProvider upload methods do not satisfy this contract.
 */
public final class ImmutableDrawingSyncContract {
    public static final String ROOT = "/Salve/sketch/saved-v1";
    public static final int MAX_PAYLOAD_BYTES = 512 * 1024;
    private static final int NONCE_BYTES = 12, TAG_BYTES = 16, HEADER = 1 + NONCE_BYTES;
    public static final int MAX_OBJECT_BYTES = MAX_PAYLOAD_BYTES + HEADER + TAG_BYTES;
    private static final int MAX_MANIFEST_PLAIN = 4096;
    public static final int MAX_MANIFEST_BYTES = MAX_MANIFEST_PLAIN + HEADER + TAG_BYTES;
    public static final int MAX_OPERATIONS = 12;
    public static final long MAX_TRANSFER_BYTES = 4L * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private static final Pattern ARCHIVE = Pattern.compile("savedv1[a-f0-9]{64}");
    private static final Pattern SHA = Pattern.compile("[a-f0-9]{64}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private ImmutableDrawingSyncContract() {}

    public enum ReadState { FOUND, MISSING, ERROR }
    public enum CreateState { CREATED, EXISTS, ERROR }
    public enum StageState { ADDED, SAME, CONFLICT, ERROR }
    public enum Result { VERIFIED, STAGED, ALREADY_STAGED, MISSING, INCOMPLETE, ERROR, CONFLICT, INVALID, QUOTA }

    public static final class Read {
        public final ReadState state;
        private final byte[] bytes;
        private Read(ReadState state, byte[] bytes) {
            this.state = state;
            this.bytes = bytes == null ? null : bytes.clone();
        }
        public static Read found(byte[] bytes) {
            if (bytes == null) throw new IllegalArgumentException("Absent bytes");
            return new Read(ReadState.FOUND, bytes);
        }
        public static Read missing() { return new Read(ReadState.MISSING, null); }
        public static Read error() { return new Read(ReadState.ERROR, null); }
    }

    /** Must distinguish a positively known absent object from failed access. No overwrite primitive. */
    public interface ImmutableRemote {
        Read read(String path, int maxBytes);
        CreateState createIfAbsent(String path, byte[] sealedBytes);
    }

    /** Validate the actual local archive format in a future integration; never run its content. */
    public interface SnapshotValidator {
        boolean valid(String archiveKey, byte[] exactBytes);
    }

    /** Must be atomic and quarantine-only. No API in this contract can activate a live archive. */
    public interface StagingStore {
        StageState stageIfAbsent(VerifiedSnapshot snapshot);
    }

    public static final class VerifiedSnapshot {
        public final String manifestId, archiveKey;
        public final long createdAt;
        private final byte[] bytes;
        private VerifiedSnapshot(String manifestId, String archiveKey, long at, byte[] bytes) {
            this.manifestId = manifestId; this.archiveKey = archiveKey; this.createdAt = at;
            this.bytes = bytes.clone();
        }
        public byte[] copyBytes() { return bytes.clone(); }
    }

    /** Bound every call, reserving the worst-case size of each read even when the object is absent. */
    public static final class Budget {
        private int operations;
        private long bytes;
        public Budget(int operations, long bytes) {
            if (operations < 0 || operations > MAX_OPERATIONS || bytes < 0 || bytes > MAX_TRANSFER_BYTES)
                throw new IllegalArgumentException("Invalid quota");
            this.operations = operations; this.bytes = bytes;
        }
        public static Budget standard() { return new Budget(MAX_OPERATIONS, MAX_TRANSFER_BYTES); }
        private synchronized boolean reserve(int size) {
            if (size <= 0 || operations <= 0 || bytes < size) return false;
            operations--; bytes -= size;
            return true;
        }
    }

    /** Retry the same encrypted prepared pair, never regenerate the nonce or replace an object. */
    public static final class Prepared {
        public final String objectId, manifestId;
        private final byte[] object, manifest;
        private Prepared(String objectId, String manifestId, byte[] object, byte[] manifest) {
            this.objectId = objectId; this.manifestId = manifestId;
            this.object = object.clone(); this.manifest = manifest.clone();
        }
        public String objectPath() { return objectPathFor(objectId); }
        public String manifestPath() { return manifestPathFor(manifestId); }
        public byte[] copySealedObject() { return object.clone(); }
        public byte[] copySealedManifest() { return manifest.clone(); }
    }

    /** Explicit owner-controlled AES key is supplied by a future integration; never stored here. */
    public static Prepared prepare(String archiveKey, byte[] exactBytes, long createdAt,
                                   SecretKey ownerKey, SnapshotValidator validator) {
        if (exactBytes == null || exactBytes.length > MAX_PAYLOAD_BYTES)
            throw new IllegalArgumentException("Invalid local archive");
        byte[] payload = exactBytes.clone();
        if (createdAt <= 0 || !validSnapshot(archiveKey, payload, validator))
            throw new IllegalArgumentException("Invalid local archive");
        // Random opaque remote IDs avoid exposing the plain drawing's digest or title in filenames.
        String objectId = UUID.randomUUID().toString(), manifestId = UUID.randomUUID().toString();
        try {
            byte[] object = seal(payload, objectPathFor(objectId), ownerKey);
            JsonObject m = new JsonObject();
            m.addProperty("schema", 1);
            m.addProperty("archive_key", archiveKey);
            m.addProperty("object_id", objectId);
            m.addProperty("cipher_sha256", sha256(object));
            m.addProperty("cipher_bytes", object.length);
            m.addProperty("created_at", createdAt);
            byte[] plainManifest = m.toString().getBytes(StandardCharsets.UTF_8);
            if (plainManifest.length > MAX_MANIFEST_PLAIN) throw new IllegalArgumentException("Manifest too large");
            return new Prepared(objectId, manifestId, object,
                    seal(plainManifest, manifestPathFor(manifestId), ownerKey));
        } catch (GeneralSecurityException invalidKey) {
            throw new IllegalArgumentException("Sealing failed", invalidKey);
        }
    }

    /** Re-open an externally persisted sealed outbox pair after restart, without changing its IDs/bytes. */
    public static Prepared restorePrepared(String objectId, String manifestId, byte[] sealedObject,
                                           byte[] sealedManifest, SecretKey ownerKey, SnapshotValidator validator) {
        if (!validId(objectId) || !validId(manifestId) || sealedObject == null || sealedManifest == null
                || sealedObject.length > MAX_OBJECT_BYTES || sealedManifest.length > MAX_MANIFEST_BYTES)
            throw new IllegalArgumentException("Invalid outbox pair");
        byte[] object = sealedObject.clone(), manifest = sealedManifest.clone();
        try {
            Manifest decoded = unpackManifest(open(manifest, manifestPathFor(manifestId), ownerKey));
            if (!objectId.equals(decoded.objectId) || object.length != decoded.cipherBytes
                    || !decoded.cipherDigest.equals(sha256(object))
                    || !validSnapshot(decoded.archiveKey, open(object, objectPathFor(objectId), ownerKey), validator))
                throw new IllegalArgumentException("Unverified outbox pair");
            return new Prepared(objectId, manifestId, object, manifest);
        } catch (GeneralSecurityException invalid) {
            throw new IllegalArgumentException("Unverified outbox pair", invalid);
        }
    }

    /** The encrypted object is verified first. Only then may its manifest become visible. */
    public static Result publish(Prepared prepared, ImmutableRemote remote, Budget budget) {
        if (prepared == null || remote == null || budget == null) return Result.INVALID;
        Result object = createAndVerify(prepared.objectPath(), prepared.object, MAX_OBJECT_BYTES, remote, budget);
        if (object != Result.VERIFIED) return object;
        return createAndVerify(prepared.manifestPath(), prepared.manifest, MAX_MANIFEST_BYTES, remote, budget);
    }

    private static Result createAndVerify(String path, byte[] expected, int cap,
                                          ImmutableRemote remote, Budget budget) {
        if (!budget.reserve(cap)) return Result.QUOTA;
        Read first = safeRead(remote, path, cap);
        if (first.state == ReadState.ERROR) return Result.ERROR;
        if (first.state == ReadState.FOUND)
            return MessageDigest.isEqual(first.bytes, expected) ? Result.VERIFIED : Result.CONFLICT;
        if (!budget.reserve(expected.length)) return Result.QUOTA;
        CreateState created;
        try { created = remote.createIfAbsent(path, expected.clone()); }
        catch (RuntimeException unavailable) { return Result.ERROR; }
        if (created == null || created == CreateState.ERROR) return Result.ERROR;
        // A CREATED/EXISTS response is not proof: confirm the exact sealed bytes before publishing refs.
        if (!budget.reserve(cap)) return Result.QUOTA;
        Read after = safeRead(remote, path, cap);
        if (after.state == ReadState.ERROR) return Result.ERROR;
        if (after.state == ReadState.MISSING) return Result.ERROR;
        return MessageDigest.isEqual(after.bytes, expected) ? Result.VERIFIED : Result.CONFLICT;
    }

    /**
     * Download and authenticate both sealed objects, verify hash and archive schema,
     * then stage through a separate atomic quarantine port. Never activate or overwrite.
     */
    public static Result stage(String manifestId, SecretKey ownerKey, ImmutableRemote remote,
                               SnapshotValidator validator, StagingStore quarantine, Budget budget) {
        if (!validId(manifestId) || remote == null || validator == null || quarantine == null || budget == null)
            return Result.INVALID;
        if (!budget.reserve(MAX_MANIFEST_BYTES)) return Result.QUOTA;
        String mpath = manifestPathFor(manifestId);
        Read manifest = safeRead(remote, mpath, MAX_MANIFEST_BYTES);
        if (manifest.state == ReadState.MISSING) return Result.MISSING;
        if (manifest.state == ReadState.ERROR) return Result.ERROR;
        try {
            Manifest decoded = unpackManifest(open(manifest.bytes, mpath, ownerKey));
            if (!budget.reserve(MAX_OBJECT_BYTES)) return Result.QUOTA;
            String opath = objectPathFor(decoded.objectId);
            Read object = safeRead(remote, opath, MAX_OBJECT_BYTES);
            if (object.state == ReadState.ERROR) return Result.ERROR;
            if (object.state == ReadState.MISSING) return Result.INCOMPLETE; // dangling manifest, not an available backup
            if (object.bytes.length != decoded.cipherBytes || !decoded.cipherDigest.equals(sha256(object.bytes)))
                return Result.INVALID;
            byte[] exact = open(object.bytes, opath, ownerKey);
            if (!validSnapshot(decoded.archiveKey, exact, validator)) return Result.INVALID;
            StageState result;
            try { result = quarantine.stageIfAbsent(new VerifiedSnapshot(manifestId, decoded.archiveKey,
                    decoded.createdAt, exact)); }
            catch (RuntimeException failure) { return Result.ERROR; }
            if (result == StageState.ADDED) return Result.STAGED;
            if (result == StageState.SAME) return Result.ALREADY_STAGED;
            if (result == StageState.CONFLICT) return Result.CONFLICT;
            return Result.ERROR;
        } catch (GeneralSecurityException | RuntimeException invalid) { return Result.INVALID; }
    }

    private static final class Manifest {
        String archiveKey, objectId, cipherDigest;
        int cipherBytes;
        long createdAt;
    }

    private static Manifest unpackManifest(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_MANIFEST_PLAIN) throw new IllegalArgumentException("Manifest size");
        JsonObject j = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        if (j.size() != 6 || number(j, "schema") != 1) throw new IllegalArgumentException("Manifest schema");
        Manifest m = new Manifest();
        m.archiveKey = string(j, "archive_key");
        m.objectId = string(j, "object_id");
        m.cipherDigest = string(j, "cipher_sha256");
        long count = number(j, "cipher_bytes");
        m.createdAt = number(j, "created_at");
        if (!ARCHIVE.matcher(m.archiveKey).matches() || !validId(m.objectId) || !SHA.matcher(m.cipherDigest).matches()
                || count <= HEADER + TAG_BYTES || count > MAX_OBJECT_BYTES || m.createdAt <= 0)
            throw new IllegalArgumentException("Manifest reference");
        m.cipherBytes = (int) count;
        return m;
    }

    private static String string(JsonObject j, String field) {
        if (!j.has(field) || !j.get(field).isJsonPrimitive() || !j.get(field).getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("String field");
        return j.get(field).getAsString();
    }

    private static long number(JsonObject j, String field) {
        if (!j.has(field) || !j.get(field).isJsonPrimitive() || !j.get(field).getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Number field");
        return j.get(field).getAsBigDecimal().longValueExact();
    }

    private static Read safeRead(ImmutableRemote remote, String path, int limit) {
        try {
            Read r = remote.read(path, limit);
            if (r == null || r.state == null || (r.state == ReadState.FOUND
                    && (r.bytes == null || r.bytes.length > limit))) return Read.error();
            return r;
        } catch (RuntimeException unavailable) { return Read.error(); }
    }

    private static boolean validSnapshot(String key, byte[] bytes, SnapshotValidator validator) {
        if (key == null || !ARCHIVE.matcher(key).matches() || bytes == null
                || bytes.length == 0 || bytes.length > MAX_PAYLOAD_BYTES || validator == null
                || !key.equals("savedv1" + sha256(bytes))) return false;
        try { return validator.valid(key, bytes.clone()); }
        catch (RuntimeException invalid) { return false; }
    }

    private static byte[] seal(byte[] plaintext, String path, SecretKey key) throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(8 * TAG_BYTES, nonce));
        cipher.updateAAD(aad(path));
        byte[] ciphertext = cipher.doFinal(plaintext);
        byte[] result = new byte[HEADER + ciphertext.length];
        result[0] = 1;
        System.arraycopy(nonce, 0, result, 1, NONCE_BYTES);
        System.arraycopy(ciphertext, 0, result, HEADER, ciphertext.length);
        return result;
    }

    private static byte[] open(byte[] sealed, String path, SecretKey key) throws GeneralSecurityException {
        if (sealed == null || sealed.length <= HEADER + TAG_BYTES || sealed[0] != 1)
            throw new GeneralSecurityException("Envelope");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(8 * TAG_BYTES, Arrays.copyOfRange(sealed, 1, HEADER)));
        cipher.updateAAD(aad(path));
        return cipher.doFinal(sealed, HEADER, sealed.length - HEADER);
    }

    private static byte[] aad(String path) { return ("SalveDrawingArchive:v1:" + path).getBytes(StandardCharsets.UTF_8); }
    private static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }
    private static String objectPathFor(String id) { return ROOT + "/objects/" + id + ".bin"; }
    private static String manifestPathFor(String id) { return ROOT + "/manifests/" + id + ".bin"; }

    public static String sha256(byte[] bytes) {
        try {
            StringBuilder out = new StringBuilder(64);
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes))
                out.append(String.format(Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (GeneralSecurityException impossible) { throw new IllegalStateException(impossible); }
    }
}
