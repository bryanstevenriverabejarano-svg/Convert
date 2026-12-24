package salve.presentation.ui;

import java.io.*;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Local-only PDF staging. The original, sibling files and historical directories never become share URI roots. */
final class SelectedPdfFilePolicy {
    static final long MAX_BYTES=64L*1024*1024, RETENTION_MS=24L*60*60*1000;
    private static final String PREFIX="salve-selected-";
    private SelectedPdfFilePolicy() {}

    static File stage(File source,File docs,File reports,File cache,BooleanSupplier active) throws IOException {
        if (source==null || cache==null || active==null || !active.getAsBoolean()) throw new IOException("Selección no autorizada");
        File original=source.getCanonicalFile();
        if (!original.isFile() || !original.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")
                || !(inside(original,docs) || inside(original,reports)) || original.length()<5 || original.length()>MAX_BYTES)
            throw new IOException("PDF fuera del ámbito aprobado");
        File root=cache.getCanonicalFile(), folder=new File(root,"pdf-share");
        if ((!folder.isDirectory() && !folder.mkdirs()) || !folder.getCanonicalFile().getParentFile().equals(root))
            throw new IOException("No hay carpeta de transferencia válida");
        long expiry=System.currentTimeMillis()-RETENTION_MS;
        File[] stale=folder.listFiles();
        if(stale!=null) for(File f:stale) if(f.isFile() && f.getName().startsWith(PREFIX)
                && f.lastModified()<expiry && f.getCanonicalFile().getParentFile().equals(folder.getCanonicalFile())) f.delete();
        File target=File.createTempFile(PREFIX,".pdf",folder);
        boolean success=false;
        try {
            try(InputStream in=new BufferedInputStream(new FileInputStream(original));
                OutputStream out=new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] magic=new byte[5];
                int offset=0;
                while(offset<magic.length){int n=in.read(magic,offset,magic.length-offset); if(n<0)break; offset+=n;}
                if(offset!=5 || !java.util.Arrays.equals(magic,new byte[]{37,80,68,70,45}))
                    throw new IOException("El archivo seleccionado no es un PDF");
                out.write(magic);
                long total=5; byte[] buffer=new byte[8192]; int n;
                while((n=in.read(buffer))!=-1) {
                    if(!active.getAsBoolean() || total>MAX_BYTES-n) throw new IOException("Transferencia cancelada o demasiado grande");
                    out.write(buffer,0,n); total+=n;
                }
            }
            if (!active.getAsBoolean()) throw new IOException("Sesión revocada");
            success=true;
            return target;
        } finally { if(!success) target.delete(); }
    }

    private static boolean inside(File file,File root) throws IOException {
        return root!=null && file.getPath().startsWith(root.getCanonicalPath()+File.separator);
    }
}
