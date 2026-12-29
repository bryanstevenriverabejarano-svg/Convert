package salve.core;
import android.graphics.*;
import java.io.ByteArrayOutputStream;
final class EmbeddingMultimodalFixtures {
    private EmbeddingMultimodalFixtures(){}
    static byte[] image(int id){if(id<0||id>=4)throw new IllegalArgumentException("image id");Bitmap b=Bitmap.createBitmap(224,224,Bitmap.Config.ARGB_8888);try{Canvas c=new Canvas(b);c.drawColor(Color.WHITE);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(new int[]{0xffd21e27,0xff1859e8,0xffebc51a,0xff218c31}[id]);if(id==0)c.drawCircle(112,112,72,p);else if(id==1)c.drawRect(40,40,184,184,p);else {Path path=new Path();int n=id==2?3:10;for(int i=0;i<n;i++){double theta=-Math.PI/2+2*Math.PI*i/n;double r=id==2?80:(i%2==0?80:34);float x=(float)(112+r*Math.cos(theta)),y=(float)(112+r*Math.sin(theta));if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();c.drawPath(path,p);}ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IllegalStateException("PNG");return out.toByteArray();}finally{b.recycle();}}
}
