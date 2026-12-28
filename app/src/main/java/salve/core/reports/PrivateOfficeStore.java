package salve.core.reports;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Shared app-local Office storage. All write/restore operations are receipt-verified and format-specific. */
final class PrivateOfficeStore<T> {
    private static final int MAX_BYTES=1024*1024;
    private final String DIRECTORY;
    private final Pattern FILE;
    private final Verifier<T> verifier;
    interface Verifier<T> { T read(Path file)throws IOException; }
    PrivateOfficeStore(String directory, Pattern file,Verifier<T> verifier) {
        this.DIRECTORY=directory;this.FILE=file;this.verifier=verifier;
    }
    static final class Receipt {
        final String filename,sha256;
        final int bytes;
        private Receipt(String name,String hash,int size){filename=name;sha256=hash;bytes=size;}
    }
    private Path directory(File files,boolean create)throws IOException {
        Path root=files.toPath().toRealPath(), dir=root.resolve(DIRECTORY);
        if(create&&!Files.exists(dir,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(dir);
        if(Files.isSymbolicLink(dir)||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) throw new IOException("invalid directory");
        Path real=dir.toRealPath();
        if(!real.getParent().equals(root)) throw new IOException("outside root");
        return real;
    }
    private static String hash(Path path)throws IOException {
        MessageDigest d;
        try {d=MessageDigest.getInstance("SHA-256");} catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        try(InputStream in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)) {
            byte[] buf=new byte[4096];int n,total=0;
            while((n=in.read(buf))!=-1) {total+=n;if(total>MAX_BYTES)throw new IOException("size"); d.update(buf,0,n);}
        }
        StringBuilder s=new StringBuilder();for(byte b:d.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    static Map<String,String> parts(Path path,Set<String> expected)throws IOException {
        Map<String,String> parts=new HashMap<>();
        try(ZipFile zip=new ZipFile(path.toFile(), StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> it=zip.entries();
            while(it.hasMoreElements()) {
                ZipEntry e=it.nextElement();String name=e.getName();
                if(!expected.contains(name)||parts.containsKey(name)||e.isDirectory()||e.getSize()<0||e.getSize()>MAX_BYTES) throw new IOException("invalid package");
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                try(InputStream in=zip.getInputStream(e)) {
                    byte[] b=new byte[4096];int n;
                    while((n=in.read(b))!=-1){if(data.size()+n>MAX_BYTES)throw new IOException("entry limit");data.write(b,0,n);}
                }
                if(data.size()!=e.getSize())throw new IOException("entry size");
                java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(data.toByteArray());
                if(crc.getValue()!=e.getCrc())throw new IOException("CRC");
                parts.put(name,StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data.toByteArray())).toString());
            }
        }
        if(!parts.keySet().equals(expected))throw new IOException("missing package parts");
        return parts;
    }
    private Path path(File files,Receipt r)throws IOException{
        if(r==null||!FILE.matcher(r.filename).matches()||r.bytes<=0||r.bytes>MAX_BYTES||!r.sha256.matches("[a-f0-9]{64}"))throw new IOException("receipt");
        Path p=directory(files,false).resolve(r.filename);
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(p)||Files.size(p)!=r.bytes||!hash(p).equals(r.sha256))throw new IOException("file changed");
        return p;
    }
    Receipt write(File files,String name,byte[] bytes,T expected,BooleanSupplier authorized)throws IOException {
        if(!authorized.getAsBoolean())throw new IOException("authorization");
        if(name==null||!FILE.matcher(name).matches()||bytes==null||bytes.length<=0||bytes.length>MAX_BYTES)throw new IOException("file name or size");
        Path p=directory(files,true).resolve(name), marker=p.resolveSibling(name+".receipt");boolean created=false, marked=false;
        try {
            try(OutputStream out=Files.newOutputStream(p,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){created=true;out.write(bytes);}
            Receipt receipt=new Receipt(name,hash(p),bytes.length);
            T preview=verifier.read(path(files,receipt));
            if(!preview.equals(expected))throw new IOException("preview changed");
            if(!authorized.getAsBoolean())throw new IOException("authorization revoked");
            try(OutputStream out=Files.newOutputStream(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
                marked=true;out.write((receipt.sha256+"|"+receipt.bytes).getBytes(StandardCharsets.UTF_8));
            }
            if(!authorized.getAsBoolean())throw new IOException("authorization revoked");
            return receipt;
        }catch(IOException|RuntimeException e){if(marked)Files.deleteIfExists(marker);if(created)Files.deleteIfExists(p);throw e;}
    }
    File verifiedFile(File files,Receipt r)throws IOException{Path p=path(files,r);verifier.read(p);return p.toFile();}
    T read(File files,Receipt r)throws IOException{return verifier.read(path(files,r));}
    private Receipt recorded(File files,String name)throws IOException {
        if(name==null||!FILE.matcher(name).matches())throw new IOException("name");
        Path marker=directory(files,false).resolve(name+".receipt");
        if(Files.isSymbolicLink(marker)||!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||Files.size(marker)>80)throw new IOException("receipt missing");
        String raw;
        try(InputStream in=Files.newInputStream(marker,LinkOption.NOFOLLOW_LINKS)){
            byte[] data=new byte[81];int n=0,c;while((c=in.read())!=-1){if(n==80)throw new IOException("receipt size");data[n++]=(byte)c;}
            raw=new String(data,0,n,StandardCharsets.UTF_8);
        }
        if(!raw.matches("[a-f0-9]{64}\\|[0-9]{1,7}"))throw new IOException("receipt syntax");
        String[] parts=raw.split("\\|",-1);
        return new Receipt(name,parts[0],Integer.parseInt(parts[1]));
    }
    Receipt restore(File files,String name,String sha,int bytes)throws IOException{
        Receipt r=recorded(files,name);
        if(!r.sha256.equals(sha)||r.bytes!=bytes)throw new IOException("receipt mismatch");
        verifiedFile(files,r);return r;
    }
    List<Receipt> list(File files)throws IOException{
        if(!Files.exists(files.toPath().resolve(DIRECTORY),LinkOption.NOFOLLOW_LINKS))return Collections.emptyList();
        List<Path> paths=new ArrayList<>();
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(directory(files,false))){
            for(Path p:entries)if(FILE.matcher(p.getFileName().toString()).matches()&&Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))paths.add(p);
        }
        paths.sort(Comparator.comparingLong((Path p)->p.toFile().lastModified()).reversed());
        List<Receipt> result=new ArrayList<>();
        for(Path p:paths){if(result.size()>=8)break;try{Receipt r=recorded(files,p.getFileName().toString());verifiedFile(files,r);result.add(r);}catch(IOException ignored){}}
        return Collections.unmodifiableList(result);
    }
}
