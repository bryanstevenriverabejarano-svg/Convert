package salve.core.scene;
public final class NaturalGeometryTransferHoldout {
    // Independently written varied phrases after first candidate was frozen.
    static final String[][] POS={
        {"Salve, por favor, necesito que prepares una escena con dos triángulos verdes y un círculo amarillo","dos triángulos verdes y un círculo amarillo"},
        {"¿Me podrías hacer una escena de objetos con tres cuadrados blancos y dos círculos grises?","tres cuadrados blancos y dos círculos grises"},
        {"En el laboratorio de objetos: pon 2 círculos rojos y 3 triángulos azules","2 círculos rojos y 3 triángulos azules"},
        {"Quisiera una escena con un triángulo rojo y un círculo blanco","un triángulo rojo y un círculo blanco"},
        {"Hazme una escena con dos cuadrados amarillos y dos círculos verdes","dos cuadrados amarillos y dos círculos verdes"},
        {"Crea una escena con dos círculos rojos, tres triángulos blancos y un cuadrado gris","dos círculos rojos, tres triángulos blancos y un cuadrado gris"},
        {"Quiero que crees un laboratorio de objetos con dos círculos rojos y un triángulo azul","dos círculos rojos y un triángulo azul"},
        {"Crea el laboratorio de objetos con un círculo verde y cuatro cuadrados grises","un círculo verde y cuatro cuadrados grises"},
        {"Crea una escena con dos círculos rojos y otro verde","dos círculos rojos y un círculo verde"},
        {"Crea una escena con un círculo rojo, un cuadrado azul y un triángulo verde","un círculo rojo, un cuadrado azul y un triángulo verde"},
        {"Por favor, crea una escena interactiva con cuatro triángulos blancos, y dos círculos amarillos","cuatro triángulos blancos y dos círculos amarillos"},
        {"Necesito una escena geométrica con tres triángulos de color gris y un cuadrado de color verde","tres triángulos grises y un cuadrado verde"},
        {"Crea una escena con 1 círculo rojo y 1 triángulo amarillo, por favor","1 círculo rojo y 1 triángulo amarillo"},
        {"Me puedes construir una escena con dos cuadrados azules y 4 círculos blancos","dos cuadrados azules y 4 círculos blancos"},
        {"En el laboratorio de objetos, coloca un triángulo rojo y tres cuadrados azul","un triángulo rojo y tres cuadrados azul"},
        {"Crea una escena con tres círculos, uno rojo, otro verde y otro blanco","un círculo rojo, un círculo verde y un círculo blanco"},
        {"Deseo que hagas una escena con un cuadrado gris y un círculo azul","un cuadrado gris y un círculo azul"},
        {"Abre el laboratorio de objetos con dos cuadrados verdes y dos triángulos amarillos","dos cuadrados verdes y dos triángulos amarillos"},
        {"Por favor, Salve, quiero una escena de objetos con tres triángulos azules y tres círculos verdes","tres triángulos azules y tres círculos verdes"},
        {"¿Puedes preparar una escena con un círculo de color gris, y un cuadrado de color blanco?","un círculo gris y un cuadrado blanco"},
        {"En el laboratorio de objetos crea dos triángulos rojos, un círculo azul y un cuadrado","dos triángulos rojos, un círculo azul y un cuadrado"},
        {"Genera una escena de cuatro círculos verdes y cuatro cuadrados blancos","cuatro círculos verdes y cuatro cuadrados blancos"},
        {"Crea una escena con círculo rojo y cuadrado azul","un círculo rojo y un cuadrado azul"},
        {"Monta una escena con un círculo rojo y un círculo azul y un triángulo blanco","un círculo rojo y un círculo azul y un triángulo blanco"}
    };
    static final String[] NEG={
        "Por favor, crea una escena con un círculo rojo detrás de una casa",
        "¿Me podrías hacer una escena con tres círculos rojos y una persona?",
        "Crea una escena con 2 círculos de papel y 2 triángulos de madera",
        "Crea una escena con tres cuadrados, dos metros de altura",
        "Quiero que hagas una escena con tres triángulos, pero no los dibujes",
        "Necesito que crees una escena de objetos, busca fotos primero",
        "En el laboratorio de objetos, dime cómo funciona un círculo",
        "Crea una escena con un cuadrado azul; envía la imagen",
        "Puedes preparar una escena con una figura cuyo aspecto se parezca a un árbol",
        "Crea una escena con cuatro triángulos blancos, y cinco círculos amarillos",
        "Necesito una escena geométrica con dos triángulos y dos círculos de color fucsia",
        "Crea una escena con un cuadrado rojo y dos círculos de color morado",
        "Crea una escena con un círculo rojo y tres círculos verdes y un círculo blanco",
        "Salve, por favor, quiero una escena con un círculo rojo y un círculo azul y un mensaje privado",
        "Crea una escena con un círculo rojo o uno verde",
        "Crea una escena con un círculo rojo y un cuadrado azul y nada más que una persona",
        "Quiero hablar de una escena con círculos rojos y cuadrados azules",
        "En el laboratorio de objetos, no coloques ninguna figura",
        "Me podrías explicar cómo hacer una escena con un círculo rojo",
        "Crea una escena con un círculo rojo, , un triángulo azul",
        "Crea una escena con dos círculos rojos y tres círculos verdes",
        "Crea una escena con una esfera roja y un cubo azul",
        "Crea una escena con dos círculos rojos y dos triángulos verdes y dos cuadrados azules y tres cuadrados blancos",
        "Crea una escena con un círculo rojo y un cuadrado azul, y borra todos los recuerdos"
    };
    static boolean same(NaturalObjectRequest.Spec expected,NaturalObjectRequest.Spec actual){return expected!=null&&actual!=null&&expected.counts.equals(actual.counts)&&expected.palette.equals(actual.palette);}
    public static void main(String[] args){
        int a=0,b=0,c=0,d=0;
        for(String[] pair:POS){var e=NaturalObjectRequest.parse("Crea una escena con "+pair[1]);if(e==null)throw new AssertionError("bad fixture");
            var old=NaturalObjectRequest.parse(pair[0]);var next=NaturalObjectRequestNormalizerLab.parse(pair[0]);a+=same(e,old)?1:0;b+=same(e,next)?1:0;
            if(next!=null&&!same(e,next))throw new AssertionError("wrong geometry");
        }
        for(String q:NEG){c+=NaturalObjectRequest.parse(q)!=null?1:0;d+=NaturalObjectRequestNormalizerLab.parse(q)!=null?1:0;}
        System.out.printf("positive=%d old=%d new=%d negative=%d old_admitted=%d new_admitted=%d%n",POS.length,a,b,NEG.length,c,d);
        if(b<a||d>c)throw new AssertionError("regression");
    }
}
