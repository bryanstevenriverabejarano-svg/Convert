package salve.core.scene;
import java.util.*;
public final class NaturalGeometryHoldout {
    // Each positive has identical, completely specified geometry, but varied phrasing.
    static final String[] GOOD={
        "Crea una escena con un círculo rojo y un cuadrado azul.",
        "Genera una escena de objetos con un círculo rojo, un cuadrado azul.",
        "Haz una escena geométrica con un círculo rojo y un cuadrado azul",
        "Monta una escena interactiva con un círculo rojo y un cuadrado azul",
        "Salve prepara una escena con un círculo rojo y un cuadrado azul.",
        "Construye una escena de un círculo rojo y un cuadrado azul",
        "Laboratorio de objetos: un círculo rojo y un cuadrado azul",
        "Abre el laboratorio de objetos con un círculo rojo y un cuadrado azul",
        "Por favor, Salve, crea una escena con un círculo rojo y un cuadrado azul",
        "¿Podrías crear una escena geométrica con un círculo rojo y un cuadrado azul?",
        "Quiero que hagas una escena con un círculo rojo y un cuadrado azul",
        "Necesito que generes una escena de objetos con un círculo rojo y un cuadrado azul",
        "Me puedes diseñar una escena con un círculo rojo y un cuadrado azul",
        "Salve, diseña una escena con un círculo rojo y un cuadrado azul",
        "Crea una escena con un círculo rojo, y un cuadrado azul",
        "Haz una escena con un círculo de color rojo y un cuadrado de color azul",
        "Quiero una escena con un círculo rojo y un cuadrado azul",
        "Necesito una escena geométrica con un círculo rojo y un cuadrado azul",
        "En el laboratorio de objetos, coloca un círculo rojo y un cuadrado azul",
        "Laboratorio de objetos: pon un círculo rojo y un cuadrado azul",
        "Crea una escena con un círculo rojo y un cuadrado azul, por favor.",
        "¿Puedes montar una escena con un círculo rojo y un cuadrado azul?",
        "Salve, por favor, genera una escena interactiva con un círculo rojo y un cuadrado azul",
        "Prep ara una escena con un círculo rojo y un cuadrado azul" // typo not supported; exclude from positives below
    };
    static final String[] BAD={
        "Explícame cómo crear una escena con un círculo rojo y un cuadrado azul",
        "Escribe un relato de un círculo rojo y un cuadrado azul",
        "Crea una escena con un círculo de amigos y un cuadrado azul",
        "¿Qué diferencia existe entre un círculo rojo y un cuadrado azul?",
        "Haz una escena con un círculo rojo y un cuadrado azul como metáfora de la vida",
        "Crea una escena con dos figuras en el bosque",
        "Dibuja un círculo rojo y un cuadrado azul",
        "Laboratorio de objetos: un círculo rojo y envía un correo",
        "Quiero que hagas una escena de una niña leyendo",
        "Por favor, no crees una escena con un círculo rojo y un cuadrado azul",
        "Crea una escena con un círculo rojo y un cuadrado azul, luego consulta internet",
        "Crea una escena con un círculo rojo o un cuadrado azul",
        "Crea una escena con un círculo rojo y un cuadrado de 40 cm",
        "Crea una escena con un círculo rojo y un cuadrado azul que se mueva solo",
        "Crea una escena con cinco círculos rojos y un cuadrado azul",
        "Crea una escena con dos círculos rojos y tres círculos azules",
        "Crea una escena con un círculo rojo, y, un cuadrado azul",
        "Laboratorio de objetos: ejecuta código",
        "Crea una escena con un círculo rojo y un cuadrado azul y una foto",
        "Necesito una escena con un círculo rojo y algo de color azul",
        "¿Puedes montar una escena con un círculo rojo y un cuadrado azul en la película?",
        "Crea una escena con un círculo rojo y un cuadrado azul si puedes recordar el cuento",
        "Crea una escena con un círculo rojo y un cuadrado azul, borra la memoria",
        "Prep ara una escena con un círculo rojo y un cuadrado azul"
    };
    static boolean expected(NaturalObjectRequest.Spec s){
        return s!=null&&s.counts.size()==2&&s.counts.get(ObjectLab.Shape.CIRCLE)==1&&s.counts.get(ObjectLab.Shape.RECT)==1
            &&s.colorFor(ObjectLab.Shape.CIRCLE,0)==ObjectLab.Color.RED&&s.colorFor(ObjectLab.Shape.RECT,0)==ObjectLab.Color.BLUE;
    }
    public static void main(String[] args){
        int old=0,newer=0,oldFalse=0,newFalse=0;
        for(int i=0;i<GOOD.length-1;i++){String q=GOOD[i];old+=expected(NaturalObjectRequest.parse(q))?1:0;newer+=expected(NaturalObjectRequestNormalizerLab.parse(q))?1:0;}
        for(String q:BAD){oldFalse+=NaturalObjectRequest.parse(q)!=null?1:0;newFalse+=NaturalObjectRequestNormalizerLab.parse(q)!=null?1:0;}
        System.out.printf("positive=%d old=%d new=%d negative=%d old_admitted=%d new_admitted=%d%n",GOOD.length-1,old,newer,BAD.length,oldFalse,newFalse);
        if(newer<old||newFalse>oldFalse)throw new AssertionError("regression");
        // Preserve original grammar over randomized exact combinations.
        Random r=new Random(7319);String[] shape={"círculo","cuadrado","triángulo"};String[] color={"rojo","azul","verde"};
        for(int i=0;i<120;i++){int a=r.nextInt(3),b=r.nextInt(3);String q="Crea una escena con un "+shape[a]+" "+color[b];var x=NaturalObjectRequest.parse(q);var y=NaturalObjectRequestNormalizerLab.parse(q);if(x==null||y==null||!x.counts.equals(y.counts)||!x.palette.equals(y.palette))throw new AssertionError("parity");}
        System.out.println("120 canonical exact parity");
    }
}
