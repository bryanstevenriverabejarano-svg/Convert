package salve.core.voice;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import salve.core.ModelCatalog;

/** Exact, separate alternative projector for an opt-in E2B experiment, never a preferred model. */
public final class AudioProjectorArtifact {
    private AudioProjectorArtifact() {}
    public static final String ID="Gemma E2B BF16 diagnóstico de audio";
    public static final String CATALOG="config/audio_projector_diagnostic.json";
    public static final String BF16_URL="https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/2a8538c2e2d4687953a86c422c7c623cfd022880/mmproj-gemma-4-E2B-it-BF16.gguf?download=true";
    public static final String BF16_FILENAME="mmproj-gemma-4-E2B-it-BF16-2a8538c-diagnostic.gguf";
    public static final long BF16_BYTES=986833696L;
    public static final String BF16_SHA="81a9cc75a12f1cd9fa91d69896794e1791489c423a59fbf0d50cf5ad633493c0";
    public static final String F16_FILENAME="mmproj-Gemma-4-E2B-Uncensored-HauhauCS-Aggressive-f16-da8593c.gguf";
    public static final long F16_BYTES=985570240L;
    public static final String F16_SHA="628b7e999f89beef70b32396ae84f59c096e867747d7901f0134064ff672e290";
    static final int HEADER_LIMIT=262144;

    /** Keep this outside the ordinary models directory and never scan/activate it as a text model. */
    public static File diagnosticDirectory(File noBackupDir) { return new File(noBackupDir,"audio-diagnostic-projectors"); }
    public static File bf16File(File noBackupDir) { return new File(diagnosticDirectory(noBackupDir),BF16_FILENAME); }
    public static boolean catalogMatches(ModelCatalog.Entry e) {
        return e!=null && ID.equals(e.id) && BF16_FILENAME.equals(e.filename) && BF16_URL.equals(e.url)
                && e.sizeBytes==BF16_BYTES && BF16_SHA.equals(e.sha256) && !e.supportsVision;
    }
    public static boolean hasSpace(long usable,long alreadyPartial) {
        long remaining=BF16_BYTES-Math.min(BF16_BYTES,Math.max(0,alreadyPartial));
        return usable>=remaining+256L*1024*1024;
    }
    /** Admission after releasing the prior projector; estimate, not hardware guarantee. */
    public static boolean canLoad(long available,long total,long threshold,boolean low,long platformReserve) {
        return available>0 && total>=available && threshold>=0 && platformReserve>=0 && !low
                && available>=Math.max(platformReserve,threshold)
                && available-Math.max(platformReserve,threshold)>=1536L*1024*1024;
    }
    public static boolean present(File file) {
        return file!=null && file.isFile() && BF16_FILENAME.equals(file.getName()) && file.length()==BF16_BYTES;
    }

    static final class Header {
        final Map<String,Object> metadata;
        final Map<String,Tensor> tensors;
        Header(Map<String,Object> metadata,Map<String,Tensor> tensors) {
            this.metadata=metadata;this.tensors=tensors;
        }
    }
    static final class Tensor {
        final long[] shape;final int type;
        Tensor(long[] shape,int type){this.shape=shape;this.type=type;}
    }
    /** Header only, bounded even for corrupt or hostile files. No allocation based on large model weights. */
    static Header readHeader(InputStream input) throws IOException {
        byte[] bytes=new byte[HEADER_LIMIT];int count=0;
        while(count<bytes.length) {
            int n=input.read(bytes,count,bytes.length-count);
            if(n<0)break;if(n==0)throw new IOException("Cabecera GGUF incompleta");count+=n;
        }
        try {
            ByteBuffer b=ByteBuffer.wrap(bytes,0,count).order(ByteOrder.LITTLE_ENDIAN);
            if(b.getInt()!=0x46554747 || b.getInt()!=3)throw new IllegalArgumentException();
            long tensors=b.getLong(),kv=b.getLong();
            if(tensors<1 || tensors>2000 || kv<1 || kv>128)throw new IllegalArgumentException();
            Map<String,Object> metadata=new HashMap<>();
            Map<String,Tensor> entries=new HashMap<>();
            for(int i=0;i<kv;i++){
                String key=string(b);Object value=readValue(b,b.getInt(),true);
                if(metadata.put(key,value)!=null)throw new IllegalArgumentException();
            }
            for(int i=0;i<tensors;i++){
                String name=string(b);int dims=b.getInt();
                if(dims<1 || dims>4)throw new IllegalArgumentException();
                long[] shape=new long[dims];
                for(int j=0;j<dims;j++)if((shape[j]=b.getLong())<=0)throw new IllegalArgumentException();
                int type=b.getInt();long offset=b.getLong();
                if(type<0 || offset<0 || entries.put(name,new Tensor(shape,type))!=null)
                    throw new IllegalArgumentException();
            }
            return new Header(metadata,entries);
        } catch(RuntimeException malformed) {
            throw new IOException("Cabecera GGUF no válida o fuera del límite",malformed);
        }
    }
    private static String string(ByteBuffer b) {
        long n=b.getLong();if(n<0 || n>8192 || n>b.remaining())throw new IllegalArgumentException();
        byte[] text=new byte[(int)n];b.get(text);return new String(text,StandardCharsets.UTF_8);
    }
    private static Object readValue(ByteBuffer b,int type,boolean arrays) {
        switch(type){
            case 0:return b.get()&255;
            case 1:return b.get();
            case 2:return b.getShort()&65535;
            case 3:return b.getShort();
            case 4:return Integer.toUnsignedLong(b.getInt());
            case 5:return b.getInt();
            case 6:return b.getFloat();
            case 7:int v=b.get()&255;if(v>1)throw new IllegalArgumentException();return v==1;
            case 8:return string(b);
            case 9:
                if(!arrays)throw new IllegalArgumentException();
                int sub=b.getInt();long count=b.getLong();
                if(count<0 || count>4096)throw new IllegalArgumentException();
                for(int i=0;i<count;i++)readValue(b,sub,false);
                return "array";
            case 10:case 11:return b.getLong();
            case 12:return b.getDouble();
            default:throw new IllegalArgumentException();
        }
    }
    private static boolean number(Header h,String key,long value) {
        Object v=h.metadata.get(key);return v instanceof Number && ((Number)v).longValue()==value;
    }
    static boolean validHeader(Header h,boolean bf16) {
        if(h==null || !"clip".equals(h.metadata.get("general.architecture"))
                || !"gemma4a".equals(h.metadata.get("clip.audio.projector_type"))
                || !"gemma4v".equals(h.metadata.get("clip.vision.projector_type"))
                || !Boolean.TRUE.equals(h.metadata.get("clip.has_audio_encoder"))
                || !Boolean.TRUE.equals(h.metadata.get("clip.has_vision_encoder"))
                || !number(h,"general.file_type",bf16?32:1)
                || !number(h,"clip.audio.projection_dim",1536)
                || !number(h,"clip.vision.projection_dim",1536)
                || !number(h,"clip.audio.embedding_length",1024)
                || !number(h,"clip.audio.feed_forward_length",4096)
                || !number(h,"clip.audio.block_count",12)
                || !number(h,"clip.audio.attention.head_count",8)
                || !number(h,"clip.audio.num_mel_bins",128)
                || !number(h,"clip.vision.embedding_length",768)
                || !number(h,"clip.vision.feed_forward_length",3072)
                || !number(h,"clip.vision.attention.head_count",12)
                || !number(h,"clip.vision.image_size",224)
                || !number(h,"clip.vision.patch_size",16)
                || !number(h,"clip.vision.block_count",16)
                || h.tensors.size()!=(bf16?1411:483))return false;
        int clamp=0,audioClamp=0,precision=0;
        for(Map.Entry<String,Tensor> e:h.tensors.entrySet()){
            if(isClamp(e.getKey())){
                if(e.getValue().type!=0 || !Arrays.equals(e.getValue().shape,new long[]{1}))return false;
                clamp++;if(e.getKey().startsWith("a."))audioClamp++;
            }
            if(e.getValue().type==(bf16?30:1))precision++;
        }
        return clamp==(bf16?928:0) && audioClamp==(bf16?480:0) && precision==(bf16?247:248);
    }
    static boolean isClamp(String n){
        return n.endsWith(".input_min") || n.endsWith(".input_max") || n.endsWith(".output_min") || n.endsWith(".output_max");
    }
    static boolean compatible(Header f16,Header bf16){
        if(!validHeader(f16,false)||!validHeader(bf16,true))return false;
        for(Map.Entry<String,Tensor> e:f16.tensors.entrySet()){
            Tensor b=bf16.tensors.get(e.getKey());
            if(b==null || !Arrays.equals(e.getValue().shape,b.shape))return false;
        }
        for(String name:bf16.tensors.keySet())
            if(!f16.tensors.containsKey(name)&&!isClamp(name))return false;
        return true;
    }
    public static void verifyDownloadedHeader(File file) throws IOException {
        if(!present(file))throw new IOException("BF16 diagnóstico incompleto");
        try(InputStream input=new FileInputStream(file)){
            if(!validHeader(readHeader(input),true))throw new IOException("BF16 no coincide con la torre Gemma E2B fijada");
        }
    }
    /** Local proof established by a full digest and header check, cached only in this process. */
    public static final class VerifiedBf16 {
        private final File file;
        private final long modified;
        private VerifiedBf16(File file,long modified){this.file=file;this.modified=modified;}
        public boolean stillMatches(File candidate) {
            return candidate!=null && file.equals(candidate.getAbsoluteFile())
                    && present(file) && file.lastModified()==modified;
        }
    }

    public static VerifiedBf16 verifyBf16(File file,BooleanSupplier stopped) throws IOException {
        file=file.getAbsoluteFile();
        long modified=file.lastModified();
        if(stopped.getAsBoolean())throw new CancellationException();
        verifyDownloadedHeader(file);
        if(!BF16_SHA.equals(digest(file,stopped)))throw new IOException("SHA-256 BF16 incorrecto");
        VerifiedBf16 proof=new VerifiedBf16(file,modified);
        if(!proof.stillMatches(file))throw new IOException("El BF16 cambió durante la comprobación");
        return proof;
    }
    public static final class VerifiedPair {
        private final File original,alternative;
        private final long originalModified,alternativeModified;
        private VerifiedPair(File original,File alternative,long originalModified,long alternativeModified){
            this.original=original;this.alternative=alternative;
            this.originalModified=originalModified;this.alternativeModified=alternativeModified;
        }
        public String path(boolean bf16){return (bf16?alternative:original).getAbsolutePath();}
        public boolean stillMatches(String originalPath,File bf16){
            return original.getAbsolutePath().equals(originalPath) && alternative.equals(bf16.getAbsoluteFile())
                    && original.isFile() && original.length()==F16_BYTES && original.lastModified()==originalModified
                    && present(alternative) && alternative.lastModified()==alternativeModified;
        }
    }
    /** Exact SHA on both immutable, local files before comparing; never repair or download here. */
    public static VerifiedPair verifyPair(File original,File alternative,BooleanSupplier stopped) throws IOException {
        original=original.getAbsoluteFile();alternative=alternative.getAbsoluteFile();
        if(!F16_FILENAME.equals(original.getName())||!original.isFile()||original.length()!=F16_BYTES||!present(alternative)
                ||original.equals(alternative))throw new IOException("Los dos proyectores fijados deben estar presentes");
        long aModified=original.lastModified(),bModified=alternative.lastModified();
        Header a,b;
        try(InputStream input=new FileInputStream(original)){a=readHeader(input);}
        try(InputStream input=new FileInputStream(alternative)){b=readHeader(input);}
        if(!compatible(a,b))throw new IOException("Metadatos o tensores incompatibles con Gemma E2B");
        if(!F16_SHA.equals(digest(original,stopped))||!BF16_SHA.equals(digest(alternative,stopped)))
            throw new IOException("SHA-256 de proyector incorrecto");
        VerifiedPair pair=new VerifiedPair(original,alternative,aModified,bModified);
        if(!pair.stillMatches(original.getAbsolutePath(),alternative))throw new IOException("El archivo cambió durante la comprobación");
        return pair;
    }
    private static String digest(File file,BooleanSupplier stopped) throws IOException {
        try(InputStream in=new FileInputStream(file)){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[256*1024];
            for(int count;(count=in.read(buffer))!=-1;){
                if(stopped.getAsBoolean())throw new CancellationException();
                md.update(buffer,0,count);
            }
            StringBuilder hex=new StringBuilder(64);
            for(byte b:md.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            return hex.toString();
        } catch(java.security.NoSuchAlgorithmException impossible){throw new IOException("SHA-256 no disponible",impossible);}
    }
}
