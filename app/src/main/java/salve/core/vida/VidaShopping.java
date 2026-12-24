package salve.core.vida;
import java.math.BigDecimal;
import java.util.*;
/** Calculates from quantities confirmed by the user; no estimated recipes, prices or orders. */
public final class VidaShopping{
 private VidaShopping(){}
 static final class Amount{
  final String label,unit;final BigDecimal quantity;
  Amount(String l,String u,BigDecimal q){label=l;unit=u;quantity=q;}
  String key(){return VidaConversation.normalize(label)+"\u001f"+unit;}
 }
 private static Amount amount(String ingredient,String raw,String unit){
  ingredient=ingredient.trim();unit=VidaConversation.normalize(unit);
  if(ingredient.isEmpty()||!raw.trim().matches("[0-9]{1,6}(?:[.,][0-9]{1,3})?"))throw new IllegalArgumentException("Indica ingrediente y cantidad confirmada.");
  BigDecimal q=new BigDecimal(raw.trim().replace(',','.'));
  switch(unit){case "kg":q=q.multiply(BigDecimal.valueOf(1000));unit="g";break;case "l":q=q.multiply(BigDecimal.valueOf(1000));unit="ml";break;case "g":case "ml":case "ud":break;default:throw new IllegalArgumentException("Usa g, kg, ml, l o ud.");}
  return new Amount(ingredient,unit,q);
 }
 public static List<String> calculate(VidaLog log,String recipes,String pantry){
  if(recipes==null||pantry==null||recipes.length()>20000||pantry.length()>20000)throw new IllegalArgumentException("Lista demasiado larga.");
  Map<String,Integer> counts=new LinkedHashMap<>();Map<String,String> labels=new LinkedHashMap<>();
  for(VidaLog.PlannedMeal p:log.plan){String dish=VidaConversation.normalize(p.text);counts.merge(dish,1,Integer::sum);labels.put(dish,p.text);}
  Map<String,List<Amount>> byDish=new HashMap<>();
  for(String row:recipes.split("\n")){
   if(row.trim().isEmpty())continue;String[] f=row.split("\\|",-1);
   if(f.length!=4)throw new IllegalArgumentException("Receta: plato | ingrediente | cantidad | unidad.");
   String dish=VidaConversation.normalize(f[0]);if(!counts.containsKey(dish))throw new IllegalArgumentException("El plato no está en el menú.");
   if(f[1].trim().isEmpty()&&f[2].trim().isEmpty()&&f[3].trim().isEmpty())continue;
   byDish.computeIfAbsent(dish,k->new ArrayList<>()).add(amount(f[1],f[2],f[3]));
  }
  Map<String,BigDecimal> stocks=new HashMap<>();for(String row:pantry.split("\n")){
   if(row.trim().isEmpty())continue;String[] f=row.split("\\|",-1);if(f.length!=3)throw new IllegalArgumentException("Despensa: ingrediente | cantidad | unidad.");
   Amount a=amount(f[0],f[1],f[2]);stocks.merge(a.key(),a.quantity,BigDecimal::add);
  }
  Map<String,Amount> need=new LinkedHashMap<>();List<String> unknown=new ArrayList<>();
  for(Map.Entry<String,Integer> e:counts.entrySet()){
   List<Amount> recipe=byDish.get(e.getKey());if(recipe==null||recipe.isEmpty()){unknown.add(labels.get(e.getKey())+" (cantidades sin confirmar)");continue;}
   for(Amount a:recipe){Amount old=need.get(a.key());BigDecimal q=a.quantity.multiply(BigDecimal.valueOf(e.getValue()));if(old!=null)q=q.add(old.quantity);need.put(a.key(),new Amount(a.label,a.unit,q));}
  }
  List<String> out=new ArrayList<>();
  for(Amount a:need.values()){
   BigDecimal q=a.quantity.subtract(stocks.getOrDefault(a.key(),BigDecimal.ZERO)).max(BigDecimal.ZERO);
   out.add(a.label+": "+q.stripTrailingZeros().toPlainString()+" "+a.unit+" (compra estimada; total "+a.quantity.stripTrailingZeros().toPlainString()+")");
  }
  out.addAll(unknown);return out;
 }
}
