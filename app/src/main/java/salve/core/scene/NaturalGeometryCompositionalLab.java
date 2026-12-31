package salve.core.scene;
import java.util.*;
import java.util.regex.*;
/** General bounded list composition: only complete, unambiguous mentions are admitted. */
public final class NaturalGeometryCompositionalLab {
    private static final Pattern COURTESY=Pattern.compile("^(?:(?:salve|por favor)(?:[, ]+))+");
    private static final Pattern INTENT=Pattern.compile("^(?:(?:me )?(?:puedes|podrias) (?:crear|generar|hacer|montar|construir|preparar|disenar)|(?:quiero que|necesito que|deseo que) (?:crees|generes|hagas|montes|construyas|prepares|disenes)|(?:crea|genera|haz|hazme|monta|construye|prepara|disena)|quiero|necesito|quisiera|deseo) (?:(?:una |la )?escena(?: de objetos| geometrica| interactiva)? (?:con|de)|(?:un |el )?laboratorio de objetos con)\\s+");
    private static final Pattern EXPLICIT=Pattern.compile("^(?:en el )?laboratorio de objetos(?:[:, ]+)(?:(?:crea|genera|haz|monta|construye|prepara|coloca|pon) )?");
    private static final Pattern BARE=Pattern.compile("^(circulo|cuadrado|rectangulo|triangulo)(?:\\s+.*)?$");
    private static final Pattern REF=Pattern.compile("^(uno|una|otro|otra) (azul|blanco|verde|rojo|amarillo|gris)$");
    private NaturalGeometryCompositionalLab(){}
    static NaturalObjectRequest.Spec parse(String raw){
        if(raw==null||raw.length()>220)return null;
        NaturalObjectRequest.Spec exact=NaturalObjectRequestNormalizerLab.parse(raw);if(exact!=null)return exact;
        String t=NaturalObjectRequest.fold(raw.trim()).replaceFirst("^[¿¡]+","");
        t=COURTESY.matcher(t).replaceFirst("").replaceFirst("(?:,? +por favor)$","").trim();
        Matcher m=INTENT.matcher(t);if(!m.find()){m=EXPLICIT.matcher(t);if(!m.find())return null;}
        String body=t.substring(m.end()).trim().replaceAll(",\\s+(?:y|e)\\s+",", ").replaceAll("\\bde color\\s+","").replaceAll("\\s+y\\s+",",");
        if(body.isEmpty())return null;
        String[] parts=body.split(",",-1);if(parts.length>12)return null;
        EnumMap<ObjectLab.Shape,List<ObjectLab.Color>> palette=new EnumMap<>(ObjectLab.Shape.class);
        ObjectLab.Shape last=null;int nextUncolored=-1,groupStart=-1,groupEnd=-1,total=0;boolean unresolvedPrior=false;
        for(String rawPart:parts){
            String part=rawPart.trim();if(part.isEmpty())return null;
            Matcher ref=REF.matcher(part);
            if(ref.matches()){
                if(last==null||unresolvedPrior)return null;List<ObjectLab.Color> list=palette.get(last);
                ObjectLab.Color color=color(ref.group(2));
                if(nextUncolored>=0){
                    if(nextUncolored>=groupEnd)return null;
                    if((nextUncolored==groupStart)!=ref.group(1).startsWith("un"))return null;
                    list.set(nextUncolored++,color);
                }else{
                    if(!ref.group(1).startsWith("otr")||list.size()>=4)return null;
                    list.add(color);total++;
                }
            }else{
                if(nextUncolored>groupStart&&nextUncolored<groupEnd)unresolvedPrior=true;
                if(BARE.matcher(part).matches())part="un "+part;
                NaturalObjectRequest.Spec p=NaturalObjectRequest.parse("Crea una escena con "+part);
                if(p==null||p.counts.size()!=1)return null;
                last=p.counts.keySet().iterator().next();List<ObjectLab.Color> colors=p.palette.get(last);
                List<ObjectLab.Color> list=palette.computeIfAbsent(last,k->new ArrayList<>());
                int start=list.size();
                if(start+colors.size()>4)return null;
                list.addAll(colors);total+=colors.size();
                if(colors.stream().allMatch(Objects::isNull)){nextUncolored=start;groupStart=start;groupEnd=list.size();}
                else{nextUncolored=-1;groupStart=-1;groupEnd=-1;}
            }
            if(total>8)return null;
        }
        EnumMap<ObjectLab.Shape,Integer> counts=new EnumMap<>(ObjectLab.Shape.class);
        for(Map.Entry<ObjectLab.Shape,List<ObjectLab.Color>> e:palette.entrySet())counts.put(e.getKey(),e.getValue().size());
        return counts.isEmpty()?null:new NaturalObjectRequest.Spec(counts,palette);
    }
    private static ObjectLab.Color color(String x){
        switch(x){case "azul":return ObjectLab.Color.BLUE;case "blanco":return ObjectLab.Color.WHITE;case "verde":return ObjectLab.Color.GREEN;case "rojo":return ObjectLab.Color.RED;case "amarillo":return ObjectLab.Color.YELLOW;default:return ObjectLab.Color.GRAY;}
    }
}
