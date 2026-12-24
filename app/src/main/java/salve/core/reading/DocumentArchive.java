package salve.core.reading;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Text is durable before the atomic metadata index references it. No path is derived from a title. */
public final class DocumentArchive {
    private DocumentArchive() {}
    public static String write(File dir,String text,BooleanSupplier current) {
        if(text==null || current==null || !current.getAsBoolean())return null;
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        if(bytes.length==0 || bytes.length>DocumentReading.MAX_DOCUMENT_BYTES)return null;
        File temporary=null;
        try {
            if(!dir.isDirectory() && !dir.mkdirs())return null;
            temporary=File.createTempFile("cuento-", ".pending",dir);
            try(FileOutputStream out=new FileOutputStream(temporary)){out.write(bytes);out.getFD().sync();}
            if(!current.getAsBoolean())return null;
            File target=new File(dir,"cuento-"+UUID.randomUUID()+".txt");
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
            return java.util.Arrays.equals(bytes,Files.readAllBytes(target.toPath()))?target.getName():null;
        }catch(Exception failure){return null;}
        finally{if(temporary!=null)try{Files.deleteIfExists(temporary.toPath());}catch(Exception ignored){}}
    }
    public static String read(File dir,String file) {
        if(!StoryShelf.validFile(file))return null;
        try {
            File root=dir.getCanonicalFile(), candidate=new File(root,file).getCanonicalFile();
            if(!root.equals(candidate.getParentFile()) || !candidate.isFile() || candidate.length()>DocumentReading.MAX_DOCUMENT_BYTES)return null;
            byte[] data=Files.readAllBytes(candidate.toPath());
            if(data.length>DocumentReading.MAX_DOCUMENT_BYTES)return null;
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString();
        }catch(Exception unreadable){return null;}
    }
}
