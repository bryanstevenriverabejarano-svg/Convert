package salve.core.reports;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Receipt for a PDF already reopened by the Android renderer. The immutable-size/hash
 * check does not itself claim to understand PDF contents or independently verify facts. */
public final class IsolatedReportReceipt {
    public static final String DIRECTORY="salve-isolated-reports";
    private static final long MAX_BYTES=3L*1024*1024;
    private static final String NAME="informe-[0-9]+-[0-9a-f-]{36}\\.pdf";
    public final File file;
    public final long bytes;
    public final String sha256;
    private IsolatedReportReceipt(File file,long bytes,String sha){this.file=file;this.bytes=bytes;this.sha256=sha;}
    static IsolatedReportReceipt fromRendered(File directory,File file)throws IOException {
        File exact=checkedPath(directory,file);
        return new IsolatedReportReceipt(exact,exact.length(),hash(exact));
    }
    public boolean matches(File directory) {
        try {
            File exact=checkedPath(directory,file);
            return exact.length()==bytes&&sha256.equals(hash(exact));
        } catch(IOException|RuntimeException invalid){return false;}
    }
    static File marker(File pdf) {return new File(pdf.getParentFile(),pdf.getName()+".receipt");}
    void persist()throws IOException {
        if(!matches(file.getParentFile()))throw new IOException("Recibo no verificable");
        Files.write(marker(file).toPath(),(bytes+"|"+sha256).getBytes(StandardCharsets.US_ASCII),
                StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
    }
    /** Persistent receipt is required for every later attachment/preview/export. */
    static IsolatedReportReceipt restore(File directory,File pdf)throws IOException {
        File exact=checkedPath(directory,pdf);File marker=marker(exact);
        if(!Files.isRegularFile(marker.toPath(),LinkOption.NOFOLLOW_LINKS)||marker.length()>100||marker.length()<66)
            throw new IOException("Recibo ausente");
        String raw=new String(Files.readAllBytes(marker.toPath()),StandardCharsets.US_ASCII);
        if(!raw.matches("[0-9]{1,7}\\|[0-9a-f]{64}"))throw new IOException("Recibo inválido");
        int sep=raw.indexOf('|');
        IsolatedReportReceipt receipt=new IsolatedReportReceipt(exact,Long.parseLong(raw.substring(0,sep)),raw.substring(sep+1));
        if(!receipt.matches(directory))throw new IOException("Archivo cambió");
        return receipt;
    }
    /** Caller must verify owner before invoking; bounded inspection of this private root only. */
    public static java.util.List<IsolatedReportReceipt> list(File directory,java.util.function.BooleanSupplier current) {
        java.util.List<IsolatedReportReceipt> out=new java.util.ArrayList<>();
        if(!current.getAsBoolean())return out;
        File[] files=directory.listFiles(f->f.getName().matches(NAME));
        if(files==null)return out;
        java.util.Arrays.sort(files,java.util.Comparator.comparingLong(File::lastModified).reversed());
        for(int i=0;i<Math.min(40,files.length)&&out.size()<12;i++) {
            if(!current.getAsBoolean())return java.util.Collections.emptyList();
            try{out.add(restore(directory,files[i]));}catch(IOException|RuntimeException invalid){}
        }
        return current.getAsBoolean()?out:java.util.Collections.emptyList();
    }
    private static File checkedPath(File directory,File file)throws IOException {
        if(directory==null||file==null||!file.getName().matches(NAME))throw new IOException("Nombre no permitido");
        File exact=file.getCanonicalFile();
        if(!directory.getCanonicalFile().equals(exact.getParentFile())||!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)
                ||exact.length()<5||exact.length()>MAX_BYTES)throw new IOException("Archivo no verificable");
        return exact;
    }
    private static String hash(File file)throws IOException {
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new IOException(impossible);}
        try(InputStream in=Files.newInputStream(file.toPath())) {
            byte[] magic=new byte[5];int n=0,r;
            while(n<5&&(r=in.read(magic,n,5-n))>0)n+=r;
            if(n!=5||magic[0]!='%'||magic[1]!='P'||magic[2]!='D'||magic[3]!='F'||magic[4]!='-')throw new IOException("Firma PDF inválida");
            digest.update(magic);
            byte[] buf=new byte[8192];long count=5;
            while((r=in.read(buf))!=-1) {
                count+=r;if(count>MAX_BYTES)throw new IOException("Archivo demasiado grande");digest.update(buf,0,r);
            }
            if(count!=file.length())throw new IOException("Archivo cambió");
        }
        StringBuilder out=new StringBuilder();for(byte b:digest.digest())out.append(String.format(Locale.ROOT,"%02x",b&0xff));return out.toString();
    }
}
