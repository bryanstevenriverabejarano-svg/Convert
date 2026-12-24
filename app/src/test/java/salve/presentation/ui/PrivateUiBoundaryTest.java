package salve.presentation.ui;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrivateUiBoundaryTest {
 @Test public void reviewedImportCannotCrossSessionOrRepeat(){
  PrivateUiReview r=new PrivateUiReview(3,10);
  assertFalse(r.consume(4,11));assertFalse(r.consume(3,12));
  r=new PrivateUiReview(3,10);assertTrue(r.consume(3,11));assertFalse(r.consume(3,12));
  r=new PrivateUiReview(3,10);assertFalse(r.consume(3,120_011));
  r=new PrivateUiReview(3,10);r.cancel();assertFalse(r.consume(3,11));
 }
 @Test public void inputLimitUsesActualBytes()throws Exception{
  assertArrayEquals(new byte[]{1,2},PrivateUiInput.read(new ByteArrayInputStream(new byte[]{1,2}),2,()->true));
  try{PrivateUiInput.read(new ByteArrayInputStream(new byte[]{1,2,3}),2,()->true);fail();}catch(IOException expected){}
 }
 @Test public void cancellationBeforeWritingBufferedData()throws Exception{
  AtomicInteger checks=new AtomicInteger();ByteArrayOutputStream out=new ByteArrayOutputStream();
  try{PrivateUiInput.copy(new ByteArrayInputStream(new byte[]{1,2,3}),out,3,()->checks.incrementAndGet()<2);fail();}
  catch(InterruptedIOException expected){assertEquals(0,out.size());}
 }
 @Test public void pdfExtractionCannotExceedBound()throws Exception{
  PrivateUiInput.TextLimit w=new PrivateUiInput.TextLimit(()->true);
  char[] text=new char[PrivateUiInput.MAX_TEXT];w.write(text,0,text.length);
  try{w.write(new char[]{'b'},0,1);fail();}catch(IOException expected){}
 }
}
