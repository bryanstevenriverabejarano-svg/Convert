package salve.core.cognition;

import salve.core.text.FastText;

/** Deny ambiguous or quoted requests before any normalisation or meaning-based proposal. */
final class IntentSafety {
    private IntentSafety() {}
    static boolean clean(String text,int max){
        if(text==null||text.length()>max||text.isBlank())return false;
        return text.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT
                ||Character.getType(c)==Character.SURROGATE||Character.getType(c)==Character.LINE_SEPARATOR||Character.getType(c)==Character.PARAGRAPH_SEPARATOR
                ||c==0x034f||c=='"'||c==39||c=='«'||c=='»'||c=='“'||c=='”'||c=='‘'||c=='’'||c==96);
    }
    static String words(String text){return FastText.foldWords(text,java.util.regex.Pattern.compile("[^a-z0-9+]+")).replaceFirst("^(?:oye )?salve ","").trim();}
    static boolean ambiguous(String text){
        String s=words(text);
        return s.matches("^(?:(?:por favor|oye) )?(?:no|nunca|jamas|si|imagina|supongamos|inventa|simula|finge|en un cuento|en una historia|ejemplo)\\b.*")
                ||s.matches(".*\\b(?:en un cuento|en una historia|como ejemplo|hipoteticamente)\\b.*");
    }
    static boolean question(String text){return text!=null&&(text.indexOf('?')>=0||text.indexOf('¿')>=0);}
    static boolean explicitEffectQuestion(String text){
        if(!question(text))return true;
        String s=words(text);
        return s.matches("^(?:por favor )?(?:puedes|podrias)\\b.*")&&!s.matches("^(?:por favor )?(?:puedes|podrias) (?:explicar|explicarme|explicarnos|decir|decirme|contar|contarme|mostrarme como|ensenarme como)\\b.*");
    }
    static boolean effect(String text,int max){return clean(text,max)&&!ambiguous(text)&&explicitEffectQuestion(text)&&!words(text).matches("^(?:como|que|por que|explica|explicame)\\b.*");}
}
