package salve.core.reasoning;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Independently binds named unit values and quantities from a complete, bounded points exercise.
 * No inferred values, invented labels, stored memory, or model-generated equation are trusted. */
final class WeightedUnitGrounding {
    private static final String LABEL="([\\p{L}]{2,24})";
    private static final String VALUE="([0-9]{1,6})";
    private static final String COUNT="([0-9]{1,4}|un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez)";
    private static final Pattern TASK=Pattern.compile("^"
            + "(?:en este ejercicio(?: temporal)?[,:]? )?"
            + "(?:las |los )?(?:fichas|tarjetas|monedas|piezas) "+LABEL+" valen "+VALUE+"(?: puntos)? y (?:las |los )?"+LABEL+" (?:valen )?"+VALUE+" puntos[.;] "
            + "(?:un |el |una |la )?(?:premio|objetivo|nivel|requisito) (?:exige|requiere|necesita) al menos "+VALUE+" puntos[.;] "
            + "si tengo "+COUNT+" "+LABEL+" y "+COUNT+" "+LABEL+",? ¿?(?:me llega|alcanzo el (?:premio|objetivo|nivel|requisito)|es suficiente|llego al (?:premio|objetivo|nivel))\\? "
            + "¿?cuantos puntos (?:faltan|me faltan)\\?"
            + "(?: no guardes (?:este |el )?ejercicio como recuerdo personal[.]?)?$");
    private WeightedUnitGrounding() {}

    static final class Proof {
        final String first,second,expression;
        final long total,minimum,missing;
        Proof(String first,String second,String expression,long total,long minimum){
            this.first=first;this.second=second;this.expression=expression;
            this.total=total;this.minimum=minimum;this.missing=Math.max(0,minimum-total);
        }
        String answer(){
            return "Comprobación de los valores: "+first+"; "+second+". "
                    + expression+" = "+total+" puntos. "
                    + (missing==0 ? "Sí, alcanzas el mínimo de "+minimum+" puntos; no falta ninguno."
                    : "No alcanzas el mínimo de "+minimum+" puntos: faltan "+missing+".");
        }
    }

    static Proof parse(String input) {
        if(input==null||input.length()>400) return null;
        Matcher m=TASK.matcher(FastText.foldWords(input));
        if(!m.matches()) return null;
        String a=m.group(1), b=m.group(3), x=m.group(7), y=m.group(9);
        if(a.equals(b)||x.equals(y)||!((x.equals(a)&&y.equals(b))||(x.equals(b)&&y.equals(a))))return null;
        long v1=Long.parseLong(m.group(2)), v2=Long.parseLong(m.group(4));
        long minimum=Long.parseLong(m.group(5));
        long n1=count(m.group(6)), n2=count(m.group(8));
        if(v1<0||v2<0||minimum<=0||n1<0||n2<0) return null;
        long vx=x.equals(a)?v1:v2,vy=y.equals(a)?v1:v2;
        String exp=n1+"×"+vx+" + "+n2+"×"+vy;
        ExactCalculator.Result check=ExactCalculator.evaluate(n1+"*"+vx+"+"+n2+"*"+vy);
        if(check==null)return null;
        try {
            long total=check.value.longValueExact();
            return new Proof(n1+" "+x+" de "+vx+" puntos", n2+" "+y+" de "+vy+" puntos",exp,total,minimum);
        } catch(ArithmeticException invalid){return null;}
    }
    private static int count(String s) {
        switch(s) {
            case "un":case "uno":case "una":return 1;
            case "dos":return 2;case "tres":return 3;case "cuatro":return 4;case "cinco":return 5;
            case "seis":return 6;case "siete":return 7;case "ocho":return 8;case "nueve":return 9;case "diez":return 10;
            default:return Integer.parseInt(s);
        }
    }
}
