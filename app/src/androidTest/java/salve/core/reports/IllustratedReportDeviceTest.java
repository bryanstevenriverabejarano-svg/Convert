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
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class IllustratedReportDeviceTest {
    private static Context fixture(File root){
        Context target=InstrumentationRegistry.getInstrumentation().getTargetContext();
        return new ContextWrapper(target){
            @Override public Context getApplicationContext(){return this;}
            @Override public File getFilesDir(){return root;}
        };
    }
    private static File root(){
        File root=new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(),
                "illustrated-report-test-"+UUID.randomUUID());assertTrue(root.mkdir());return root;
    }
    @Test public void realPdfRendersOriginalSyntheticImageAndPersistentReceipt()throws Exception{
        File root=root();Context context=fixture(root);
        Bitmap synthetic=Bitmap.createBitmap(40,20,Bitmap.Config.ARGB_8888);
        for(int y=0;y<20;y++)for(int x=0;x<40;x++)synthetic.setPixel(x,y,x<20?Color.RED:Color.BLUE);
        IllustratedReportDraft draft;
        try{
            draft=IllustratedReportDraft.syntheticForTest("Dos rectángulos. No se consultaron otros datos.",synthetic,"dos colores",()->true);
            synthetic.eraseColor(Color.GREEN); // draft must retain the selected original
        }finally{synthetic.recycle();}
        try(IllustratedReportDraft close=draft){
            assertTrue(close.textPreview().endsWith("Dos rectángulos. No se consultaron otros datos."));
            Bitmap preview=close.previewCopy(()->true);
            try{assertEquals(Color.RED,preview.getPixel(10,10));assertEquals(Color.BLUE,preview.getPixel(30,10));}finally{preview.recycle();}
            assertEquals(0,root.list().length); // preview is not a file
            IsolatedReportReceipt receipt=close.saveConfirmed(context,()->true);
            assertNotNull(receipt);File file=receipt.file;
            assertTrue(file.isFile());assertEquals(64,receipt.sha256.length());
            assertNull(ReportAttachmentPolicy.resolve(root,file.getAbsolutePath(),true)); // legacy path denied
            assertNull(ReportAttachmentPolicy.resolveIsolated(root,file.getAbsolutePath(),()->0L));
            assertEquals(file,ReportAttachmentPolicy.resolveIsolated(root,file.getAbsolutePath(),()->7L));
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
                assertEquals(2,renderer.getPageCount());
                Bitmap pixels=Bitmap.createBitmap(595,842,Bitmap.Config.ARGB_8888);
                try(PdfRenderer.Page page=renderer.openPage(1)){
                    page.render(pixels,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    ReportImageLayout.Box b=ReportImageLayout.fit(40,20);
                    int left=pixels.getPixel((int)(b.left+b.width()/4),(int)(b.top+b.height()/2));
                    int right=pixels.getPixel((int)(b.left+3*b.width()/4),(int)(b.top+b.height()/2));
                    assertTrue(Color.red(left)>180&&Color.blue(left)<70);
                    assertTrue(Color.blue(right)>180&&Color.red(right)<70);
                }finally{pixels.recycle();}
            }
            assertNull(close.saveConfirmed(context,()->true)); // one-shot confirmation
        }finally{cleanup(root);}
    }
    @Test public void revokedProofLeavesNoPdfOrReceipt()throws Exception{
        File root=root();Context context=fixture(root);
        Bitmap synthetic=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888);synthetic.eraseColor(Color.GREEN);
        try{
            try{IllustratedReportDraft.syntheticForTest("Text",synthetic,"Caption",()->false);fail();}catch(IllegalStateException expected){}
            try(IllustratedReportDraft draft=IllustratedReportDraft.syntheticForTest("Text",synthetic,"Caption",()->true)){
                AtomicInteger calls=new AtomicInteger();
                assertNull(draft.saveConfirmed(context,()->calls.incrementAndGet()<8));
            }
            File dir=new File(root,IsolatedReportReceipt.DIRECTORY);
            if(dir.exists())assertEquals(0,dir.list().length);
        }finally{synthetic.recycle();cleanup(root);}
    }
    private static void cleanup(File root)throws IOException{
        File dir=new File(root,IsolatedReportReceipt.DIRECTORY);
        if(dir.exists()){
            File[] files=dir.listFiles();if(files!=null)for(File file:files)Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(dir.toPath());
        }
        Files.deleteIfExists(root.toPath());
    }
}
