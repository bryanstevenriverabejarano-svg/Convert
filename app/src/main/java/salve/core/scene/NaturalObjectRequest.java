package salve.core.scene;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
/** Bounded structured geometry request; natural wording is parsed into the existing native geometry model rather than a web image query. */
public final class NaturalObjectRequest {
 private static final Pattern LAB=Pattern.compile("^(?:salve )?(?:(?:abre|muestra|activa|inicia|crea|quiero abrir) (?:el |un )?)?laboratorio de objetos(?:\\s*:|\\s+con\\s+|$)");
 private static final Pattern SCENE=Pattern.compile("^(?:salve )?(?:crea|genera|haz|monta|construye|prepara) (?:una |la )?escena(?: de objetos| geometrica| interactiva)? (?:con|de)\\s+");
 private static final Pattern SHAPE=Pattern.compile("\\b(?:circulos?|rectangulos?|cuadrados?|triangulos?)\\b");
 private static final Pattern PART=Pattern.compile("(1|2|3|4|un|una|uno|dos|tres|cuatro)\\s+(circulos?|rectangulos?|cuadrados?|triangulos?)(?:\\s+(azul(?:es)?|blanc[oa]s?|verdes?|roj[oa]s?|amarill[oa]s?|gris(?:es)?))?");
 public static String fold(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[.!?…]+$","").trim().replaceAll(" +"," ");}
 public static boolean requested(String input){String q=fold(input);return LAB.matcher(q).find()||(SCENE.matcher(q).find()&&SHAPE.matcher(q).find()&&parse(input)!=null);}
 public static final class Spec {
  public final Map<ObjectLab.Shape,Integer> counts;
  public final Map<ObjectLab.Shape,List<ObjectLab.Color>> palette;
  Spec(Map<ObjectLab.Shape,Integer> counts,Map<ObjectLab.Shape,List<ObjectLab.Color>> palette){this.counts=Collections.unmodifiableMap(new EnumMap<>(counts));Map<ObjectLab.Shape,List<ObjectLab.Color>> copy=new EnumMap<>(ObjectLab.Shape.class);for(Map.Entry<ObjectLab.Shape,List<ObjectLab.Color>> e:palette.entrySet())copy.put(e.getKey(),Collections.unmodifiableList(new ArrayList<>(e.getValue())));this.palette=Collections.unmodifiableMap(copy);}
  public String colorGuide(){StringBuilder b=new StringBuilder();for(Map.Entry<ObjectLab.Shape,List<ObjectLab.Color>> e:palette.entrySet())for(ObjectLab.Color c:e.getValue())if(c!=null)b.append(e.getKey()).append('=').append(c).append(' ');return b.toString();}
  public ObjectLab.Color colorFor(ObjectLab.Shape shape,int slot){List<ObjectLab.Color> l=palette.get(shape);return l!=null&&slot<l.size()?l.get(slot):null;}
  public boolean colorsMatch(List<ObjectLab.Node> nodes){Map<ObjectLab.Shape,Map<ObjectLab.Color,Integer>> actual=new EnumMap<>(ObjectLab.Shape.class);for(ObjectLab.Node node:nodes){Map<ObjectLab.Color,Integer> cols=actual.computeIfAbsent(node.shape,k->new EnumMap<>(ObjectLab.Color.class));cols.put(node.color,cols.getOrDefault(node.color,0)+1);}for(Map.Entry<ObjectLab.Shape,List<ObjectLab.Color>> e:palette.entrySet()){Map<ObjectLab.Color,Integer> expected=new EnumMap<>(ObjectLab.Color.class);for(ObjectLab.Color c:e.getValue())if(c!=null)expected.put(c,expected.getOrDefault(c,0)+1);Map<ObjectLab.Color,Integer> got=actual.getOrDefault(e.getKey(),Collections.emptyMap());for(Map.Entry<ObjectLab.Color,Integer> c:expected.entrySet())if(got.getOrDefault(c.getKey(),0)<c.getValue())return false;}return true;}
 }
 public static Spec parse(String input){if(input==null||input.length()>220)return null;String q=fold(input);Matcher prefix=LAB.matcher(q);if(!prefix.find()){prefix=SCENE.matcher(q);if(!prefix.find())return null;}String body=q.substring(prefix.end()).trim().replaceFirst("^:\\s*","");if(body.isEmpty())return null;body=body.replaceAll("\\s+y\\s+",",");String[] parts=body.split(",",-1);if(parts.length<1||parts.length>8)return null;Map<ObjectLab.Shape,Integer> counts=new EnumMap<>(ObjectLab.Shape.class);Map<ObjectLab.Shape,List<ObjectLab.Color>> palette=new EnumMap<>(ObjectLab.Shape.class);int total=0;
  for(String part:parts){Matcher m=PART.matcher(part.trim());if(!m.matches())return null;int n;switch(m.group(1)){case "un":case "una":case "uno":n=1;break;case "dos":n=2;break;case "tres":n=3;break;case "cuatro":n=4;break;default:n=Integer.parseInt(m.group(1));}String label=m.group(2);ObjectLab.Shape shape=label.startsWith("circulo")?ObjectLab.Shape.CIRCLE:label.startsWith("triangulo")?ObjectLab.Shape.TRIANGLE:ObjectLab.Shape.RECT;ObjectLab.Color color=color(m.group(3));int count=counts.getOrDefault(shape,0)+n;total+=n;if(count>4||total>8)return null;counts.put(shape,count);List<ObjectLab.Color> colors=palette.computeIfAbsent(shape,k->new ArrayList<>());for(int i=0;i<n;i++)colors.add(color);}
  return new Spec(counts,palette);
 }
 private static ObjectLab.Color color(String name){if(name==null)return null;if(name.startsWith("azul"))return ObjectLab.Color.BLUE;if(name.startsWith("blanc"))return ObjectLab.Color.WHITE;if(name.startsWith("verde"))return ObjectLab.Color.GREEN;if(name.startsWith("roj"))return ObjectLab.Color.RED;if(name.startsWith("amarill"))return ObjectLab.Color.YELLOW;return ObjectLab.Color.GRAY;}
 /** Called outside an active lab only: do not claim a geometry mutation that never reached the engine. */
 public static boolean explicitGeometryAction(String input){String q=fold(input);return q.matches("^(?:salve )?(?:por favor )?(?:mueve|mover|desplaza|traslada|gira|girar|rota|rotar|agranda|aumenta|amplia|reduce|encoge) (?:el |la |los |las )?(?:circulo|cuadrado|rectangulo|triangulo)(?:\\s+.*)?$");}
}
