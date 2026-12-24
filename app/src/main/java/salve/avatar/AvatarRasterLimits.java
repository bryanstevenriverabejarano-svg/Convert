package salve.avatar;
import java.io.IOException;
/** Bounds used before native bitmap allocation; no Android dependency. */
final class AvatarRasterLimits {
    static long argbBytes(int width,int height,int sample)throws IOException{
        if(width<=0||height<=0||width>4096||height>4096||(long)width*height>4_194_304L
            ||(sample!=1&&sample!=2)||width%sample!=0||height%sample!=0)
            throw new IOException("Dimensiones de ilustración fuera de presupuesto");
        return (long)(width/sample)*(height/sample)*4;
    }
    static int frames(String sheet)throws IOException{
        switch(sheet){
            case "base":case "turn_g1":case "turn_g2":case "turn_g3":case "turn_g4":return 1;
            case "views":case "walk":case "walk_inbetween":case "dance":case "poses":return 8;
            case "wave":return 3;case "bend":return 5;case "sleep":return 4;case "wake":return 7;
            default:throw new IOException("Hoja desconocida");
        }
    }
    static void region(int left,int top,int right,int bottom,int width,int height)throws IOException{
        if(left<0||top<0||right<=left||bottom<=top||right>width||bottom>height)
            throw new IOException("Región fuera de la imagen");
    }
}
