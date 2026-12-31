package salve.core.reading;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
public final class ArchivedStoryNotice {
 private ArchivedStoryNotice(){}
 private static String bounded(String text,int max){
  if(text==null)return "";
  String s=text.replaceAll("[\\p{Cntrl}]+"," ").trim().replace('«','“').replace('»','”');
  if(s.length()<=max)return s;
  int end=max-1;if(end>0&&Character.isHighSurrogate(s.charAt(end-1)))end--;
  return s.substring(0,end)+"…";
 }
 public static boolean compare(String question){
  String s=Normalizer.normalize(question==null?"":question,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
  return s.matches("(?s).*\\b(?:compara|comparame|ambos|ambas|las dos|los dos|diferencias entre)\\b.*");
 }
 /** Titles alone are evidence of catalog entries, not authors or the contents of the work. */
 public static String clarify(List<String> titles){
  if(titles==null||titles.size()<2||titles.size()>3)return "";
  List<String> options=new ArrayList<>();
  for(String title:titles){String safe=bounded(title,120);if(safe.isEmpty())return "";options.add("«"+safe+"»");}
  return "Tengo más de una obra guardada que coincide con ese nombre. ¿Te refieres a "+String.join(" o a ",options)+"?";
 }
 public static String missing(String title,String summary){
  String t=bounded(title,120);if(t.isEmpty())return "";
  String s=bounded(summary,520);
  if(s.isEmpty())return "Tengo registrada la obra «"+t+"», pero no encuentro su texto original. No quiero inventar el recuerdo.";
  return "Tengo registrado «"+t+"», pero no encuentro ahora el texto original. Según el resumen que guardé: "+s+" No puedo confirmar quién me lo contó solo con ese registro.";
 }
}
