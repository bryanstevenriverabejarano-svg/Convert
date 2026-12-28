package salve.core.reasoning;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Bounded grouped-count relations: explicit quantities and unit labels only; unknown removal stays unknown. */
final class GroupedInventoryGrounding {
    private static final String COUNT="([0-9]{1,4}|un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|dieciseis|diecisiete|dieciocho|diecinueve|veinte)";
    private static final String LABEL="([\\p{L}]{2,24})";
    private static final Pattern TASK=Pattern.compile("^(?:salve[,:]? )?(?:ahora )?(?:tengo|hay) "+COUNT+" "+LABEL
            +" con "+COUNT+" "+LABEL+" cada (?:una|uno) y (?:retiro|quito|saco|se retiran|se quitan|se sacan) "
            +COUNT+" "+LABEL+" en total[.;] ¿?cuant[oa]s(?: "+LABEL+")? quedan[?]"
            +"(?: (?:respuesta breve(?: con la operacion)?|muestra la operacion|con la operacion)[.]?)?$");
    // Extended forms remain anchored mathematical questions. Keep the older
    // unframed single-sentence ambiguity behavior intact.
    private static final String COUNT_TOKEN=COUNT.substring(1,COUNT.length()-1);
    private static final String LABEL_TOKEN=LABEL.substring(1,LABEL.length()-1);
    private static final String EXPLANATION="(?:respuesta breve(?: con la operacion)?|muestra la operacion|con la operacion"
            +"|explica(?:me)? (?:como (?:comprobar|verificar|obtener) (?:tu |el )?resultado"
            +"|como (?:lo )?(?:compruebas|verificas|calculas)|la operacion|el calculo|el razonamiento))";
    private static final Pattern EXTENDED=Pattern.compile("^(?:salve[,:]? )?"
            +"(?<frame>(?:otro ejercicio ficticio|ejercicio ficticio independiente|otro ejemplo ficticio independiente"
            +"|ejercicio (?:de )?(?:calculo|aritmetica)|problema (?:de )?(?:calculo|aritmetica))[:.,] "
            +"(?:para (?:explicar|entender|comprobar|demostrar|practicar|aplicar) (?:una?|el|la) "
            +"(?:regla|operacion|formula|calculo|metodo)(?: general| basica| sencilla)?[,;:] )?)?"
            +"(?:si )?(?:tengo|hay) (?<groups>"+COUNT_TOKEN+") (?<groupLabel>"+LABEL_TOKEN+")"
            +" con (?<per>"+COUNT_TOKEN+") (?<unit>"+LABEL_TOKEN+") cada (?:una|uno)"
            +"(?<join> y |[.;] si )"
            +"(?:retiro|quito|saco|retiramos|quitamos|sacamos|pierdo|perdemos|se retiran|se quitan|se sacan|se pierden)"
            +" (?<removed>"+COUNT_TOKEN+")(?: (?<removedUnit>"+LABEL_TOKEN+"))?"
            +"(?<total> en total| del total)?[,.;] ¿?cuant[oa]s(?: (?<asked>"+LABEL_TOKEN+"))? quedan[?]"
            +"(?: (?<explain>"+EXPLANATION+")[.]?)?$");
    private static final Pattern FINAL_CLAIM=Pattern.compile("(?:^|[.!?;] )"
            +"(?:(?:por tanto|al final|en total),? )?(?:quedan|nos quedan|quedarian|restan|sobran|(?:el )?resultado(?: final)? (?:es|seria)) "
            +COUNT+"(?: "+LABEL+")?(?=[.!?;,:]|$)");
    // Keep the original #660 grammar, plus the same bounded exercise frame
    // and separated conditional used by the exact-count route.
    private static final String UNKNOWN_REMOVAL="(?:algun[oa]s|vari[oa]s|unos cuantos|unas cuantas)";
    private static final Pattern MISSING_TASK=Pattern.compile("^(?:salve[,:]? )?(?:ahora )?(?:tengo|hay) "+COUNT+" "+LABEL
            +" con "+COUNT+" "+LABEL+" cada (?:una|uno) y (?:retiro|quito|saco|se retiran|se quitan|se sacan) "
            +UNKNOWN_REMOVAL+" "+LABEL+"(?: en total)?[.;] ¿?cuant[oa]s(?: "+LABEL+")? quedan[?]"
            +"(?: (?:si falta un dato,? dime cual(?: en una frase)?|respuesta breve)[.]?)?$");
    private static final Pattern MISSING_EXTENDED=Pattern.compile("^(?:salve[,:]? )?"
            +"(?<frame>(?:otro ejercicio ficticio|ejercicio ficticio independiente|otro ejemplo ficticio independiente"
            +"|ejercicio (?:de )?(?:calculo|aritmetica)|problema (?:de )?(?:calculo|aritmetica))[:.,] "
            +"(?:para (?:explicar|entender|comprobar|demostrar|practicar|aplicar) (?:una?|el|la) "
            +"(?:regla|operacion|formula|calculo|metodo)(?: general| basica| sencilla)?[,;:] )?)?"
            +"(?:si )?(?:tengo|hay) (?<groups>"+COUNT_TOKEN+") (?<groupLabel>"+LABEL_TOKEN+")"
            +" con (?<per>"+COUNT_TOKEN+") (?<unit>"+LABEL_TOKEN+") cada (?:una|uno)"
            +"(?<join> y |[.;] si )"
            +"(?:retiro|quito|saco|retiramos|quitamos|sacamos|pierdo|perdemos|se retiran|se quitan|se sacan|se pierden) "
            +UNKNOWN_REMOVAL+" (?<removedUnit>"+LABEL_TOKEN+")(?: en total| del total)?[,.;]"
            +" ¿?cuant[oa]s(?: (?<asked>"+LABEL_TOKEN+"))? quedan(?: exactamente)?[?]"
            +"(?: (?:si falta un dato,? dime cual(?: en una frase)?|respuesta breve"
            +"|no supongas cantidades que no aparecen|no inventes cantidades|no supongas datos|"+EXPLANATION+")[.]?)?$");
    // We only detect a claimed exact amount here; we do not need to convert
    // the number into a value, so common verbal tens can be recognized too.
    private static final String CLAIM_NUMBER="(?:[0-9]{1,9}|"+COUNT_TOKEN
            +"|veinti(?:un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve)"
            +"|(?:treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa)"
            +"(?: y (?:un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve))?|cien|mil)";
    private static final Pattern UNKNOWN_FINAL_CLAIM=Pattern.compile("(?:^|[.!?;] )"
            +"(?:(?:por tanto|al final|en total),? )?(?:quedan|nos quedan|quedarian|restan|sobran|(?:el )?resultado(?: final)? (?:es|seria)) "
            +"(?:exactamente )?("+CLAIM_NUMBER+")(?: "+LABEL+")?(?: exactamente)?(?=[.!?;,:]|$)");
    private GroupedInventoryGrounding(){}
    static final class MissingProof {
        final long groups,perGroup,initial;
        final String item;
        MissingProof(long groups,long perGroup,long initial,String item){
            this.groups=groups;this.perGroup=perGroup;this.initial=initial;this.item=item;
        }
        String expression(){return groups+" × "+perGroup;}
        String answer(){return "Comprobación local: inicialmente había "+initial+" "+item+", pero falta saber cuántos se retiraron para calcular cuántos quedan.";}
        boolean claimsExactFinal(String draft){
            if(draft==null)return false;
            Matcher claims=UNKNOWN_FINAL_CLAIM.matcher(FastText.foldWords(draft));
            while(claims.find()){
                String named=claims.group(2);
                if(named==null||named.equals(item)||named.equals("exactamente"))return true;
            }
            return false;
        }
    }
    static MissingProof missing(String input){
        if(input==null||input.length()>350)return null;
        String q=FastText.foldWords(input);
        Matcher m=MISSING_TASK.matcher(q);
        if(m.matches())return missingProof(m.group(1),m.group(2),m.group(3),m.group(4),m.group(5),m.group(6),false);
        m=MISSING_EXTENDED.matcher(q);
        if(!m.matches() || (m.group("frame")==null && m.group("join").equals(" y ")))return null;
        return missingProof(m.group("groups"),m.group("groupLabel"),m.group("per"),m.group("unit"),
                m.group("removedUnit"),m.group("asked"),true);
    }
    private static MissingProof missingProof(String groupCount,String groupLabel,String perCount,String unit,
                                             String removedUnit,String asked,boolean extended){
        if(groupLabel.equals(unit)||!unit.equals(removedUnit)||(asked!=null&&!unit.equals(asked)))return null;
        long groups=count(groupCount),perGroup=count(perCount);
        if(groups<=0||perGroup<=0)return null;
        ExactCalculator.Result check=ExactCalculator.evaluate(groups+"*"+perGroup);
        if(check==null)return null;
        try{
            long initial=check.value.longValueExact();
            // The new route requires room for multiple feasible positive
            // removals even if "some" is understood as fewer than all.
            if(initial<=0||initial!=groups*perGroup||(extended&&initial<4))return null;
            return new MissingProof(groups,perGroup,initial,unit);
        }catch(ArithmeticException invalid){return null;}
    }
    static final class Proof {
        final long groups,perGroup,removed,total;
        final String item;
        final boolean explain,inferredUnit,inferredTotal;
        Proof(long groups,long perGroup,long removed,long total,String item){
            this(groups,perGroup,removed,total,item,false,false,false);
        }
        Proof(long groups,long perGroup,long removed,long total,String item,
              boolean explain,boolean inferredUnit,boolean inferredTotal){
            this.groups=groups;this.perGroup=perGroup;this.removed=removed;this.total=total;this.item=item;
            this.explain=explain;this.inferredUnit=inferredUnit;this.inferredTotal=inferredTotal;
        }
        String expression(){return groups+" × "+perGroup+" − "+removed;}
        String answer(){
            String result="Comprobación local: "+expression()+" = "+total+". Quedan "+total+" "+item+".";
            if(inferredUnit && inferredTotal) result+=" La pérdida supera tanto el número de grupos como la cantidad de cada grupo, de modo que se interpreta como elementos del total.";
            else if(inferredUnit) result+=" La pérdida supera el número de grupos, de modo que se interpreta como elementos del total.";
            else if(inferredTotal) result+=" La pérdida supera la cantidad de cada grupo, por lo que corresponde al total.";
            if(explain) result+=" Primero se multiplica el número de grupos por la cantidad de cada uno. Para comprobar, suma lo que queda y lo retirado: "+total+" + "+removed+" = "+(groups*perGroup)+", el total inicial.";
            return result;
        }
        boolean contradicts(String draft){
            if(draft==null)return false;
            Matcher claims=FINAL_CLAIM.matcher(FastText.foldWords(draft));
            while(claims.find()){
                String named=claims.group(2);
                // Do not mistake a count of groups or another quantity for
                // the requested remaining-item total.
                if(named!=null&&!named.equals(item))continue;
                if(count(claims.group(1))!=total)return true;
            }
            return false;
        }
    }
    static Proof parse(String input){
        if(input==null||input.length()>350)return null;
        Matcher m=TASK.matcher(FastText.foldWords(input));
        if(!m.matches())return parseExtended(input);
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
    private static Proof parseExtended(String input){
        Matcher m=EXTENDED.matcher(FastText.foldWords(input));
        if(!m.matches())return null;
        // Outside an explicit exercise frame, accept the separate conditional
        // sentence form only, not a broader version of the old one-line task.
        if(m.group("frame")==null && m.group("join").equals(" y "))return null;
        String unit=m.group("unit"), group=m.group("groupLabel");
        String removedUnit=m.group("removedUnit"),asked=m.group("asked");
        if(group.equals(unit)||(removedUnit!=null&&!unit.equals(removedUnit))
                ||(asked!=null&&!unit.equals(asked)))return null;
        long groups=count(m.group("groups")),perGroup=count(m.group("per")),removed=count(m.group("removed"));
        if(groups<=0||perGroup<0||removed<0)return null;
        boolean inferredUnit=removedUnit==null,inferredTotal=m.group("total")==null;
        // With ellipsis, require the competing group interpretation to be
        // physically impossible. Without explicit total, likewise rule out a
        // removal in every group. Never assume a feasible competing scope.
        if(inferredUnit && removed<=groups)return null;
        if(inferredTotal && removed<=perGroup)return null;
        ExactCalculator.Result check=ExactCalculator.evaluate(groups+"*"+perGroup+"-"+removed);
        if(check==null)return null;
        try{
            long total=check.value.longValueExact();
            if(total<0||total+removed!=groups*perGroup)return null;
            return new Proof(groups,perGroup,removed,total,unit,m.group("explain")!=null && m.group("explain").startsWith("explica"),inferredUnit,inferredTotal);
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
