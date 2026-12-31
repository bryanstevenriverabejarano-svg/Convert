package salve.core.reports;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
@RunWith(AndroidJUnit4.class)
public class ResearchReportDeviceTest {
 @Test public void actualRendererPreservesVerifiedSourceImageAndReceipt()throws Exception{
  Context target=InstrumentationRegistry.getInstrumentation().getTargetContext();File root=new File(target.getCacheDir(),"research-report-fixture-"+UUID.randomUUID());assertTrue(root.mkdir());
  Context fixture=new ContextWrapper(target){@Override public Context getApplicationContext(){return this;}@Override public File getFilesDir(){return root;}};
  Bitmap bitmap=Bitmap.createBitmap(40,20,Bitmap.Config.ARGB_8888);for(int y=0;y<20;y++)for(int x=0;x<40;x++)bitmap.setPixel(x,y,x<20?Color.RED:Color.BLUE);
  String page="https://example.org/pulpo",image="https://example.org/photo.webp";
  String body=ResearchReportSnapshot.body("Crea un informe PDF de tu investigacion anterior del pulpo con foto","pulpo","PARTIAL","Datos sintéticos de prueba.",List.of(page),page,image);
  try(IllustratedReportDraft draft=IllustratedReportDraft.fromVerifiedResearch(body,bitmap,"Fotografía pública de prueba; procedencia en el texto.",()->true)){
   bitmap.eraseColor(Color.GREEN);IsolatedReportReceipt receipt=draft.saveConfirmed(fixture,()->true);assertNotNull(receipt);assertTrue(receipt.matches(new File(root,IsolatedReportReceipt.DIRECTORY)));
   try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(receipt.file,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
    assertTrue(renderer.getPageCount()>=2);Bitmap rendered=Bitmap.createBitmap(595,842,Bitmap.Config.ARGB_8888);
    try(PdfRenderer.Page last=renderer.openPage(renderer.getPageCount()-1)){last.render(rendered,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);ReportImageLayout.Box b=ReportImageLayout.fit(40,20);int left=rendered.getPixel((int)(b.left+b.width()/4),(int)(b.top+b.height()/2));int right=rendered.getPixel((int)(b.left+3*b.width()/4),(int)(b.top+b.height()/2));assertTrue(Color.red(left)>180&&Color.blue(left)<70);assertTrue(Color.blue(right)>180&&Color.red(right)<70);}finally{rendered.recycle();}
   }
  }finally{bitmap.recycle();File dir=new File(root,IsolatedReportReceipt.DIRECTORY);if(dir.exists()){File[] files=dir.listFiles();if(files!=null)for(File file:files)Files.deleteIfExists(file.toPath());Files.deleteIfExists(dir.toPath());}Files.deleteIfExists(root.toPath());}
 }
}
