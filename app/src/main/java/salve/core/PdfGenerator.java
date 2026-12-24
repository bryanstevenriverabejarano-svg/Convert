package salve.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Environment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;

/** Creates PDF files in an app-owned directory. Writes a provisional file before publishing. */
public class PdfGenerator {
    private final Context ctx;
    public PdfGenerator(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    public File crearPdfDesdeImagenes(List<Bitmap> imagenes, String nombreBase) throws IOException {
        if (imagenes == null || imagenes.isEmpty()) throw new IllegalArgumentException("No hay imágenes");
        PdfDocument pdf = new PdfDocument();
        try {
            int number = 1;
            for (Bitmap bmp : imagenes) {
                if (bmp == null) continue;
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(bmp.getWidth(), bmp.getHeight(), number++).create();
                PdfDocument.Page page = pdf.startPage(info);
                try { page.getCanvas().drawBitmap(bmp, 0, 0, null); }
                finally { pdf.finishPage(page); }
            }
            if (number == 1) throw new IllegalArgumentException("No hay imágenes válidas");
            return write(pdf, ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), nombreBase);
        } finally { pdf.close(); }
    }

    public interface PageSource {Bitmap decode(int index)throws Exception;}
    public File crearPdfDesdeFuente(int count,String base,PageSource source,java.util.function.BooleanSupplier current)throws Exception{
        if(count<1||count>12)throw new IOException("Cantidad de imágenes inválida");PdfDocument pdf=new PdfDocument();
        try{for(int i=0;i<count;i++){if(!current.getAsBoolean())throw new java.io.InterruptedIOException();Bitmap bitmap=source.decode(i);if(bitmap==null)throw new IOException("Imagen inválida");
            try{if(!current.getAsBoolean())throw new java.io.InterruptedIOException();PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(bitmap.getWidth(),bitmap.getHeight(),i+1).create());try{page.getCanvas().drawBitmap(bitmap,0,0,null);}finally{pdf.finishPage(page);}}finally{bitmap.recycle();}}
            if(!current.getAsBoolean())throw new java.io.InterruptedIOException();File done=write(pdf,ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),base);if(!current.getAsBoolean()){done.delete();throw new java.io.InterruptedIOException();}return done;
        }finally{pdf.close();}
    }

    public boolean crearPdfDesdeImagenes(Boolean flag, List<Bitmap> imagenes, String nombreBase) {
        try { return crearPdfDesdeImagenes(imagenes, nombreBase).isFile(); }
        catch (Exception e) { return false; }
    }

    public File crearPdfDesdeTexto(String contenido, String nombreBase) throws IOException {
        return paragraphs(content(contenido), ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), nombreBase);
    }

    /** The report library publishes this private provisional PDF itself. */
    public File crearPdfPrivadoDesdeTexto(String contenido) throws IOException {
        return paragraphs(content(contenido), ctx.getCacheDir(), "salve-autonomo");
    }

    private static List<String> content(String contenido) {
        if (contenido == null || contenido.trim().isEmpty()) throw new IllegalArgumentException("El contenido está vacío");
        if (contenido.length() > 1_000_000) throw new IllegalArgumentException("Texto demasiado grande");
        return Arrays.asList(contenido.replace("\r\n", "\n").replace('\r','\n').split("\n\n", -1));
    }

    public File crearPdfDesdeParrafos(List<String> parrafos, String nombreBase) throws IOException {
        return paragraphs(parrafos, ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), nombreBase);
    }

    private File paragraphs(List<String> parrafos, File directory, String nombreBase) throws IOException {
        if (parrafos == null || parrafos.isEmpty()) throw new IllegalArgumentException("La lista de párrafos está vacía");
        long count = 0;
        for (String p : parrafos) {
            if (p != null) count += p.length();
            if (count > 1_000_000) throw new IllegalArgumentException("Texto demasiado grande");
        }
        final int pageW = 595, pageH = 842, margin = 40, lineHeight = 18, usableW = pageW - margin * 2;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(12f);
        paint.setColor(0xFF000000);
        paint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        PdfDocument pdf = new PdfDocument();
        PdfDocument.Page page = null;
        try {
            int pageNum = 1, y = margin + 20;
            page = pdf.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
            for (String p : parrafos) {
                for (String line : PdfTextLayout.wrap(p, usableW, paint::measureText)) {
                    if (y + lineHeight > pageH - margin) {
                        PdfDocument.Page finished = page; page = null; pdf.finishPage(finished);
                        page = pdf.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create());
                        y = margin + 20;
                    }
                    page.getCanvas().drawText(line, margin, y, paint);
                    y += lineHeight;
                }
                y += lineHeight;
            }
            PdfDocument.Page finished = page; page = null; pdf.finishPage(finished);
            return write(pdf, directory, nombreBase);
        } finally {
            try { if (page != null) pdf.finishPage(page); }
            finally { pdf.close(); }
        }
    }

    private static File write(PdfDocument pdf, File dir, String base) throws IOException {
        if (dir == null || (!dir.exists() && !dir.mkdirs()) || !dir.isDirectory())
            throw new IOException("Directorio PDF no disponible");
        if (base == null || !base.matches("[A-Za-z0-9_-]{1,80}"))
            throw new IllegalArgumentException("Nombre de PDF inválido");
        java.nio.file.Path stage = Files.createTempFile(dir.toPath(), ".pdf-", ".part");
        File out = new File(dir, base + "-" + java.util.UUID.randomUUID() + ".pdf");
        try {
            try (FileOutputStream stream = new FileOutputStream(stage.toFile())) { pdf.writeTo(stream); stream.getFD().sync(); }
            if (Files.size(stage) == 0 || out.exists()) throw new IOException("PDF provisional inválido");
            Files.move(stage, out.toPath(), StandardCopyOption.ATOMIC_MOVE);
            return out;
        } finally { Files.deleteIfExists(stage); }
    }
}
