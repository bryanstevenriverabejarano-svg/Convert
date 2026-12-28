package salve.core.mind;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Narrow bridge to the existing finite-model laboratory oracle. Only an
 * explicitly framed fictional/logic exercise, two simple quantified premises
 * and a query over the same typed sets may enter the oracle. Unknown grammar,
 * referents, or extra entities are deliberately left to ordinary conversation.
 */
public final class ExplicitDeductionGrounding {
    private ExplicitDeductionGrounding() { }
    private static final String LABEL = "[\\p{L}\\p{N}]+(?: [\\p{L}\\p{N}]+){0,7}";
    private static final Pattern CASE = Pattern.compile("^(?:salve[,:]? )?"
            +"(?:ejercicio ficticio (?:independiente|de l[oó]gica)|otro ejercicio ficticio independiente|ejercicio de l[oó]gica)"
            +"[:.] ([^.!?;]{10,180})[.;] ([^.!?;]{10,180})[.;] ¿?([^?]{8,180})[?]"
            +"(?: (?:explica(?:me)? por qu[eé]|justifica(?: tu respuesta)?|razona con esas dos reglas|responde en (?:una|dos|tres) frases?)[.]?)?$");
    private static final Pattern CLAIM = Pattern.compile("^(todos los|todas las|todo|toda|ninguno de los|ninguna de las|ning[uú]n|ninguna|algunos|algunas|alg[uú]n|alguna)"
            +" ("+LABEL+"?) (no )?(son|es|tienen|tiene|pertenecen a|pertenece a|est[aá]n en|est[aá] en) ("+LABEL+")$");
    private static final Pattern NECESSARY = Pattern.compile("^(?:se deduce(?: necesariamente)?|podemos concluir(?: necesariamente)?|es necesariamente cierto) que (.+)$");
    private static final Pattern POSSIBLE = Pattern.compile("^(?:puede haber|es posible que haya) (?:un|una|alg[uú]n|alguna) ("+LABEL+") (?:en|dentro de) ("+LABEL+")$");
    private static final Pattern LOCATION_SUBJECT = Pattern.compile("^(?:objetos|elementos|objeto|elemento) (?:de|en|del) (.+)$");
    private static final Pattern LOCATION = Pattern.compile("^(?:caja|recipiente|contenedor|habitaci[oó]n|sala|bolsa|isla)(?: [\\p{L}\\p{N}]+){0,6}$");
    private static final Pattern COMPLEX_LABEL = Pattern.compile("\\b(?:que|no|si|o|y|todos|todas|ninguno|ninguna|algunos|algunas|son|es|tienen|tiene|pertenece|pertenecen|esta|estan|excepto|salvo|mayoria|quizas|algunos|alguno)\\b");
    private static final Pattern ARTICLE = Pattern.compile("^(?:el|la|los|las|un|una) ");
    private enum Kind { CATEGORY, ATTRIBUTE, LOCATION }
    public enum Status { INCONSISTENT, ENTAILED, REFUTED, UNDERDETERMINED }
    public enum Mode { NECESSITY, POSSIBILITY }

    private static final class Label {
        final Kind kind;
        final String text;
        /** 1=singular, 2=plural, 0=not an inflecting category. */
        final int number;
        Label(Kind kind, String text, int number) {
            this.kind=kind;this.text=text;this.number=number;
        }
        boolean matches(Label other) {
            if (other == null || kind!=other.kind) return false;
            if (text.equals(other.text)) return true;
            if(kind!=Kind.CATEGORY || number==0 || other.number==0 || number==other.number) return false;
            String[] singular=(number==1?text:other.text).split(" ",2);
            String[] plural=(number==2?text:other.text).split(" ",2);
            String tail1=singular.length==2?singular[1]:"",tail2=plural.length==2?plural[1]:"";
            // Bounded, first noun only: no stemming entire phrases, synonym
            // guesses, or identifying objects with a property they might have.
            return tail1.equals(tail2) && singular[0].length()>=3
                    && (plural[0].equals(singular[0]+"s") || plural[0].equals(singular[0]+"es"));
        }
        String render() {
            if(kind==Kind.ATTRIBUTE) return "objetos con "+text;
            if(kind==Kind.LOCATION) return "objetos en "+text;
            return text;
        }
    }

    private static Label label(Kind kind,String text,int number) {
        String clean=ARTICLE.matcher(text.trim()).replaceFirst("").replace(" de tipo "," tipo ");
        if(clean.isEmpty() || COMPLEX_LABEL.matcher(FastText.foldWords(clean)).find() || clean.length()>100) return null;
        if(kind==Kind.LOCATION&&!LOCATION.matcher(clean).matches())return null;
        return new Label(kind,clean,kind==Kind.CATEGORY?number:0);
    }
    private static Label subject(String text,int number){
        Matcher loc=LOCATION_SUBJECT.matcher(text);
        if(loc.matches()){
            Label location=label(Kind.LOCATION,loc.group(1),0);
            if(location!=null)return location;
            // "objetos de la clase N" names a category, not a physical
            // location. Only explicit class/type descriptors can take this
            // route; untyped names or ambiguous possessions still abstain.
            String descriptor=ARTICLE.matcher(loc.group(1)).replaceFirst("");
            if(!descriptor.matches("(?:clase|tipo) [\\p{L}\\p{N}]+"))return null;
        }
        return label(Kind.CATEGORY,text,number);
    }

    private static final class Raw {
        final Label from,to;
        final CategoricalDeduction.Quantifier relation;
        Raw(Label from,Label to,CategoricalDeduction.Quantifier relation){this.from=from;this.to=to;this.relation=relation;}
    }
    private static Raw claim(String text){
        Matcher m=CLAIM.matcher(text);
        if(!m.matches())return null;
        String quantifier=FastText.foldWords(m.group(1)),verb=FastText.foldWords(m.group(4));
        boolean negative=m.group(3)!=null;
        CategoricalDeduction.Quantifier relation;
        if(quantifier.startsWith("todo")||quantifier.startsWith("toda")) relation=negative?null:CategoricalDeduction.Quantifier.ALL;
        else if(quantifier.startsWith("ningun")) relation=negative?null:CategoricalDeduction.Quantifier.NONE;
        else relation=negative?CategoricalDeduction.Quantifier.SOME_NOT:CategoricalDeduction.Quantifier.SOME;
        if(relation==null)return null;
        boolean plural=quantifier.equals("todos los")||quantifier.equals("todas las")
                ||quantifier.equals("ninguno de los")||quantifier.equals("ninguna de las")
                ||quantifier.equals("algunos")||quantifier.equals("algunas");
        Label from=subject(m.group(2),plural?2:1);
        // Membership, properties and locations stay distinct even if a word
        // is spelled the same in two different roles.
        Kind kind=verb.startsWith("tien")?Kind.ATTRIBUTE:verb.endsWith(" en")?Kind.LOCATION:Kind.CATEGORY;
        boolean verbPlural=verb.equals("son")||verb.equals("tienen")||verb.equals("pertenecen a")||verb.equals("estan en");
        Label to=label(kind,m.group(5),verbPlural?2:1);
        if(from==null||to==null)return null;
        return new Raw(from,to,relation);
    }

    public static final class Result {
        public final Status status;
        public final Mode mode;
        private final String answer;
        Result(Status status,Mode mode,String answer){this.status=status;this.mode=mode;this.answer=answer;}
        /** Logical classification of the supplied fictional premises, not a world fact. */
        public String answer(){return answer;}
        public String receipt(){return "Deducción local (premisas explícitas): "+mode.name()+" / "+status.name()
                +" / mundo real no verificado.";}
    }

    static CategoricalDeduction.Form parseForm(String input){
        if(input==null||input.length()>550)return null;
        Matcher c=CASE.matcher(FastText.collapseSpaces(input.toLowerCase(java.util.Locale.ROOT)).trim());
        if(!c.matches())return null;
        Raw a=claim(c.group(1)),b=claim(c.group(2));
        if(a==null||b==null)return null;
        String question=c.group(3).trim();
        Matcher n=NECESSARY.matcher(question),p=POSSIBLE.matcher(question);
        Mode mode;
        Raw query;
        if(n.matches()){mode=Mode.NECESSITY;query=claim(n.group(1));}
        else if(p.matches()){
            mode=Mode.POSSIBILITY;
            Label from=subject(p.group(1),1),to=label(Kind.LOCATION,p.group(2),0);
            query=from==null||to==null?null:new Raw(from,to,CategoricalDeduction.Quantifier.SOME);
        }else return null;
        if(query==null)return null;
        List<Label> labels=new ArrayList<>();
        CategoricalDeduction.Clause first=typed(a,labels,true),second=typed(b,labels,true),target=typed(query,labels,false);
        if(first==null||second==null||target==null)return null;
        return new CategoricalDeduction.Form(first,second,target,mode==Mode.POSSIBILITY
                ?CategoricalDeduction.QueryKind.POSSIBILITY:CategoricalDeduction.QueryKind.NECESSITY);
    }

    /** Reuse the original #658 literal-proposal verification and oracle receipt. */
    public static Result evaluate(String input){
        CategoricalDeduction.Form form=parseForm(input);
        if(form==null)return null;
        CategoricalDeduction.Receipt proof=CategoricalDeduction.verify(input,form.premise1,form.premise2,form.query);
        if(proof==null)return null;
        Status status;
        switch(proof.outcome){
            case ENTAILED: status=Status.ENTAILED;break;
            case REFUTED: status=Status.REFUTED;break;
            case UNDETERMINED: status=Status.UNDERDETERMINED;break;
            case INCONSISTENT: status=Status.INCONSISTENT;break;
            default: throw new AssertionError(proof.outcome);
        }
        Mode mode=form.kind==CategoricalDeduction.QueryKind.POSSIBILITY?Mode.POSSIBILITY:Mode.NECESSITY;
        return new Result(status,mode,answer(status,mode,form.premise1,form.premise2,form.query));
    }
    private static int index(Label wanted,List<Label> labels,boolean add){
        int found=-1;
        for(int i=0;i<labels.size();i++)if(wanted.matches(labels.get(i))){
            if(found>=0)return -1; // ambiguous label binding
            found=i;
        }
        if(found>=0)return found;
        if(!add||labels.size()>=3)return -1;
        for(Label previous:labels)if(previous.kind==wanted.kind && FastText.fold(previous.text).equals(FastText.fold(wanted.text)))return -1;
        labels.add(wanted);return labels.size()-1;
    }
    private static String key(Label label){
        return (label.kind==Kind.ATTRIBUTE?"tener:":label.kind==Kind.LOCATION?"ubicacion:":"categoria:")+label.text;
    }
    private static CategoricalDeduction.Clause typed(Raw raw,List<Label> labels,boolean add){
        int from=index(raw.from,labels,add),to=index(raw.to,labels,add);
        return from<0||to<0||from==to?null:new CategoricalDeduction.Clause(
                key(labels.get(from)),key(labels.get(to)),raw.relation);
    }
    private static String render(String term){
        if(term.startsWith("tener:"))return "objetos con "+term.substring("tener:".length());
        if(term.startsWith("ubicacion:"))return "objetos en "+term.substring("ubicacion:".length());
        return term.startsWith("categoria:")?term.substring("categoria:".length()):term;
    }
    private static String answer(Status s,Mode mode,CategoricalDeduction.Clause a,CategoricalDeduction.Clause b,
                                 CategoricalDeduction.Clause q){
        if(s==Status.INCONSISTENT)return "Las premisas son incompatibles. No existe un modelo que las satisfaga simultáneamente.";
        if(s==Status.ENTAILED)return "Sí, se deduce necesariamente de las premisas. Todos los modelos compatibles satisfacen esa conclusión.";
        if(s==Status.UNDERDETERMINED)return mode==Mode.POSSIBILITY
                ?"Sí, es posible pero no queda demostrado que ocurra. Hay modelos compatibles tanto con esa posibilidad como sin ella."
                :"No se deduce necesariamente. Hay modelos compatibles con la conclusión y otros en los que no se cumple.";
        String exclusion=exclusion(a,b,q);
        if(exclusion==null)exclusion=exclusion(b,a,q);
        return "No, esa conclusión queda refutada por las premisas. "+(exclusion==null
                ?"Ningún modelo compatible satisface esa conclusión.":exclusion);
    }

    /** Explain the common ALL(A,B), NONE(C,B), SOME(A,C) refutation generically. */
    private static String exclusion(CategoricalDeduction.Clause universal,CategoricalDeduction.Clause disjoint,
                                    CategoricalDeduction.Clause q){
        if(universal.quantifier!=CategoricalDeduction.Quantifier.ALL || disjoint.quantifier!=CategoricalDeduction.Quantifier.NONE
                || q.quantifier!=CategoricalDeduction.Quantifier.SOME)return null;
        String a=universal.subject,b=universal.predicate;
        String c=disjoint.subject.equals(b)?disjoint.predicate:disjoint.predicate.equals(b)?disjoint.subject:null;
        if(c==null || !((q.subject.equals(a)&&q.predicate.equals(c))||(q.predicate.equals(a)&&q.subject.equals(c))))return null;
        return "Todos los miembros de «"+render(a)+"» pertenecen a «"+render(b)
                +"», mientras «"+render(c)+"» no contiene ningún miembro de ese conjunto, así que los dos grupos no se cruzan.";
    }
}