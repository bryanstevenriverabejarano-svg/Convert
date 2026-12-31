package salve.core.scene;
import java.util.*;
public final class NaturalGeometryRandomizedHoldout {
    public static void main(String[] args){
        Random r=new Random(9284126);String[] shape={"círculo","cuadrado","triángulo"};String[] color={"rojo","azul","verde","blanco","gris","amarillo"};
        String[] number={"","un","dos","tres","cuatro"};
        String[] prefixes={"Quisiera una escena con ","Por favor, hazme una escena geométrica con ","Me podrías construir una escena de objetos con ","Necesito una escena interactiva con ","Salve, diseña una escena con "};
        for(int i=0;i<200;i++){
            int n=2+r.nextInt(3),k=r.nextInt(shape.length),second=(k+1+r.nextInt(2))%3;
            StringBuilder q=new StringBuilder(prefixes[r.nextInt(prefixes.length)]).append(number[n]).append(" ").append(shape[k]).append("s");
            StringBuilder canonical=new StringBuilder("Crea una escena con ");
            for(int j=0;j<n;j++){String c=color[r.nextInt(color.length)];q.append(", ").append(j==0?"uno ":"otro ").append(c);if(j>0)canonical.append(", ");canonical.append("un ").append(shape[k]).append(" ").append(c);}
            String c=color[r.nextInt(color.length)];q.append(" y un ").append(shape[second]).append(" ").append(c);canonical.append(", un ").append(shape[second]).append(" ").append(c);
            var expected=NaturalObjectRequest.parse(canonical.toString());var actual=NaturalGeometryCompositionalLab.parse(q.toString());
            if(expected==null||actual==null||!expected.counts.equals(actual.counts)||!expected.palette.equals(actual.palette))throw new AssertionError("case "+i);
            if(NaturalGeometryCompositionalLab.parse(q+" y consulta internet")!=null)throw new AssertionError("mixed action admitted");
            if(NaturalGeometryCompositionalLab.parse(q.toString().replace(", uno ",", otro "))!=null)throw new AssertionError("orphaned reference admitted");
        }
        System.out.println("200 random exact geometry + 400 invalid mixed/orphan cases");
    }
}
