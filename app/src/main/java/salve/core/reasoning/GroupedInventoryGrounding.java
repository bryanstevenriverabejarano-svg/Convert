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
            +"|ejercicio (?:de )?(?:calculo|aritmetica|matematicas)|problema (?:de )?(?:calculo|aritmetica|matematicas)|ejercicio ficticio de (?:calculo|aritmetica|matematicas))[:.,] "
            +"(?:para (?:explicar|entender|comprobar|demostrar|practicar|aplicar) (?:una?|el|la) "
            +"(?:regla|operacion|formula|calculo|metodo)(?: general| basica| sencilla)?[,;:] )?)?"
            +"(?:si )?(?:tengo|hay) (?<groups>"+COUNT_TOKEN+") (?<groupLabel>"+LABEL_TOKEN+")"
            +" con (?<per>"+COUNT_TOKEN+") (?<unit>"+LABEL_TOKEN+") cada (?:una|uno)"
            +"(?<join> y |[.;] si )"
            +"(?:retiro|quito|saco|retiramos|quitamos|sacamos|pierdo|perdemos|se retiran|se quitan|se sacan|se pierden)"
            +" (?<removed>"+COUNT_TOKEN+")(?: (?<removedUnit>"+LABEL_TOKEN+"))?"
            +"(?:(?<total> en total| del total)|(?<each> de cada (?:una|uno)| en cada (?:una|uno)))?[,.;] ¿?cuant[oa]s(?: (?<asked>"+LABEL_TOKEN+"))? quedan[?]"
            +"(?: (?<explain>"+EXPLANATION+")[.]?)?$");
    // A first-person gift is an aggregate removal unless explicitly qualified.
    // The full question must identify the remaining item; grammatical agreement
    // can disambiguate a single omitted object only when it excludes the group.
    // Kept separate from older removal grammars that deliberately abstain.
    private static final Pattern GIFT=Pattern.compile("^(?:salve[,:]? )?(?:si )?tengo (?<groups>"+COUNT_TOKEN+") (?<groupLabel>"+LABEL_TOKEN+")"
            +" con (?<per>"+COUNT_TOKEN+") (?<unit>"+LABEL_TOKEN+") cada (?<groupGender>una|uno)"
            +" y regalo (?<removed>"+COUNT_TOKEN+")(?: (?<removedUnit>"+LABEL_TOKEN+"))?"
            +"(?: en total)?[,.;] ¿?cuant(?<askedGender>os|as)(?: (?<asked>(?!me\\b)"+LABEL_TOKEN+"))? (?:me )?quedan[?]$");

    // Conservative number agreement for a named singular unit only: no stemming
    // arbitrary nouns and no synonym guessing. The plural must be present in input.
    private static boolean singularOf(String singular,String plural){
        if(singular==null||singular.equals(plural))return false;
        if(singular.endsWith("z"))return (singular.substring(0,singular.length()-1)+"ces").equals(plural);
        if(singular.matches(".*[aeiou]$"))return (singular+"s").equals(plural);
        if(singular.matches(".*[lrndj]$"))return (singular+"es").equals(plural);
        return false;
    }

    private static Proof parseGift(String input){
        Matcher m=GIFT.matcher(FastText.foldWords(input));
        if(!m.matches())return null;
        String unit=m.group("unit"), group=m.group("groupLabel");
        String removedUnit=m.group("removedUnit"),asked=m.group("asked");
        if(group.equals(unit)||singularOf(group,unit)||singularOf(unit,group))return null;
        long groups=count(m.group("groups")),perGroup=count(m.group("per")),removed=count(m.group("removed"));
        if(groups<=0||perGroup<0||removed<=0)return null;
        boolean groupFeminine=m.group("groupGender").equals("una");
        boolean askedFeminine=m.group("askedGender").equals("as");
        // When the question does not name its target, don't guess between group
        // and item if grammatical agreement still allows the group.
        if(asked!=null&&!unit.equals(asked))return null;
        if(asked==null&&groupFeminine==askedFeminine)return null;
        if(removedUnit==null){
            String pronoun=m.group("removed");
            if(removed!=1||!(pronoun.equals("uno")||pronoun.equals("una"))
                    ||groupFeminine==pronoun.equals("una")||askedFeminine!=pronoun.equals("una"))return null;
        }else{
            if(group.equals(removedUnit)||singularOf(removedUnit,group))return null;
            if(!unit.equals(removedUnit)&&!(removed==1&&singularOf(removedUnit,unit)))return null;
        }
        ExactCalculator.Result check=ExactCalculator.evaluate(groups+"*"+perGroup+"-"+removed);
        if(check==null)return null;
        try{
            long total=check.value.longValueExact();
            if(total<0||total+removed!=groups*perGroup)return null;
            // Do not set inferredUnit/inferredTotal flags: their explanation is
            // specifically for the unrelated impossible-group-count rule.
            return new Proof(groups,perGroup,removed,total,unit,false,false,false,false,removedUnit==null);
        }catch(ArithmeticException invalid){return null;}
    }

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
            +"|ejercicio (?:de )?(?:calculo|aritmetica|matematicas)|problema (?:de )?(?:calculo|aritmetica|matematicas)|ejercicio ficticio de (?:calculo|aritmetica|matematicas))[:.,] "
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
        final boolean perGroupRemoval,giftAgreement;
        Proof(long groups,long perGroup,long removed,long total,String item){
            this(groups,perGroup,removed,total,item,false,false,false,false);
        }
        Proof(long groups,long perGroup,long removed,long total,String item,
              boolean explain,boolean inferredUnit,boolean inferredTotal){
            this(groups,perGroup,removed,total,item,explain,inferredUnit,inferredTotal,false);
        }
        Proof(long groups,long perGroup,long removed,long total,String item,boolean explain,boolean inferredUnit,boolean inferredTotal,boolean perGroupRemoval){
            this(groups,perGroup,removed,total,item,explain,inferredUnit,inferredTotal,perGroupRemoval,false);
        }
        Proof(long groups,long perGroup,long removed,long total,String item,boolean explain,boolean inferredUnit,boolean inferredTotal,boolean perGroupRemoval,boolean giftAgreement){
            this.groups=groups;this.perGroup=perGroup;this.removed=removed;this.total=total;this.item=item;
            this.explain=explain;this.inferredUnit=inferredUnit;this.inferredTotal=inferredTotal;this.perGroupRemoval=perGroupRemoval;this.giftAgreement=giftAgreement;
        }
        String expression(){return perGroupRemoval ? groups+" \u00d7 ("+perGroup+" - "+removed+")" : groups+" \u00d7 "+perGroup+" \u2212 "+removed;}
        String answer(){
            String result="Comprobación local: "+expression()+" = "+total+". Quedan "+total+" "+item+".";
            if(inferredUnit && inferredTotal) result+=" La pérdida supera tanto el número de grupos como la cantidad de cada grupo, de modo que se interpreta como elementos del total.";
            else if(inferredUnit) result+=" La pérdida supera el número de grupos, de modo que se interpreta como elementos del total.";
            else if(inferredTotal) result+=" La pérdida supera la cantidad de cada grupo, por lo que corresponde al total.";
            if(giftAgreement) result+=" La concordancia del pronombre y la pregunta excluye que se regale un grupo.";
            if(perGroupRemoval && explain) result+=" Primero se resta lo retirado de cada grupo y después se multiplica por el número de grupos.";
            else if(explain) result+=" Primero se multiplica el número de grupos por la cantidad de cada uno. Para comprobar, suma lo que queda y lo retirado: "+total+" + "+removed+" = "+(groups*perGroup)+", el total inicial.";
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
        if(!m.matches()){ Proof existing=parseExtended(input);return existing!=null?existing:parseGift(input); }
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
        if(m.group("each")!=null){
            // An explicit per-group removal needs a bound unit; no inferred
            // aggregate count or group interpretation is substituted.
            if(removedUnit==null||removed>perGroup)return null;
            ExactCalculator.Result check=ExactCalculator.evaluate(groups+"*("+perGroup+"-"+removed+")");
            if(check==null)return null;
            try{
                long total=check.value.longValueExact();
                if(total!=groups*(perGroup-removed))return null;
                return new Proof(groups,perGroup,removed,total,unit,
                        m.group("explain")!=null && m.group("explain").startsWith("explica"),false,false,true);
            }catch(ArithmeticException invalid){return null;}
        }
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
    static final class ScopeAmbiguity {
        final long groups,perGroup,removed,totalRemoval,eachRemoval;
        final String item;
        ScopeAmbiguity(long groups,long perGroup,long removed,long totalRemoval,long eachRemoval,String item){
            this.groups=groups;this.perGroup=perGroup;this.removed=removed;
            this.totalRemoval=totalRemoval;this.eachRemoval=eachRemoval;this.item=item;
        }
        String answer(){
            return "Comprobación local: si se retiran "+removed+" "+item+" en total, quedan "+totalRemoval
                    +" ("+groups+" × "+perGroup+" - "+removed+"). Si se retiran de cada grupo, quedan "
                    +eachRemoval+" ("+groups+" × ("+perGroup+" - "+removed+")). Falta indicar el alcance de la retirada.";
        }
        String receipt(){
            return "Retirada total (hipótesis): "+groups+" × "+perGroup+" - "+removed+" = "+totalRemoval
                    +"\nRetirada por grupo (hipótesis): "+groups+" × ("+perGroup+" - "+removed+") = "+eachRemoval
                    +"\nTotal final: indeterminado por alcance.\nEntrega: comprobación local con ExactCalculator.";
        }
    }
    static ScopeAmbiguity scopeAmbiguity(String input){
        if(input==null||input.length()>350)return null;
        Matcher m=EXTENDED.matcher(FastText.foldWords(input));
        if(!m.matches()||m.group("frame")==null||m.group("total")!=null||m.group("each")!=null)return null;
        String unit=m.group("unit"), group=m.group("groupLabel"), removedUnit=m.group("removedUnit"), asked=m.group("asked");
        // Require an explicit final item. If the omitted unit could also be
        // groups, do not claim these two hypotheses exhaust the readings.
        if(group.equals(unit)||asked==null||!unit.equals(asked)||(removedUnit!=null&&!unit.equals(removedUnit)))return null;
        long groups=count(m.group("groups")),perGroup=count(m.group("per")),removed=count(m.group("removed"));
        if(groups<=1||removed<=0||removed>perGroup||(removedUnit==null&&removed<=groups))return null;
        ExactCalculator.Result global=ExactCalculator.evaluate(groups+"*"+perGroup+"-"+removed);
        ExactCalculator.Result each=ExactCalculator.evaluate(groups+"*("+perGroup+"-"+removed+")");
        if(global==null||each==null)return null;
        try{
            long a=global.value.longValueExact(),b=each.value.longValueExact();
            if(a<0||b<0||a==b||a+removed!=groups*perGroup||b!=groups*(perGroup-removed))return null;
            return new ScopeAmbiguity(groups,perGroup,removed,a,b,unit);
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
