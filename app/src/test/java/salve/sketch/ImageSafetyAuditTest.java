package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;import java.net.*;import java.io.*;import java.util.concurrent.atomic.AtomicInteger;
public class ImageSafetyAuditTest {
 @Test public void restrictsUntrustedUrlsAndPorts(){
  assertFalse(ImageReferenceSearch.publicHttps("https://fixture.local./x"));
  assertFalse(ImageReferenceSearch.publicHttps("https://fixture.example:8443/x"));
  assertTrue(ImageReferenceSearch.publicHttps("https://fixture.example:443/x"));
  assertFalse(ImageReferenceSearch.allowedImage("https://commons.wikimedia.org/wiki/Special:FilePath/fake%2Fname?width=480"));
  assertFalse(ImageReferenceSearch.allowedImage("https://commons.wikimedia.org/wiki/Special:FilePath/fake.png?next=1"));
 }
 @Test public void nonGlobalAddressesRejectedWithoutDns()throws Exception{
  assertTrue(ImageReferenceSearch.privateAddress(InetAddress.getByAddress(new byte[]{(byte)198,18,0,1})));
  assertTrue(ImageReferenceSearch.privateAddress(InetAddress.getByAddress(new byte[]{(byte)192,0,2,1})));
  assertFalse(ImageReferenceSearch.privateAddress(InetAddress.getByAddress(new byte[]{(byte)208,80,(byte)154,(byte)240})));
 }
 @Test public void noRequestsForZeroAndTransportBudgetEnforced()throws Exception{
  AtomicInteger n=new AtomicInteger();ImageReferenceSearch s=new ImageReferenceSearch((u,m)->{n.incrementAndGet();return new byte[3];});
  assertTrue(s.search("cat",0).isEmpty());assertEquals(0,n.get());
  try{s.download(new ImageReferenceSearch.Candidate("x","https://fixture.example/x","",false),2);fail();}catch(IOException expected){}
  assertEquals(1,n.get());
 }
 @Test public void diagnosticsDoNotEchoRemotePayloadOrException()throws Exception{
  assertFalse(ImageReferenceSearch.snippet("<html> private-token-473 </html>").contains("private-token-473"));
  ImageReferenceSearch s=new ImageReferenceSearch((u,m)->{throw new IOException("private-token-473");}).budget(1000);
  try{s.search("cat",2);fail();}catch(IOException expected){assertFalse(expected.toString().contains("private-token-473"));}
  assertFalse(s.diagnostic().contains("private-token-473"));
 }
 @Test public void focusRecountsKeptGeometry(){
  ImageTracer.Result traced=new ImageTracer.Result(Arrays.asList(new float[]{0,0,100,0},new float[]{0,0,0,10}),1,new ImageTracer.Geometry(2,1,1,0,0,0,2,0,1));
  ImageTracer.Geometry g=ImageReferenceSearch.focus(traced,1).geometry;
  assertEquals(1,g.strokes);assertEquals(1,g.lines);assertEquals(1,g.horizontal);assertEquals(0,g.vertical);
 }
 @Test public void dimensionsRejectedBeforeAllocation(){
  try{ImageTracer.trace(new int[0],65536,65536,1600);fail();}catch(IllegalArgumentException expected){}
  try{ImageTracer.trace(new int[321*8],321,8,1600);fail();}catch(IllegalArgumentException expected){}
 }
 @Test public void resamplingRejectsZeroAndNan(){
  for(float step:new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY})try{ImageTracer.resample(new float[]{0,0,10,10},step);fail();}catch(IllegalArgumentException expected){}
 }
 @Test public void actualOutputRespectsPointBudget(){
  int w=80;int[] pixels=new int[w*w];Arrays.fill(pixels,0xffffffff);
  for(int y=15;y<65;y++)for(int x=15;x<65;x++)if(x<18||x>61||y<18||y>61)pixels[y*w+x]=0xff111111;
  ImageTracer.Result r=ImageTracer.trace(pixels,w,w,8);
  assertFalse(r.strokes.isEmpty());int points=0;for(float[] p:r.strokes)points+=p.length/2;assertTrue(points<=8);assertEquals(r.strokes.size(),r.geometry.strokes);
 }
 @Test public void changingBackgroundCannotAffectCutoutPixels(){int w=16,h=16;int[] a=new int[w*h],b=new int[w*h];float[] m=new float[w*h];Arrays.fill(a,0xff000000);Arrays.fill(b,0xffffffff);for(int y=4;y<12;y++)for(int x=4;x<12;x++){int i=y*w+x;m[i]=1; a[i]=b[i]=0xff808080;}assertArrayEquals(SubjectMask.cutout(a,m,w,h),SubjectMask.cutout(b,m,w,h));}
 @Test public void masksRejectBadSizeNanAndInvertedCrop(){
  assertFalse(SubjectMask.usable(new float[]{1,0,0,0},-2,-2));
  float[] invalid={1,Float.NaN,0,0};assertFalse(SubjectMask.usable(invalid,2,2));assertNull(SubjectMask.bounds(invalid,2,2));
  try{SubjectMask.cropResize(new float[]{1,0,0,0},2,2,new float[]{1,1,0,0},2,2);fail();}catch(IllegalArgumentException expected){}
 }
}
