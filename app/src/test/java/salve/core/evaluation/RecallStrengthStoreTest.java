package salve.core.evaluation;
import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static salve.core.evaluation.RecallStrength.DAY;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=Application.class)
public class RecallStrengthStoreTest {
 @Test public void oneRowFor1000UsesPersistsAcrossRestartAndDoesNotDuplicateText(){
  File f=new File(RuntimeEnvironment.getApplication().getCacheDir(),"shadow-practice-replay.db");SQLiteDatabase.deleteDatabase(f);
  try{
    try(RecallStrengthStore s=new RecallStrengthStore(f,"synthetic-A")){
      assertTrue(s.observeSource(7,11,false,()->true));assertTrue(s.practice(7,11,1,DAY,1,true,true,()->true));
    }
    // A live SQLite file can initially contain only one page while committed pages remain in WAL.
    // Compare settled database sizes after closing, and record actual page allocations, not live file length.
    long first=f.length(),pageSize,firstPages;
    try(SQLiteDatabase raw=SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
      pageSize=raw.getPageSize();firstPages=android.database.DatabaseUtils.longForQuery(raw,"PRAGMA page_count",null);
    }
    try(RecallStrengthStore s=new RecallStrengthStore(f,"synthetic-A")){
      for(int i=2;i<=1000;i++)assertTrue("receipt "+i,s.practice(7,11,i,i*DAY,i%32,true,true,()->true));assertEquals(1,s.rowCount());assertEquals(255,s.view(7,11,()->true).spaced);
    }
    long finalBytes=f.length(),finalPages;
    try(SQLiteDatabase raw=SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
      finalPages=android.database.DatabaseUtils.longForQuery(raw,"PRAGMA page_count",null);
    }
    System.out.println("practice settled DB: first="+first+" final="+finalBytes+" pages "+firstPages+" -> "+finalPages);
    assertTrue("bounded fixed-row SQLite page allocation",finalPages<=firstPages+1);
    assertTrue("bounded settled SQLite file",finalBytes<=first+pageSize);
    try(RecallStrengthStore s=new RecallStrengthStore(f,"synthetic-A")){assertEquals(1,s.rowCount());assertTrue(s.view(7,11,()->true).bonus(10000*DAY,1)>0);assertFalse(s.practice(7,11,999,1001*DAY,1,true,true,()->true));}
  }finally{SQLiteDatabase.deleteDatabase(f);}
 }
 @Test public void sourceCorrectionDeletionReplayAndAuthorizationLoss(){
  File f=new File(RuntimeEnvironment.getApplication().getCacheDir(),"shadow-practice-source.db");SQLiteDatabase.deleteDatabase(f);
  try{
   try(RecallStrengthStore s=new RecallStrengthStore(f,"synthetic-B")){
    assertTrue(s.observeSource(9,1,false,()->true));assertFalse(s.practice(9,1,1,DAY,1,false,true,()->true));assertTrue(s.practice(9,1,1,DAY,1,true,true,()->true));assertTrue(s.observeSource(9,2,false,()->true));assertEquals(0,s.view(9,2,()->true).spaced);assertFalse(s.practice(9,1,2,2*DAY,2,true,true,()->true));assertTrue(s.observeSource(9,3,true,()->true));assertNull(s.view(9,3,()->true));
   }
   try(RecallStrengthStore s=new RecallStrengthStore(f,"synthetic-B")){assertFalse(s.observeSource(9,2,false,()->true));assertTrue(s.observeSource(9,4,false,()->true));final int[] calls={0};assertFalse(s.practice(9,4,3,3*DAY,3,true,true,()->++calls[0]<4));assertEquals(0,s.view(9,4,()->true).spaced);assertNull(s.view(9,4,()->false));}
   try{new RecallStrengthStore(f,"different-epoch");fail();}catch(IllegalStateException expected){}
  }finally{SQLiteDatabase.deleteDatabase(f);}
 }
}
