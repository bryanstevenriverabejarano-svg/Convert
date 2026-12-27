package salve.core.voice;

import java.io.File;
import salve.core.LocalModelPolicy;

/** Route audio independently of image inference. The existing diagnostic file is reused. */
public final class AudioProjectorPolicy {
    private AudioProjectorPolicy() {}
    public static boolean requiresBf16(String selectedId) {
        return LocalModelPolicy.UNCENSORED_E2B.equals(selectedId);
    }
    public static String audioPath(String selectedId,String visionPath,File noBackupDir) {
        if(!requiresBf16(selectedId)) return visionPath;
        File bf16=AudioProjectorArtifact.bf16File(noBackupDir);
        // Presence is not verification. The worker must check the digest before mic/inference.
        return chooseAudioPath(selectedId,visionPath,bf16.getAbsolutePath(),AudioProjectorArtifact.present(bf16));
    }
    static String chooseAudioPath(String modelId,String visionPath,String bf16Path,boolean present) {
        return requiresBf16(modelId)?(present?bf16Path:null):visionPath;
    }
    static boolean shouldDownload(String modelId,boolean present,long usable,long partial) {
        return requiresBf16(modelId) && !present && AudioProjectorArtifact.hasSpace(usable,partial);
    }
    public static boolean needsAutomaticDownload(String selectedId,File noBackupDir) {
        if(!requiresBf16(selectedId)) return false;
        File target=AudioProjectorArtifact.bf16File(noBackupDir);
        if(AudioProjectorArtifact.present(target))return false;
        File part=new File(target.getAbsolutePath()+".part");
        return shouldDownload(selectedId,false,noBackupDir.getUsableSpace(),part.isFile()?part.length():0L);
    }
    /** Native stats confirm actual projector and complete audio tokens, never a requested route. */
    public static String verifiedReceipt(String stats,String textBackend) {
        if(stats==null || textBackend==null)throw new IllegalArgumentException("Sin recibo nativo de audio");
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("; proyector (OpenCL Adreno|CPU) [^;]+; tokens AUDIO (\\d+)/(\\d+), IMAGE 0/0 ").matcher(stats);
        if(!m.find() || Integer.parseInt(m.group(2))<=0 || !m.group(2).equals(m.group(3)))
            throw new IllegalArgumentException("Recibo nativo de audio incompleto");
        return textBackend+"; "+BF16_RECEIPT+"; proyector "+m.group(1);
    }
    public static final String BF16_RECEIPT="BF16 oficial ggml-org 2a8538c SHA-256 "+AudioProjectorArtifact.BF16_SHA;
    public static final String MISSING="Los oídos de Gemma E2B necesitan el BF16 oficial (987 MB). Se descarga por Wi-Fi sin medición si hay espacio. No se usará el F16 de los ojos ni el dictado automáticamente.";
}
