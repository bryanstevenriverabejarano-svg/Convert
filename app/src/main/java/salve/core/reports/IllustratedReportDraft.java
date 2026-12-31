package salve.core.reports;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** One explicitly selected in-memory illustration. No model call, source retrieval or path. */
public final class IllustratedReportDraft implements AutoCloseable {
    enum Source { SELECTED_DRAWING, SYNTHETIC_TEST, PUBLIC_RESEARCH_IMAGE }
    final Bitmap bitmap;
    final String body,caption;
    final Source source;
    private final AtomicBoolean consumed=new AtomicBoolean();
    private IllustratedReportDraft(String body,Bitmap bitmap,String caption,Source source){
        this.body=body;this.bitmap=bitmap;this.caption=caption;this.source=source;
    }
    public static IllustratedReportDraft fromSelectedDrawing(String supplied,Bitmap selected,String caption,BooleanSupplier ownerCurrent){
        return prepare(supplied,selected,caption,Source.SELECTED_DRAWING,ownerCurrent);
    }
    /** The caller must pass a source-matched, already acquired research image and a still-current owner proof. */
    public static IllustratedReportDraft fromVerifiedResearch(String body,Bitmap selected,String caption,BooleanSupplier ownerCurrent){
        if(!ownerCurrent.getAsBoolean())throw new IllegalStateException("owner proof");
        ReportImageLayout.validateText(body,22000);
        ReportImageLayout.validateText(caption,200);
        if(selected==null||selected.isRecycled()||!ReportImageLayout.validDimensions(selected.getWidth(),selected.getHeight()))throw new IllegalArgumentException("image dimensions");
        Bitmap copy=selected.copy(Bitmap.Config.ARGB_8888,false);
        if(copy==null)throw new IllegalStateException("image copy");
        if(!ownerCurrent.getAsBoolean()){copy.recycle();throw new IllegalStateException("owner proof revoked");}
        return new IllustratedReportDraft(body,copy,ReportImageLayout.caption(caption),Source.PUBLIC_RESEARCH_IMAGE);
    }
    static IllustratedReportDraft syntheticForTest(String supplied,Bitmap selected,String caption,BooleanSupplier ownerCurrent){
        return prepare(supplied,selected,caption,Source.SYNTHETIC_TEST,ownerCurrent);
    }
    private static IllustratedReportDraft prepare(String supplied,Bitmap selected,String caption,Source source,BooleanSupplier current){
        if(!current.getAsBoolean())throw new IllegalStateException("owner proof");
        ReportImageLayout.validateText(supplied,1800);
        ReportImageLayout.validateText(caption,200);
        String label=ReportImageLayout.caption(caption);
        if(selected==null||selected.isRecycled()||!ReportImageLayout.validDimensions(selected.getWidth(),selected.getHeight()))
            throw new IllegalArgumentException("image dimensions");
        Bitmap copy=selected.copy(Bitmap.Config.ARGB_8888,false);
        if(copy==null)throw new IllegalStateException("image copy");
        if(!current.getAsBoolean()){copy.recycle();throw new IllegalStateException("owner proof revoked");}
        String body="INFORME ILUSTRADO DE DATOS APORTADOS\nAlcance: texto aportado literalmente y una ilustración elegida en este turno. No se añaden conclusiones, fuentes ni datos por inferencia.\n\nDATOS APORTADOS\n"+supplied;
        return new IllustratedReportDraft(body,copy,label,source);
    }
    public String textPreview(){return body;}
    public String captionPreview(){return caption;}
    public Bitmap previewCopy(BooleanSupplier ownerCurrent){
        if(consumed.get()||!ownerCurrent.getAsBoolean())throw new IllegalStateException("owner proof");
        Bitmap preview=bitmap.copy(Bitmap.Config.ARGB_8888,false);
        if(preview==null)throw new IllegalStateException("image copy");
        if(consumed.get()||!ownerCurrent.getAsBoolean()){preview.recycle();throw new IllegalStateException("owner proof revoked");}
        return preview;
    }
    public IsolatedReportReceipt saveConfirmed(Context context,BooleanSupplier ownerCurrent){
        if(!consumed.compareAndSet(false,true))return null;
        try{
            if(!ownerCurrent.getAsBoolean())return null;
            return IsolatedReportWriter.save(context,body,this,ownerCurrent);
        }finally{if(!bitmap.isRecycled())bitmap.recycle();}
    }
    @Override public void close(){
        if(consumed.compareAndSet(false,true)&&!bitmap.isRecycled())bitmap.recycle();
    }
}
