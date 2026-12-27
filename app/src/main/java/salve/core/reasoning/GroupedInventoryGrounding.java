package salve.core.reasoning;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Complete grouped-count relation only: all quantities and unit labels come from this turn. */
final class GroupedInventoryGrounding {
    private static final String COUNT="([0-9]{1,4}|un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|dieciseis|diecisiete|dieciocho|diecinueve|veinte)";
    private static final String LABEL="([\\p{L}]{2,24})";
    private static final Pattern TASK=Pattern.compile("^(?:salve[,:]? )?(?:ahora )?(?:tengo|hay) "+COUNT+" "+LABEL
            +" con "+COUNT+" "+LABEL+" cada (?:una|uno) y (?:retiro|quito|saco|se retiran|se quitan|se sacan) "
            +COUNT+" "+LABEL+" en total[.;] ¿?cuant[oa]s(?: "+LABEL+")? quedan[?]"
            +"(?: (?:respuesta breve(?: con la operacion)?|muestra la operacion|con la operacion)[.]?)?$");
    private GroupedInventoryGrounding(){}
    static final class Proof {
        final long groups,perGroup,removed,total;
        final String item;
        Proof(long groups,long perGroup,long removed,long total,String item){
            this.groups=groups;this.perGroup=perGroup;this.removed=removed;this.total=total;this.item=item;
        }
        String expression(){return groups+" × "+perGroup+" − "+removed;}
        String answer(){return "Comprobación local: "+expression()+" = "+total+". Quedan "+total+" "+item+".";}
    }
    static Proof parse(String input){
        if(input==null||input.length()>350)return null;
        Matcher m=TASK.matcher(FastText.foldWords(input));
        if(!m.matches())return null;
        String unit=m.group(4),removedUnit=m.group(6),asked=m.group(7);
        if(m.group(2).equals(unit)||!unit.equals(removedUnit)||(asked!=null&&!unit.equals(asked)))return null;
        long groups=count(m.group(1)),perGroup=count(m.group(3)),removed=count(m.group(5));
        if(groups<=0||perGroup<0||removed<0)return null;
        ExactCalculator.Result check=ExactCalculator.evaluate(groups+"*"+perGroup+"-"+removed);
        if(check==null)return null;
        try {
            long total=check.value.longValueExact();
            if(total<0||total+removed!=groups*perGroup)return null;
            return new Proof(groups,perGroup,removed,total,unit);
        }catch(ArithmeticException invalid){return null;}
    }
    private static int count(String word){
        switch(word){
            case "un":case "uno":case "una":return 1;
            case "dos":return 2;case "tres":return 3;case "cuatro":return 4;case "cinco":return 5;
            case "seis":return 6;case "siete":return 7;case "ocho":return 8;case "nueve":return 9;case "diez":return 10;
            case "once":return 11;case "doce":return 12;case "trece":return 13;case "catorce":return 14;case "quince":return 15;
            case "dieciseis":return 16;case "diecisiete":return 17;case "dieciocho":return 18;case "diecinueve":return 19;case "veinte":return 20;
            default:return Integer.parseInt(word);
        }
    }
}
