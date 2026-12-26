package salve.core.conversation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Resolve omitted measurement units inside a scope already identified by the caller.
 * Does not scan unrelated numbers or choose among contradictory units.
 */
public final class ContextualUnitScope {
    public enum Status { UNIFORM, ABSENT, AMBIGUOUS, MIXED_EXPLICIT }
    public enum Origin { EXPLICIT, INFERRED, UNKNOWN }
    public static final class Field {
        public final String unit;
        public final Origin origin;
        Field(String unit, Origin origin){this.unit=unit;this.origin=origin;}
    }
    public static final class Resolution {
        public final Status status;
        public final List<Field> fields;
        Resolution(Status status,List<Field> fields){this.status=status;this.fields=Collections.unmodifiableList(new ArrayList<>(fields));}
        public String commonUnit(){return status==Status.UNIFORM&&!fields.isEmpty()?fields.get(0).unit:"";}
    }
    private ContextualUnitScope(){}
    public static Resolution resolve(List<String> supplied) {
        if(supplied==null||supplied.isEmpty()||supplied.size()>128)return new Resolution(Status.ABSENT,Collections.emptyList());
        List<String> units=new ArrayList<>();
        Set<String> explicit=new LinkedHashSet<>();
        boolean missing=false;
        for(String raw:supplied){
            String normalized=canonical(raw);
            units.add(normalized);
            if(normalized.isEmpty())missing=true;else explicit.add(normalized);
        }
        Status status=explicit.isEmpty()?Status.ABSENT:explicit.size()==1?Status.UNIFORM:missing?Status.AMBIGUOUS:Status.MIXED_EXPLICIT;
        String sole=status==Status.UNIFORM?explicit.iterator().next():"";
        List<Field> result=new ArrayList<>();
        for(String unit:units)result.add(!unit.isEmpty()?new Field(unit,Origin.EXPLICIT):sole.isEmpty()?new Field("",Origin.UNKNOWN):new Field(sole,Origin.INFERRED));
        return new Resolution(status,result);
    }
    private static String canonical(String raw) {
        if(raw==null)return "";
        String s=Normalizer.normalize(raw.trim(),Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        switch(s){
            case "min":case "minuto":case "minutos":return "minuto";
            case "h":case "hora":case "horas":return "hora";
            case "s":case "segundo":case "segundos":return "segundo";
            case "kg":case "kilo":case "kilos":case "kilogramo":case "kilogramos":return "kilogramo";
            case "g":case "gramo":case "gramos":return "gramo";
            case "m":case "metro":case "metros":return "metro";
            case "cm":case "centimetro":case "centimetros":return "centimetro";
            case "l":case "litro":case "litros":return "litro";
            case "ml":case "mililitro":case "mililitros":return "mililitro";
            case "eur":case "€":case "euro":case "euros":return "euro";
            default:return s.length()<=30?s:"";
        }
    }
}
