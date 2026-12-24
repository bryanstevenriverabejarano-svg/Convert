package salve.presentation.ui;

import java.io.*;
import java.util.function.BooleanSupplier;
import java.nio.charset.StandardCharsets;

/** Bounded, cancellable untrusted input. Never trust display names or advertised file sizes. */
final class PrivateUiInput {
    static final int MAX_TEXT = 4_000_000;
    static final int MAX_CSV = 8_000_000;
    static final int MAX_PDF = 20_000_000;
    static final int MAX_IMAGE = 20_000_000;
    static final int MAX_IMAGES = 12;
    static final long MAX_MODEL = 16L * 1024 * 1024 * 1024;
    private PrivateUiInput() {}

    static void check(BooleanSupplier current) throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted() || current == null || !current.getAsBoolean())
            throw new InterruptedIOException("Operación cancelada.");
    }

    static long copy(InputStream in,OutputStream out,long max,BooleanSupplier current)throws IOException {
        if(in==null||out==null||max<=0)throw new IOException("Entrada no disponible.");
        byte[] buffer=new byte[64*1024];long total=0;
        for(;;){
            check(current);
            int n=in.read(buffer);if(n<0)break;if(n==0)continue;
            if(n>max-total)throw new IOException("Archivo demasiado grande.");
            check(current);out.write(buffer,0,n);total+=n;
        }
        check(current);return total;
    }

    static byte[] read(InputStream input,int max,BooleanSupplier current)throws IOException {
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            copy(in,out,max,current);return out.toByteArray();
        }
    }

    static String utf8(InputStream input,int max,BooleanSupplier current)throws IOException {
        byte[] data=read(input,max,current);
        return new String(data,StandardCharsets.UTF_8);
    }

    /** PDF text extraction must stop before creating an unbounded String. */
    static final class TextLimit extends Writer{
        private final StringBuilder content=new StringBuilder();private final BooleanSupplier current;
        TextLimit(BooleanSupplier current){this.current=current;}
        @Override public void write(char[] text,int start,int length)throws IOException{
            check(current);
            if(length<0||length>MAX_TEXT-content.length())throw new IOException("Documento demasiado grande.");
            content.append(text,start,length);
        }
        @Override public void flush(){} @Override public void close(){}
        String result()throws IOException{
            check(current);
            String value=content.toString();
            if(value.getBytes(StandardCharsets.UTF_8).length>MAX_TEXT)throw new IOException("Documento demasiado grande.");
            return value;
        }
    }
}
