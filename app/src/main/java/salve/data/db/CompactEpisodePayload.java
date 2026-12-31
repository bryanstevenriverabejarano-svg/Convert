package salve.data.db;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.util.zip.*;

/** Experimental reversible text+legacy-binary codec. No files, network or live migration. */
public final class CompactEpisodePayload {
 private static final int MAGIC=0x53435031; // SCP1
 private static final int MAX_FIELD=2*1024*1024;
 private static final int MAX_RAW=12+2*MAX_FIELD;
 public static final class Encoded {
   public final byte[] payload,digest;
   Encoded(byte[] payload,byte[] digest){this.payload=payload;this.digest=digest;}
 }
 public static final class Decoded {
   public final String text,binary;
   Decoded(String text,String binary){this.text=text;this.binary=binary;}
 }
 private CompactEpisodePayload(){}
 public static Encoded encode(String text,String binary)throws IOException{
   byte[] a=bytes(text),b=bytes(binary);
   ByteBuffer packed=ByteBuffer.allocate(12+(a==null?0:a.length)+(b==null?0:b.length)).order(ByteOrder.BIG_ENDIAN);
   packed.putInt(MAGIC).putInt(a==null?-1:a.length).putInt(b==null?-1:b.length);
   if(a!=null)packed.put(a);if(b!=null)packed.put(b);
   byte[] raw=packed.array();
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(DeflaterOutputStream z=new DeflaterOutputStream(out)){z.write(raw);}
   byte[] compressed=out.toByteArray();
   boolean useCompressed=compressed.length<raw.length;
   byte[] chosen=useCompressed?compressed:raw;byte[] envelope=new byte[1+chosen.length];
   envelope[0]=(byte)(useCompressed?1:0);System.arraycopy(chosen,0,envelope,1,chosen.length);
   return new Encoded(envelope,sha(raw));
 }
 public static Decoded decode(byte[] payload,byte[] digest)throws IOException{
   if(payload==null||digest==null||digest.length!=32||payload.length<2||payload.length>MAX_RAW+65536)throw new IOException("Invalid envelope");
   final byte[] raw;
   if(payload[0]==0){if(payload.length-1>MAX_RAW)throw new IOException("Payload exceeds bound");raw=java.util.Arrays.copyOfRange(payload,1,payload.length);}
   else if(payload[0]==1){
      ByteArrayOutputStream out=new ByteArrayOutputStream();
      try(InflaterInputStream z=new InflaterInputStream(new ByteArrayInputStream(payload,1,payload.length-1))){
        byte[] buffer=new byte[8192];int count;
        while((count=z.read(buffer))!=-1){if(out.size()+count>MAX_RAW)throw new IOException("Payload exceeds bound");out.write(buffer,0,count);}
      }
      raw=out.toByteArray();
   }else throw new IOException("Unknown encoding");
   if(raw.length<12||!MessageDigest.isEqual(sha(raw),digest))throw new IOException("Invalid payload digest");
   ByteBuffer in=ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN);
   if(in.getInt()!=MAGIC)throw new IOException("Unknown payload version");
   int a=in.getInt(),b=in.getInt();
   if(a < -1 || b < -1 || a>MAX_FIELD || b>MAX_FIELD || (long)Math.max(0,a)+Math.max(0,b)!=in.remaining())throw new IOException("Invalid field lengths");
   return new Decoded(read(in,a),read(in,b));
 }
 private static String read(ByteBuffer in,int len)throws IOException{
   if(len==-1)return null;byte[] b=new byte[len];in.get(b);
   return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();
 }
 private static byte[] bytes(String s)throws IOException{
   if(s==null)return null;if(s.length()>MAX_FIELD)throw new IOException("Input too long");
   ByteBuffer b=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(s));
   if(b.remaining()>MAX_FIELD)throw new IOException("Input too long");byte[] out=new byte[b.remaining()];b.get(out);return out;
 }
 private static byte[] sha(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}}
}
