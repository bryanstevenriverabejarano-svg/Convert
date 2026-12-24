package salve.presentation.ui;

import android.util.Log;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import com.google.gson.*;

/** Bounded, non-following model inventory and verified copies. */
final class ModelFiles {
    private ModelFiles() {}
    private static final int MAX_DEPTH=8, MAX_ENTRIES=20000, MAX_CONFIG=1024*1024;
    private static boolean safe(File f) {
        try {
            if(f==null) return false;
            for(File p=f.getAbsoluteFile();p!=null;p=p.getParentFile())
                if(Files.isSymbolicLink(p.toPath())) return false;
            return true;
        } catch(RuntimeException e){return false;}
    }
    private static final class Walk {
        int count;
        final Set<String> seen=new HashSet<>();
        void enter(File f,int depth)throws IOException {
            if(depth>MAX_DEPTH || ++count>MAX_ENTRIES || !safe(f)
                    || !seen.add(f.getCanonicalPath())) throw new IOException("Ruta o límite inválido");
        }
    }
    private static File[] children(File dir)throws IOException {
        File[] list=dir.listFiles();
        if(list==null || list.length>MAX_ENTRIES)throw new IOException("Carpeta no legible o demasiado grande");
        return list;
    }
    static long folderSize(File f) {
        try{return size(f,0,new Walk());}catch(Exception e){return 0;}
    }
    private static long size(File f,int d,Walk w)throws IOException {
        w.enter(f,d);
        if(f.isFile())return f.length();
        if(!f.isDirectory())throw new IOException("Archivo no regular");
        long n=0;
        for(File c:children(f))n=Math.addExact(n,size(c,d+1,w));
        return n;
    }
    static boolean containsGguf(File dir) {
        List<File> files=new ArrayList<>(); scanGguf(dir,files,0);
        for(File f:files)if(f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".gguf"))return true;
        return false;
    }
    static String humanGB(long bytes){return String.format(Locale.US,"%.2f GB",bytes/1073741824.0);}
    static boolean hasMlcConfig(File dir) {
        if(!safe(dir)||!dir.isDirectory())return false;
        File cfg=new File(dir,"mlc-chat-config.json");
        if(!safe(cfg)||!cfg.isFile()||cfg.length()<=0||cfg.length()>MAX_CONFIG)return false;
        try(InputStream in=new FileInputStream(cfg)){
            byte[] data=new byte[MAX_CONFIG+1];int n=0,r;
            while(n<data.length&&(r=in.read(data,n,data.length-n))>0)n+=r;
            if(n>MAX_CONFIG)return false;
            JsonObject obj=JsonParser.parseString(new String(data,0,n,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            return obj.has("model_type") && obj.get("model_type").isJsonPrimitive()
                && obj.has("model_config") && obj.get("model_config").isJsonObject();
        }catch(Exception e){return false;}
    }
    static boolean looksLikeModelDir(File dir){return hasMlcConfig(dir);}
    private static boolean artifact(File f) {
        if(!safe(f)||!f.isFile()||f.length()<8)return false;
        String n=f.getName().toLowerCase(Locale.ROOT);
        try(InputStream in=new FileInputStream(f)){
            byte[] h=new byte[8]; if(in.read(h)!=8)return false;
            if(n.endsWith(".gguf"))return h[0]=='G'&&h[1]=='G'&&h[2]=='U'&&h[3]=='F'
                && h[4]>=1&&h[4]<=3&&h[5]==0&&h[6]==0&&h[7]==0&&f.length()>=24;
            if(n.endsWith(".task"))return h[0]=='P'&&h[1]=='K'&&h[2]==3&&h[3]==4&&f.length()>=22;
            // LiteRT-LM container magic (header only; actual integrity belongs to model loader).
            if(n.endsWith(".litertlm"))return f.length()>=16384 && new String(h,java.nio.charset.StandardCharsets.US_ASCII).equals("LITERTLM");
        }catch(IOException ignored){}
        return false;
    }
    static long modelSize(File f){return folderSize(f);}
    static void scanGguf(File dir,List<File> out,int depth){scan(dir,out,depth,false);}
    static void scanZipFiles(File dir,List<File> out){scan(dir,out,0,true);}
    private static void scan(File f,List<File> out,int d,boolean zip){
        List<File> next=new ArrayList<>();
        try{scanInner(f,next,d,new Walk(),zip);for(File n:next)if(!out.contains(n))out.add(n);}
        catch(Exception e){Log.w("SalveDL/Inventory","Inventario parcial descartado");}
    }
    private static void scanInner(File f,List<File> out,int d,Walk w,boolean zip)throws IOException{
        if(!safe(f)||!f.exists()||d>MAX_DEPTH)return;
        w.enter(f,d);
        if(f.isDirectory()){
            if(!zip&&looksLikeModelDir(f)){out.add(f.getCanonicalFile());return;}
            for(File c:children(f)){
                String n=c.getName().toLowerCase(Locale.ROOT);
                if(c.isDirectory()&&(n.equals("android")||n.equals("data")||n.equals("obb")))continue;
                scanInner(c,out,d+1,w,zip);
            }
        }else if(zip?f.isFile()&&f.getName().toLowerCase(Locale.ROOT).endsWith(".zip"):artifact(f))
            out.add(f.getCanonicalFile());
    }
    static long totalSize(List<File> files){
        try {
            List<File> sorted=new ArrayList<>();
            for(File f:files)if(safe(f))sorted.add(f.getCanonicalFile());
            sorted.sort(Comparator.comparingInt(f->f.getPath().length()));
            List<Path> covered=new ArrayList<>();long total=0;
            for(File f:sorted){
                Path p=f.toPath();boolean duplicate=false;
                for(Path c:covered)if(p.startsWith(c)){duplicate=true;break;}
                if(!duplicate){total=Math.addExact(total,modelSize(f));covered.add(p);}
            }
            return total;
        }catch(Exception e){return 0;}
    }
    private static void distinct(File src,File dst)throws IOException{
        if(!safe(src)||!safe(dst)||Files.exists(dst.toPath(),LinkOption.NOFOLLOW_LINKS)
                ||src.getCanonicalFile().equals(dst.getCanonicalFile())
                ||dst.getCanonicalFile().toPath().startsWith(src.getCanonicalFile().toPath()))
            throw new IOException("Destino existente, alias o inseguro");
        File p=dst.getAbsoluteFile().getParentFile();
        if(p==null||!p.isDirectory())throw new IOException("Destino padre inválido");
    }
    private static byte[] digest(File f)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
        return md.digest();
    }
    private static void copyRaw(File src,File dst)throws Exception{
        if(!safe(src)||!src.isFile())throw new IOException("Origen no regular");
        long length=src.length();byte[] before=digest(src);
        try(InputStream in=new FileInputStream(src);FileOutputStream out=new FileOutputStream(dst)){
            byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();
        }
        if(length!=dst.length()||src.length()!=length||!Arrays.equals(before,digest(dst))||!Arrays.equals(before,digest(src)))
            throw new IOException("Copia no verificada");
    }
    static void copyFile(File src,File dst)throws Exception{
        distinct(src,dst);File temp=File.createTempFile(".salve-copy-",".part",dst.getAbsoluteFile().getParentFile());
        try{copyRaw(src,temp);Files.move(temp.toPath(),dst.toPath());}finally{temp.delete();}
    }
    private static void copyTree(File src,File dst,int d,Walk w)throws Exception{
        w.enter(src,d);
        if(src.isDirectory()){
            if(!dst.isDirectory()&&!dst.mkdir())throw new IOException("No se pudo crear carpeta");
            for(File child:children(src))copyTree(child,new File(dst,child.getName()),d+1,w);
        }else{if(!dst.createNewFile())throw new IOException("Destino existente");copyRaw(src,dst);}
    }
    static void copyDir(File src,File dst)throws Exception{
        distinct(src,dst);
        if(!src.isDirectory())throw new IOException("Origen no es carpeta");
        File temp=Files.createTempDirectory(dst.getAbsoluteFile().getParentFile().toPath(),".salve-copy-").toFile();
        try{copyTree(src,temp,0,new Walk());Files.move(temp.toPath(),dst.toPath());}finally{deleteDirRecursive(temp);}
    }
    static boolean moveFileWithFallback(File src,File dst){
        try{copyFile(src,dst);return safe(src)&&Arrays.equals(digest(src),digest(dst))&&src.delete()&&!src.exists();}
        catch(Exception e){Log.w("SalveDL/Migrate","Movimiento no confirmado");return false;}
    }
    static boolean moveDirWithFallback(File src,File dst){
        try{copyDir(src,dst);return equalTree(src,dst,0,new Walk())&&deleteTree(src,0,new Walk())&&!src.exists();}
        catch(Exception e){Log.w("SalveDL/Migrate","Movimiento no confirmado");return false;}
    }
    private static boolean equalTree(File src,File dst,int d,Walk w)throws Exception{
        w.enter(src,d);
        if(!safe(dst))return false;
        if(src.isDirectory()){
            if(!dst.isDirectory())return false;
            File[] a=children(src),b=children(dst);
            if(a.length!=b.length)return false;
            for(File c:a)if(!equalTree(c,new File(dst,c.getName()),d+1,w))return false;
            return true;
        }
        return src.isFile()&&dst.isFile()&&src.length()==dst.length()&&Arrays.equals(digest(src),digest(dst));
    }
    private static boolean deleteTree(File f,int d,Walk w)throws IOException{
        if(!f.exists())return true;w.enter(f,d);
        if(f.isDirectory())for(File c:children(f))if(!deleteTree(c,d+1,w))return false;
        return f.delete()&&!f.exists();
    }
    static void deleteDirRecursive(File dir){try{deleteTree(dir,0,new Walk());}catch(Exception e){Log.w("SalveDL/Migrate","Borrado no confirmado");}}
}
