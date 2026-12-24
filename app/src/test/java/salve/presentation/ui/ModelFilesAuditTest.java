package salve.presentation.ui;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class ModelFilesAuditTest {
 @Rule public TemporaryFolder tmp=new TemporaryFolder();
 @Test public void selfCopyAndExistingDestinationKeepBytes() throws Exception {
   File f=tmp.newFile(),g=tmp.newFile();
   Files.write(f.toPath(),new byte[]{1,2,3,4});Files.write(g.toPath(),new byte[]{9});
   try {ModelFiles.copyFile(f,f);fail();}catch(IOException expected){}
   try {ModelFiles.copyFile(f,g);fail();}catch(IOException expected){}
   assertArrayEquals(new byte[]{1,2,3,4},Files.readAllBytes(f.toPath()));
   assertArrayEquals(new byte[]{9},Files.readAllBytes(g.toPath()));
 }
 @Test public void incompleteListingCannotPublish() throws Exception {
   File root=tmp.newFolder(),dst=new File(root,"dst");
   File source=tmp.newFolder();
   File unreadable=new File(source.getPath()){@Override public File[] listFiles(){return null;}};
   try{ModelFiles.copyDir(unreadable,dst);fail();}catch(IOException expected){}
   assertFalse(dst.exists());assertTrue(source.exists());
 }
 @Test public void deniedDeleteReportsDuplicateNotMove() throws Exception {
   File src=tmp.newFile(),dst=new File(tmp.getRoot(),"dst");
   Files.write(src.toPath(),new byte[]{1,2,3});
   File denied=new File(src.getPath()){@Override public boolean delete(){return false;}};
   assertFalse(ModelFiles.moveFileWithFallback(denied,dst));
   assertTrue(src.exists());assertArrayEquals(Files.readAllBytes(src.toPath()),Files.readAllBytes(dst.toPath()));
 }
 @Test public void packageAndChildNotCountedTwiceAndFakeConfigRejected() throws Exception {
   File packageDir=tmp.newFolder("package-MLC"),config=new File(packageDir,"mlc-chat-config.json");
   assertTrue(config.mkdir());assertFalse(ModelFiles.hasMlcConfig(packageDir));assertTrue(config.delete());
   Files.write(config.toPath(),"{\"model_type\":\"gemma\",\"model_config\":{}}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
   File gguf=new File(packageDir,"child.gguf");byte[] bytes=new byte[24];bytes[0]='G';bytes[1]='G';bytes[2]='U';bytes[3]='F';bytes[4]=3;
   Files.write(gguf.toPath(),bytes);List<File> models=new ArrayList<>();ModelFiles.scanGguf(tmp.getRoot(),models,0);
   assertEquals(Collections.singletonList(packageDir.getCanonicalFile()),models);
   assertEquals(config.length()+gguf.length(),ModelFiles.totalSize(Arrays.asList(packageDir,gguf)));
 }
 @Test public void corruptArtifactAndExternalLinkNotInventoried() throws Exception{
   File dir=tmp.newFolder(),bad=new File(dir,"fake.gguf");Files.write(bad.toPath(),new byte[]{1,2,3});
   File external=tmp.newFolder(),model=new File(external,"valid.gguf");bytes(model);
   try{Files.createSymbolicLink(new File(dir,"linked").toPath(),external.toPath());}catch(UnsupportedOperationException|IOException e){org.junit.Assume.assumeNoException(e);}
   List<File> models=new ArrayList<>();ModelFiles.scanGguf(dir,models,0);assertTrue(models.isEmpty());
 }
 private static void bytes(File f)throws IOException{byte[] b=new byte[24];b[0]='G';b[1]='G';b[2]='U';b[3]='F';b[4]=3;Files.write(f.toPath(),b);}
}
