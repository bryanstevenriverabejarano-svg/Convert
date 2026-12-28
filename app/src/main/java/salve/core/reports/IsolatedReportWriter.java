package salve.core.reports;

import android.content.Context;
import java.io.File;

/** Shared confirmed literal PDF writer for text-only and explicitly selected illustrations. */
final class IsolatedReportWriter {
    private IsolatedReportWriter(){}
    static IsolatedReportReceipt save(Context context,String body,IllustratedReportDraft illustration,
            java.util.function.BooleanSupplier current) {
        if(context==null||body==null||body.trim().isEmpty()||!current.getAsBoolean())return null;
        File directory=new File(context.getApplicationContext().getFilesDir(),IsolatedReportReceipt.DIRECTORY);
        File file=null; boolean success=false;
        try {
            file=illustration==null?PrivateReportPdf.renderLiteral(directory,body,current):PrivateReportPdf.renderIllustrated(directory,illustration,current);
            IsolatedReportReceipt receipt=IsolatedReportReceipt.fromRendered(directory,file);
            if(!current.getAsBoolean())return null;
            // A separate local-only root avoids ordinary report library access paths.
            // Persist only the size/hash receipt, never the source text outside the PDF.
            receipt.persist();
            if(!current.getAsBoolean())return null;
            receipt=IsolatedReportReceipt.restore(directory,file);
            if(!current.getAsBoolean())return null;
            success=true;return receipt;
        } catch(Exception failure) {return null;}
        finally {
            if(file!=null&&!success) {
                try {java.nio.file.Files.deleteIfExists(file.toPath());} catch(java.io.IOException ignored){}
                try {java.nio.file.Files.deleteIfExists(IsolatedReportReceipt.marker(file).toPath());} catch(java.io.IOException ignored){}
            }
        }
    }
}
