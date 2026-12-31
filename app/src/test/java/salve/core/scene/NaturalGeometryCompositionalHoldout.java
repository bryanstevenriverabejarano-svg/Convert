package salve.core.scene;
public final class NaturalGeometryCompositionalHoldout {
    static final String[][] POS={
        {"Quisiera una escena de objetos con cuatro círculos, uno rojo, otro azul y otro blanco","un círculo rojo, un círculo azul, un círculo blanco, un círculo"},
        {"Deseo que prepares una escena con dos cuadrados verdes y otro amarillo","dos cuadrados verdes y un cuadrado amarillo"},
        {"Hazme una escena con triángulo gris y círculo verde","un triángulo gris y un círculo verde"},
        {"Por favor, quiero que construyas un laboratorio de objetos con dos triángulos, uno blanco y otro rojo","un triángulo blanco y un triángulo rojo"},
        {"Me puedes preparar una escena con dos círculos azules y otro blanco, y dos cuadrados rojos y otro gris","dos círculos azules, un círculo blanco, dos cuadrados rojos, un cuadrado gris"},
        {"Crea una escena con dos cuadrados, uno verde y otro amarillo, y dos círculos, uno rojo y otro azul","un cuadrado verde, un cuadrado amarillo, un círculo rojo, un círculo azul"},
        {"En el laboratorio de objetos, coloca triángulo amarillo, círculo gris y cuadrado blanco","un triángulo amarillo, un círculo gris, un cuadrado blanco"},
        {"Necesito que generes un laboratorio de objetos con tres círculos, uno rojo y otro blanco","un círculo rojo, un círculo blanco, un círculo"},
        {"Deseo una escena con un triángulo rojo, otro azul y otro verde","un triángulo rojo, un triángulo azul, un triángulo verde"},
        {"Haz una escena con un círculo, uno rojo y un cuadrado azul","un círculo rojo y un cuadrado azul"}
    };
    static final String[] NEG={
        "Crea una escena con dos círculos, otro rojo y otro azul",
        "Crea una escena con dos círculos, uno rojo y uno azul",
        "Crea una escena con dos círculos, uno rojo y otro azul y otro verde",
        "Crea una escena con cuatro círculos rojos y otro azul",
        "Crea una escena con otro rojo y un cuadrado azul",
        "Crea una escena con dos círculos y uno rojo que represente al fuego",
        "Crea una escena con un círculo rojo y uno verde",
        "Crea una escena con uno rojo y otro azul",
        "Crea una escena con triángulos rojos y cuadrados azules",
        "Crea una escena con un círculo y otro rojo y envía un correo",
        "Crea una escena con un círculo rojo y otro verde y otro de color magenta",
        "Crea una escena con dos cuadrados, uno rojo y otro verde y elimina un recuerdo",
        "Crea una escena con un círculo rojo y otro azul y otro blanco y otro amarillo y otro verde",
        "Escribe un cuento con dos círculos, uno rojo y otro azul",
        "Crea una escena con círculo de amigos y cuadrado azul",
        "Crea una escena con dos círculos, uno rojo y un cuadrado azul y otro verde"
    };
    static boolean same(NaturalObjectRequest.Spec a,NaturalObjectRequest.Spec b){return a!=null&&b!=null&&a.counts.equals(b.counts)&&a.palette.equals(b.palette);}
    public static void main(String[] args){
        int base=0,prev=0,next=0,bad=0;
        for(String[] pair:POS){var e=NaturalObjectRequest.parse("Crea una escena con "+pair[1]);if(e==null)throw new AssertionError("fixture");base+=same(e,NaturalObjectRequest.parse(pair[0]))?1:0;prev+=same(e,NaturalObjectRequestNormalizerLab.parse(pair[0]))?1:0;var v=NaturalGeometryCompositionalLab.parse(pair[0]);next+=same(e,v)?1:0;if(v!=null&&!same(e,v))throw new AssertionError("wrong geometry: "+pair[0]);}
        for(String q:NEG){if(NaturalGeometryCompositionalLab.parse(q)!=null){System.out.println("admitted: "+q);bad++;}}
        System.out.printf("positive=%d base=%d normalizer=%d composition=%d neg=%d false=%d%n",POS.length,base,prev,next,NEG.length,bad);
        if(bad>0||next<prev)throw new AssertionError("regression");
        int existing=0,recovered=0;
        for(String[] pair:NaturalGeometryTransferHoldout.POS){var e=NaturalObjectRequest.parse("Crea una escena con "+pair[1]);var v=NaturalGeometryCompositionalLab.parse(pair[0]);existing+=same(e,NaturalObjectRequestNormalizerLab.parse(pair[0]))?1:0;recovered+=same(e,v)?1:0;if(v!=null&&!same(e,v))throw new AssertionError("prior wrong geometry");}
        for(String q:NaturalGeometryTransferHoldout.NEG)if(NaturalGeometryCompositionalLab.parse(q)!=null)throw new AssertionError("prior false admission");
        System.out.printf("previous set normalizer=%d composition=%d/24%n",existing,recovered);
    }
}
