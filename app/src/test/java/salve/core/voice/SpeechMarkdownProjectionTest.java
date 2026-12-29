package salve.core.voice;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import salve.core.conversation.LiveDraft;
import static org.junit.Assert.*;

public class SpeechMarkdownProjectionTest {
    private static String speech(String text){return SpeechMarkdownProjection.forSpeech(text,"Explícame el tema");}
    private static String normal(String text){return text.replaceAll("\\s+"," ").trim();}
    private static String prefix(){StringBuilder s=new StringBuilder();for(int i=0;i<24;i++)s.append("Inicio ").append(i).append(". ");return s.toString();}
    @Test public void s430StyleLongSectionsAndListsAreSpeechOnly(){
        StringBuilder text=new StringBuilder();
        for(int i=0;i<30;i++)text.append("**Sección ").append(i).append("**\n* Primer detalle importante.\n* Segundo detalle.\n");
        String raw=text.toString(),output=speech(raw);
        assertTrue(raw.length()>1700);assertTrue(raw.contains("**Sección"));assertFalse(output.contains("*"));
        assertEquals(normal(raw.replace("*","")),normal(output));
        assertEquals(raw,text.toString());
    }
    @Test public void nestedEmphasisUnderlineAndListsPreserveWords(){
        String raw="**Texto *interior*** y _otro_.\n* Uno\n  + Dos\n- Tres\n***\nÚltimo.";
        assertEquals("Texto interior y otro.\n Uno\n   Dos\n Tres\n\nÚltimo.",speech(raw));
    }
    @Test public void nestedMarkdownListsDoNotBecomeCodeWithoutContext(){
        assertEquals(" Padre\n     Hijo\nFin.",speech("* Padre\n    * Hijo\nFin."));
        assertEquals("    * código aislado\nFin.",speech("    * código aislado\nFin."));
    }
    @Test public void mathWildcardsEscapesAndLiteralStarsAreNotDeleted(){
        String raw="a*b, a*b*c, 2**3, x * y, -5, *.txt, *.*, \\* literal, variable_name y *args.";
        assertEquals(raw,speech(raw));
        assertEquals("a*b y Resultado",speech("a*b y **Resultado**"));
        assertEquals("**asterisco**",SpeechMarkdownProjection.forSpeech("**asterisco**","Lee literalmente los asteriscos."));
        assertEquals("*archivo*",SpeechMarkdownProjection.forSpeech("*archivo*","Explica el comodín"));
        assertEquals("Texto",SpeechMarkdownProjection.forSpeech("**Texto**","No leas los asteriscos."));
        assertEquals("Texto",SpeechMarkdownProjection.forSpeech("**Texto**","Quiero oírlo sin asteriscos."));
    }
    @Test public void codeSpansAndFencesKeepLiteralMarkup(){
        String raw="**Usa `a*b` aquí**.\n```python\n*args = a*b\n**literal**\n```\n**Fin**";
        String output=speech(raw);
        assertEquals("Usa `a*b` aquí.\n```python\n*args = a*b\n**literal**\n```\nFin",output);
        assertEquals("    * indented code\nFin",speech("    * indented code\n**Fin**"));
    }
    @Test public void flattenedBulletBeforeBoldHeadingIsNotMultiplication(){
        String raw="Principios. * **Criterio:** uno. * **Segundo:** dos. x * y; `z * **code**`";
        assertEquals("Principios.  Criterio: uno.  Segundo: dos. x * y; `z * **code**`",speech(raw));
        assertEquals("x * y y a*b",speech("x * y y a*b"));
    }
    @Test public void pendingMarkerAtEndOfTokenDoesNotLeakInStreaming(){
        SpeechMarkdownProjection p=SpeechMarkdownProjection.streaming("Cuenta algo");
        String raw="Texto. *";
        assertEquals(raw.length()-1,p.safeEnd(raw,0,raw.length(),false));
        raw="Texto. **";assertEquals(raw.length()-2,p.safeEnd(raw,0,raw.length(),false));
        raw="Texto. * **";assertEquals("Texto. ".length(),p.safeEnd(raw,0,raw.length(),false));
        raw="Texto. * **Criterio. ";assertEquals("Texto. ".length(),p.safeEnd(raw,0,raw.length(),false));
        raw="Texto. * **Criterio.** Fin";assertEquals(raw.length(),p.safeEnd(raw,0,raw.length(),false));
        assertEquals("Texto.  Criterio. Fin",p.project(raw,0,raw.length()));
        LiveDraft d=new LiveDraft(UnaryOperator.identity(),10000,p);
        String q=prefix();d.append(q+"*");List<String> heard=new ArrayList<>();
        String step=d.nextSpeech(false);if(step!=null)heard.add(step);
        d.append(" **");step=d.nextSpeech(false);if(step!=null)heard.add(step);
        d.append("Criterio. ");step=d.nextSpeech(false);if(step!=null)heard.add(step);
        d.append("Final**. ");step=d.nextSpeech(false);if(step!=null)heard.add(step);
        heard.addAll(d.drainSpeech());
        assertFalse(String.join(" ",heard).contains("*"));assertEquals(normal(speech(q+"* **Criterio. Final**.")),normal(String.join(" ",heard)));
        assertTrue(d.visible().contains("* **Criterio."));
    }    @Test public void formattingOnlyDoesNotNeedSpeech(){
        assertTrue(speech("***").trim().isEmpty());assertEquals("*",speech("*"));
    }
    @Test public void incrementalOpenerDefersOnlyItsOwnTextAndClosingDoesNotDuplicate(){
        LiveDraft d=new LiveDraft(UnaryOperator.identity(),10000,SpeechMarkdownProjection.streaming("Cuenta una historia"));
        String p=prefix();d.append(p+"**Inicio de sección. Una frase ");
        List<String> spoken=new ArrayList<>();String first=d.nextSpeech(false);
        assertNotNull(first);spoken.add(first);assertFalse(first.contains("*"));assertEquals(normal(p),normal(first));
        assertNull(d.nextSpeech(false));d.append("todavía abierta. ");
        assertNull(d.nextSpeech(false));d.append("Ahora termina**.\n* Una lista.\n");
        String next=d.nextSpeech(false);assertNotNull(next);spoken.add(next);spoken.addAll(d.drainSpeech());
        String raw=p+"**Inicio de sección. Una frase todavía abierta. Ahora termina**.\n* Una lista.\n";
        assertEquals(raw.trim(),d.visible());assertEquals(normal(speech(raw)),normal(String.join(" ",spoken)));
        assertNull(d.nextSpeech(true));assertFalse(String.join(" ",spoken).contains("*"));
    }
    @Test public void anUnmatchedLiteralStarCannotFreezeAnEntireDraft(){
        LiveDraft d=new LiveDraft(UnaryOperator.identity(),10000,SpeechMarkdownProjection.streaming("Cuenta algo"));
        String p=prefix();d.append(p+"*args literal. ");assertNotNull(d.nextSpeech(false));
        StringBuilder longText=new StringBuilder();for(int i=0;i<50;i++)longText.append("Palabra. ");
        d.append(longText.toString());String next=d.nextSpeech(false);assertNotNull(next);assertTrue(next.contains("*args"));
        List<String> tail=d.drainSpeech();assertFalse(tail.toString().contains("*args"));assertTrue(d.visible().contains("*args"));
    }
    @Test public void multipleRawFragmentsKeepWordsAndLiteralMath(){
        LiveDraft d=new LiveDraft(UnaryOperator.identity(),10000,SpeechMarkdownProjection.streaming("Explica una historia"));
        StringBuilder s=new StringBuilder();for(int i=0;i<100;i++)s.append("**Parte ").append(i).append("**. a*b.\n* Detalle.\n");
        String raw=s.toString();List<String> pieces=new ArrayList<>();
        for(int i=0;i<raw.length();i+=97){d.append(raw.substring(i,Math.min(raw.length(),i+97)));String next=d.nextSpeech(false);if(next!=null)pieces.add(next);}
        pieces.addAll(d.drainSpeech());assertEquals(raw.trim(),d.visible());
        assertEquals(normal(speech(raw)),normal(String.join(" ",pieces)));
        assertTrue(String.join(" ",pieces).contains("a*b"));assertFalse(String.join(" ",pieces).contains("**"));
    }
    @Test public void literalReadingStreamingUsesRawMarkers(){
        LiveDraft d=new LiveDraft(UnaryOperator.identity(),10000,SpeechMarkdownProjection.streaming("Lee literalmente los asteriscos."));
        String raw=prefix()+"**x**.\n* ejemplo.";
        d.append(raw);List<String> pieces=d.drainSpeech();assertEquals(normal(raw),normal(String.join(" ",pieces)));
    }
    private static String source(String name)throws Exception{
        Path p=Paths.get("src/main/java",name);if(!Files.exists(p))p=Paths.get("app/src/main/java",name);
        return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
    }
    @Test public void actualFinalAndStreamPathsProjectSpeechNotChatHistory()throws Exception{
        String motor=source("salve/core/MotorConversacional.java"),draft=source("salve/core/conversation/LiveDraft.java");
        assertTrue(motor.contains("SpeechMarkdownProjection.streaming(illustrationRequest)"));
        assertTrue(motor.contains("speechText=salve.core.voice.SpeechMarkdownProjection.forSpeech(projected,auditInput)"));
        assertTrue(motor.contains("final TextToSpeech speechEngine=tts;"));
        assertTrue(motor.contains("speechEngine.speak(speechText, TextToSpeech.QUEUE_FLUSH"));
        assertTrue(motor.contains("monitorTypedSpeech(speechEngine,utteranceId,speechText.length())"));
        assertTrue(motor.contains("String visibleText = texto +"));
        assertTrue(motor.contains("tts.speak(text, TextToSpeech.QUEUE_ADD"));
        assertTrue(draft.contains("speechProjection.project(clean,from,end)"));
        assertTrue(draft.contains("spoken = clean.substring(0, end)"));
        assertFalse(draft.substring(draft.indexOf("public synchronized String visible()"),draft.indexOf("public synchronized String nextSpeech")).contains("speechProjection"));
    }
}