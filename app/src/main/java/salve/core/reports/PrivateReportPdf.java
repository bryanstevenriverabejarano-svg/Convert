package salve.core.reports;

import android.graphics.Canvas;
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

/** Renders only bounded report text to a new private PDF; no model, paths from the model or network. */
final class PrivateReportPdf {
    private static final int WIDTH=595, HEIGHT=842, MARGIN=46, LINE=16, MAX_PAGES=32;
    private static final long MAX_BYTES=3L*1024*1024;
    private PrivateReportPdf() {}

    static File render(File directory, String body) throws IOException {
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff172335);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD));
        paint.setTextSize(12);
        List<ReportTextLayout.Line> lines=ReportTextLayout.lines(body, WIDTH-2*MARGIN-4, paint::measureText);
        int perPage=(HEIGHT-2*MARGIN-30)/LINE;
        int pages=(lines.size()+perPage-1)/perPage;
        if(pages<1||pages>MAX_PAGES) throw new IOException("Informe fuera del límite de páginas");
        if(!directory.isDirectory()&&!directory.mkdirs()) throw new IOException("Biblioteca no disponible");
        File temporary=File.createTempFile("informe-", ".pending", directory);
        File target=new File(directory,"informe-"+System.currentTimeMillis()+"-"+UUID.randomUUID()+".pdf");
        try {
            PdfDocument document=new PdfDocument();
            try {
                for(int p=0;p<pages;p++) {
                    PdfDocument.Page page=document.startPage(new PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,p+1).create());
                    try {
                        Canvas canvas=page.getCanvas();
                        for(int i=p*perPage;i<Math.min(lines.size(),(p+1)*perPage);i++) {
                            ReportTextLayout.Line row=lines.get(i);
                            paint.setColor(row.heading?0xff1a4464:0xff172335);
                            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,row.heading?Typeface.BOLD:Typeface.NORMAL));
                            paint.setTextSize(row.heading?12:11);
                            canvas.drawText(row.text,MARGIN+(row.table?4:0),MARGIN+(i%perPage+1)*LINE,paint);
                        }
                        paint.setTextSize(10); paint.setColor(0xff4a5b70);
                        canvas.drawText((p+1)+" / "+pages, MARGIN, HEIGHT-MARGIN+10,paint);
                    } finally { document.finishPage(page); }
                }
                try(FileOutputStream output=new FileOutputStream(temporary)) {
                    document.writeTo(output); output.getFD().sync();
                }
            } finally { document.close(); }
            if(temporary.length()<5||temporary.length()>MAX_BYTES)
                throw new IOException("PDF vacío o demasiado grande");
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(temporary,ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer=new PdfRenderer(fd)) {
                if(renderer.getPageCount()!=pages) throw new IOException("PDF no verificable");
            }
            // Unique name chosen by app; never replace an existing report.
            Files.move(temporary.toPath(),target.toPath());
            if(!target.isFile()||target.length()<5) throw new IOException("No se pudo conservar el PDF");
            return target;
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
}
