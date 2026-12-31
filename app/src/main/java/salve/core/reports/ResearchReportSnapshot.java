package salve.core.reports;
import java.net.URI;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
/** Frozen recent research report. The generated PDF can only use an actual completed receipt and its associated public raster. No network or model call here. */
public final class ResearchReportSnapshot {
 private static final Pattern REFERENCE=Pattern.compile("\\b(?:tu investigacion|la investigacion anterior|investigacion reciente|ultima investigacion|esta investigacion|esa investigacion|lo que investigaste|lo que buscaste|ultima busqueda|busqueda anterior|investigacion que (?:hiciste|realizaste)|investigacion previa)\\b");
 private static final Pattern IMAGE=Pattern.compile("\\b(?:foto|fotos|fotografia|fotografias|imagen|imagenes|ilustracion|ilustraciones)\\b");
 private static final Set<String> STOP=new HashSet<>(Arrays.asList("crea","crear","genera","generar","haz","prepara","elabora","redacta","guarda","informe","reporte","pdf","investigacion","investigaste","investigado","busqueda","buscaste","anterior","reciente","ultima","previa","hiciste","realizaste","incluye","incluya","fuente","fuentes","consultada","consultadas","consulta","resultado","resultados","fotografia","fotografias","foto","fotos","imagen","imagenes","real","encontraste","encontrada","encontrado","procedencia","archivo","terminado","muestra","muestrame","texto","busques","informacion","nueva","nuevo","porque","sobre","como","para","tras","esto","estas","estos","esas","esos","dichos","dicha","dicho","datos","contenido","utiliza","solo","unicamente","documento","tema","explicacion","explica","respecto","acerca","relacion","original","completo","despues","ahora","salve","quiero","puedes","podrias","favor"));
 private ResearchReportSnapshot(){}
 public static boolean requested(String input){return input!=null&&SelfReport.requested(input)&&REFERENCE.matcher(fold(input)).find();}
 public static boolean wantsImage(String input){return input!=null&&IMAGE.matcher(fold(input)).find()&&!Pattern.compile("\\b(?:sin|no incluyas|no pongas) (?:fotos?|fotografias?|imagenes?|ilustraciones?)\\b").matcher(fold(input)).find();}
 static String fold(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");}
 static Set<String> terms(String s){Set<String> out=new HashSet<>();for(String t:fold(s).split(" ")){if(t.length()<4||STOP.contains(t))continue;if(t.endsWith("s")&&t.length()>4)t=t.substring(0,t.length()-1);if(!STOP.contains(t))out.add(t);}return out;}
 public static boolean sameTopic(String request,String question){if(!requested(request)||question==null||question.trim().isEmpty())return false;Set<String> words=terms(request),topic=terms(question);if(words.isEmpty())return true;Set<String> hit=new HashSet<>(words);hit.retainAll(topic);return !hit.isEmpty();}
 private static boolean publicUrl(String value){if(value==null||value.length()>500)return false;try{URI u=URI.create(value);return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))&&u.getHost()!=null&&u.getRawUserInfo()==null;}catch(IllegalArgumentException invalid){return false;}}
 private static void validateText(String text,int max){if(text==null||text.trim().isEmpty()||text.length()>max)throw new IllegalArgumentException("text invalid");for(int i=0;i<text.length();){int cp=text.codePointAt(i);i+=Character.charCount(cp);if((cp>=0xd800&&cp<=0xdfff)||(Character.isISOControl(cp)&&cp!=10&&cp!=13))throw new IllegalArgumentException("text invalid");}}
 public static String body(String request,String question,String status,String answer,List<String> sources,String pageUrl,String imageUrl){
  if(!sameTopic(request,question))throw new IllegalArgumentException("topic not verified");validateText(question,2048);validateText(answer,12000);if(!Arrays.asList("ANSWERED","PARTIAL","SOURCES_ONLY").contains(status)||sources==null||sources.isEmpty()||sources.size()>9)throw new IllegalArgumentException("receipt invalid");
  LinkedHashSet<String> verified=new LinkedHashSet<>();for(String source:sources){if(!publicUrl(source))throw new IllegalArgumentException("source invalid");verified.add(source);}
  boolean picture=wantsImage(request);if(picture&&(!publicUrl(pageUrl)||!publicUrl(imageUrl)||!verified.contains(pageUrl)))throw new IllegalArgumentException("image not from same verified source");
  StringBuilder out=new StringBuilder("INFORME DE INVESTIGACIÓN DE SALVE\nTema investigado: ").append(question).append("\nEstado del recibo: ").append(status.equals("ANSWERED")?"respuesta con fuentes":status.equals("PARTIAL")?"investigación parcial":"fuentes sin conclusión verificada").append(". Recopilación del resultado ya obtenido, no una nueva búsqueda; el texto no certifica por sí solo sus afirmaciones.\n\nRESULTADO REGISTRADO\n").append(answer).append("\n\nFUENTES DEL RECIBO\n");int index=1;for(String url:verified)out.append(index++).append(". ").append(url).append('\n');
  if(picture)out.append("\nFOTOGRAFÍA RECUPERADA\nPágina de procedencia: ").append(pageUrl).append("\nArchivo de origen: ").append(imageUrl).append("\nImagen pública recuperada de la investigación, sin afirmar derechos de reutilización ni una interpretación visual nueva.\n");
  String body=out.toString();validateText(body,22000);return body;
 }
}
