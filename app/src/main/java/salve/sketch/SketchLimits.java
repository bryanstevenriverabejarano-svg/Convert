package salve.sketch;
import java.util.List;
/** Bounds for local drawing arithmetic, not an authorization to access any data. */
final class SketchLimits {
    static final int MAX_STROKES=800,MAX_SOURCE_POINTS=4096,MAX_TOTAL_POINTS=150000,MAX_DFT_POINTS=2048;
    static final float MAX_COORD=1_000_000f;
    static void points(float[] s,int minimum,int maxPoints){
        if(s==null||s.length<2*minimum||s.length%2!=0||s.length/2>maxPoints)throw new IllegalArgumentException("Trazo fuera de límites");
        for(float v:s)if(!Float.isFinite(v)||Math.abs(v)>MAX_COORD)throw new IllegalArgumentException("Coordenada inválida");
    }
    static void strokes(List<float[]> s,int minimum){
        if(s==null||s.size()>MAX_STROKES)throw new IllegalArgumentException("Demasiados trazos");
        int total=0;for(float[] line:s){points(line,minimum,MAX_SOURCE_POINTS);total+=line.length/2;if(total>MAX_TOTAL_POINTS)throw new IllegalArgumentException("Presupuesto de puntos excedido");}
    }
    static void finite(float v){if(!Float.isFinite(v))throw new IllegalArgumentException("Valor no finito");}
    static void checkInterrupted(){if(Thread.currentThread().isInterrupted())throw new IllegalStateException("Dibujo cancelado");}
}
