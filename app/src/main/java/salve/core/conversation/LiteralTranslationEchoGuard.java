package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.HashSet;
import salve.core.text.FastText;

/**
 * An exact full-source echo can trigger a recheck, never certify translation.
 * Same-language requests, short texts, names, unknown source language and
 * close target languages deliberately abstain.
 */
public final class LiteralTranslationEchoGuard {
    private LiteralTranslationEchoGuard(){}
    /** Controller-only retry signal, never part of translation source. */
    public static final String RETRY_CONTEXT = " | CONTROL_TRANSLATION_EXACT_ECHO";
    private static final Pattern WORD=Pattern.compile("[\\p{L}]+");
    private static final Pattern SPANISH_STRONG=Pattern.compile(
            "\\b(?:hoy|ayer|manana|ahora|llevo|llevamos|llevaba|tenemos|tengo|estoy|estamos|estaban|compramos|compraste|necesito|necesitamos|quiero|queremos|quisiera|deseamos|podemos|puedo|puedes|fuimos|hemos|habian|habia|habra|habria|deberiamos|debemos|entonces|aunque|todavia|mientras)\\b");
    private static final Pattern SPANISH_FUNCTION=Pattern.compile(
            "\\b(?:una|unas|los|las|un|y|pero|porque|del|al|nuestro|nuestra|conmigo|contigo|que|quien|donde)\\b");
    private static final Pattern NON_CLOSE_TARGET=Pattern.compile(
            "^(?:frances|ingles|aleman|neerlandes|holandes|ruso|polaco|sueco|griego|hebreo|arabe|turco|ucraniano|japones|coreano|chino|mandarin|hindi|urdu|euskera|vasco)(?:-.*)?$");
    private static String exact(String s){
        return Normalizer.normalize(FastText.collapseSpaces(s).trim(),Normalizer.Form.NFC);
    }
    public static boolean likelySourceEcho(TranslationRequest request,String output){
        if(request==null||output==null||!NON_CLOSE_TARGET.matcher(FastText.foldWords(request.target)).matches())return false;
        String source=exact(request.source),draft=exact(output);
        if(!source.equals(draft))return false;
        String folded=FastText.foldWords(source);
        Matcher words=WORD.matcher(folded);
        int count=0;while(words.find())count++;
        if(count<5||!SPANISH_FUNCTION.matcher(folded).find())return false;
        HashSet<String> strong=new HashSet<>();
        Matcher markers=SPANISH_STRONG.matcher(folded);
        while(markers.find())strong.add(markers.group());
        return strong.size()>=2;
    }
}
