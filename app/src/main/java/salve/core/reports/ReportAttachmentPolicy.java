package salve.core.reports;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Only local PDF files created by the application's two report libraries can appear as chat attachments. */
public final class ReportAttachmentPolicy {
    private ReportAttachmentPolicy() {}
    public static File resolve(File filesDir, String path) {
        return resolve(filesDir,path,true);
    }
    /** Authorize protected report roots before opening even the PDF signature. VoiceLab is unchanged. */
    public static File resolve(File filesDir, String path, boolean allowProtectedReports) {
        // This legacy boolean never authorizes literal-source PDF files.
        if(filesDir==null||path==null||path.isEmpty())return null;
        try {
            File pdf=new File(path).getCanonicalFile();
            File root=new File(filesDir,"voicelab").getCanonicalFile();
            File reports=new File(filesDir,"salve-improvement-reports").getCanonicalFile();
            File isolated=new File(filesDir,IsolatedReportReceipt.DIRECTORY).getCanonicalFile();
            if(isolated.equals(pdf.getParentFile()))return null;
            boolean voiceLab = root.equals(pdf.getParentFile());
            boolean protectedReport = reports.equals(pdf.getParentFile());
            if ((!voiceLab && !(allowProtectedReports && protectedReport))
                    || !pdf.isFile() || !pdf.getName().matches("informe-[0-9]{1,19}(?:-[a-f0-9-]{36})?\\.pdf")
                    || pdf.length()<5 || pdf.length()>8L*1024*1024) return null;
            byte[] magic=new byte[5];
            try(FileInputStream in=new FileInputStream(pdf)){
                if(in.read(magic)!=magic.length||!"%PDF-".equals(new String(magic,StandardCharsets.US_ASCII)))return null;
            }
            return pdf;
        }catch(IOException|RuntimeException invalid){return null;}
    }
    /** A literal report requires the same positive owner stamp before and after the receipt hash. */
    public static File resolveIsolated(File filesDir,String path,java.util.function.LongSupplier currentProof) {
        if(filesDir==null||path==null||path.isEmpty()||currentProof==null)return null;
        try {
            long proof=currentProof.getAsLong();
            if(proof<=0)return null;
            File root=new File(filesDir,IsolatedReportReceipt.DIRECTORY).getCanonicalFile();
            File pdf=new File(path);
            if(!root.equals(pdf.getCanonicalFile().getParentFile()))return null;
            if(currentProof.getAsLong()!=proof)return null;
            File verified=IsolatedReportReceipt.restore(root,pdf).file;
            return currentProof.getAsLong()==proof?verified:null;
        }catch(IOException|RuntimeException invalid){return null;}
    }
    public static boolean voiceLab(File pdf) {
        return pdf!=null&&pdf.getParentFile()!=null&&"voicelab".equals(pdf.getParentFile().getName());
    }
}
