package salve.core.reports;

import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Renders only bounded report text to a new private PDF; no model, paths from the model or network. */
final class PrivateReportPdf {
    private static final int WIDTH=595, HEIGHT=842, MARGIN=46, LINE=16, MAX_PAGES=32;
    private static final long MAX_BYTES=3L*1024*1024;
    private PrivateReportPdf() {}

    static File render(File directory, String body) throws IOException {
        return render(directory,body,false,null,()->true);
    }
    static File renderLiteral(File directory,String body,BooleanSupplier current)throws IOException {
        return render(directory,body,true,null,current);
    }
    static File renderIllustrated(File directory,IllustratedReportDraft illustration,BooleanSupplier current)throws IOException {
        if(illustration==null||illustration.bitmap.isRecycled())throw new IOException("illustration missing");
        return render(directory,illustration.body,true,illustration,current);
    }
    private static void requireCurrent(BooleanSupplier current)throws IOException {
        if(!current.getAsBoolean())throw new IOException("Confirmación revocada");
    }
    private static File render(File directory,String body,boolean literal,IllustratedReportDraft illustration,BooleanSupplier current)throws IOException {
        requireCurrent(current);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff172335);
        paint.setTypeface(literal?Typeface.MONOSPACE:Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD));
        paint.setTextSize(literal?11:12);
        List<ReportTextLayout.Line> lines=literal
                ?ReportTextLayout.literalLines(body,WIDTH-2*MARGIN-4,paint::measureText)
                :ReportTextLayout.lines(body, WIDTH-2*MARGIN-4, paint::measureText);
        int perPage=(HEIGHT-2*MARGIN-30)/LINE;
        int textPages=(lines.size()+perPage-1)/perPage;
        int pages=textPages+(illustration==null?0:1);
        if(textPages<1||pages>MAX_PAGES) throw new IOException("Informe fuera del límite de páginas");
        requireCurrent(current);
        if(!directory.isDirectory()&&!directory.mkdirs()) throw new IOException("Biblioteca no disponible");
        File temporary=File.createTempFile("informe-", ".pending", directory);
        File target=new File(directory,"informe-"+System.currentTimeMillis()+"-"+UUID.randomUUID()+".pdf");
        boolean moved=false,completed=false;
        try {
            PdfDocument document=new PdfDocument();
            try {
                for(int p=0;p<textPages;p++) {
                    requireCurrent(current);
                    PdfDocument.Page page=document.startPage(new PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,p+1).create());
                    try {
                        Canvas canvas=page.getCanvas();
                        for(int i=p*perPage;i<Math.min(lines.size(),(p+1)*perPage);i++) {
                            ReportTextLayout.Line row=lines.get(i);
                            paint.setColor(row.heading?0xff1a4464:0xff172335);
                            paint.setTypeface(literal?Typeface.MONOSPACE:Typeface.create(Typeface.SANS_SERIF,row.heading?Typeface.BOLD:Typeface.NORMAL));
                            paint.setTextSize(row.heading?12:11);
                            canvas.drawText(row.text,MARGIN+(row.table?4:0),MARGIN+(i%perPage+1)*LINE,paint);
                        }
                        paint.setTextSize(10); paint.setColor(0xff4a5b70);
                        canvas.drawText((p+1)+" / "+pages, MARGIN, HEIGHT-MARGIN+10,paint);
                    } finally { document.finishPage(page); }
                }
                requireCurrent(current);
                if(illustration!=null)drawIllustration(document,illustration,pages,paint);
                requireCurrent(current);
                try(FileOutputStream output=new FileOutputStream(temporary)) {
                    document.writeTo(output); output.getFD().sync();
                }
            } finally { document.close(); }
            if(temporary.length()<5||temporary.length()>MAX_BYTES)
                throw new IOException("PDF vacío o demasiado grande");
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(temporary,ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer=new PdfRenderer(fd)) {
                if(renderer.getPageCount()!=pages) throw new IOException("PDF no verificable");
                if(illustration!=null) {
                    requireCurrent(current);
                    Bitmap proof=Bitmap.createBitmap(149,211,Bitmap.Config.ARGB_8888);
                    try(PdfRenderer.Page page=renderer.openPage(pages-1)){
                        if(page.getWidth()!=WIDTH||page.getHeight()!=HEIGHT)throw new IOException("illustrated page dimensions");
                        page.render(proof,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    }finally{proof.recycle();}
                }
            }
            // Unique name chosen by app; never replace an existing report.
            requireCurrent(current);
            Files.move(temporary.toPath(),target.toPath()); moved=true;
            if(!target.isFile()||target.length()<5) throw new IOException("No se pudo conservar el PDF");
            requireCurrent(current);completed=true;
            return target;
        } finally {
            Files.deleteIfExists(temporary.toPath());
            // Only the just-created, uniquely named file may be removed on revoked literal export.
            if(literal&&moved&&!completed)Files.deleteIfExists(target.toPath());
        }
    }
    private static void drawIllustration(PdfDocument document,IllustratedReportDraft draft,int pageNumber,Paint paint)throws IOException {
        PdfDocument.Page page=document.startPage(new PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,pageNumber).create());
        try {
            Canvas canvas=page.getCanvas();
            canvas.drawColor(0xFFFFFFFF);
            paint.setColor(0xff1a4464);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD));paint.setTextSize(14);
            canvas.drawText("Anexo: ilustración",MARGIN,64,paint);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,Typeface.NORMAL));paint.setColor(0xff172335);paint.setTextSize(11);
            String source=draft.source==IllustratedReportDraft.Source.SYNTHETIC_TEST
                    ?"Fuente: imagen sintética de prueba."
                    :draft.source==IllustratedReportDraft.Source.PUBLIC_RESEARCH_IMAGE
                    ?"Fuente: fotografía pública recuperada; procedencia citada en el informe."
                    :"Fuente: dibujo que el propietario seleccionó expresamente; sin análisis añadido.";
            canvas.drawText(source,MARGIN,82,paint);
            List<ReportTextLayout.Line> caption=ReportTextLayout.lines(draft.caption,WIDTH-2*MARGIN-4,paint::measureText);
            if(caption.size()>5)throw new IOException("caption layout");
            for(int i=0;i<caption.size();i++)canvas.drawText(caption.get(i).text,MARGIN,98+i*14,paint);
            ReportImageLayout.Box box=ReportImageLayout.fit(draft.bitmap.getWidth(),draft.bitmap.getHeight());
            Paint bitmapPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(draft.bitmap,null,new RectF(box.left,box.top,box.right,box.bottom),bitmapPaint);
            paint.setTextSize(10);paint.setColor(0xff4a5b70);
            canvas.drawText(draft.bitmap.getWidth()+" × "+draft.bitmap.getHeight()+" píxeles · Proporción original",MARGIN,766,paint);
            canvas.drawText(pageNumber+" / "+pageNumber,MARGIN,HEIGHT-MARGIN+10,paint);
        }finally{document.finishPage(page);}
    }
}
