package salve.core.memory;
import java.util.*;
import java.util.function.LongSupplier;

/** Experimental read-time policy: all records remain intact. A decision only
 * selects/qualifies evidence for one factual question, not objective truth.
 * Structured claims and semantic certification must be supplied by a trusted
 * upstream verifier; a lexical match or model-proposed span is insufficient. */
public final class ReadTimeClaimPolicy {
 public enum Origin { OWNER_STATEMENT, DOCUMENT, OBSERVED, ASSISTANT_TEXT, FICTION, UNKNOWN }
 public enum Kind { ANSWER_WITH_SOURCE, QUALIFY_CONFLICT, CLARIFY_ALIAS, INSUFFICIENT_EVIDENCE }
 public static final class Claim {
  public final String id,entity,alias,property,value,sourceId,supersedes;
  public final long at,scopeStamp;public final Origin origin;public final boolean semanticallyAnchored;
  public Claim(String id,String entity,String alias,String property,String value,String sourceId,long at,Origin origin,String supersedes,long scopeStamp,boolean semanticallyAnchored){
   if(!valid(id)||!valid(entity)||!valid(alias)||!valid(property)||!valid(value)||!valid(sourceId)||at<0||origin==null||scopeStamp<=0||(supersedes!=null&&!valid(supersedes)))throw new IllegalArgumentException();
   this.id=id;this.entity=entity;this.alias=alias;this.property=property;this.value=value;this.sourceId=sourceId;this.at=at;this.origin=origin;this.supersedes=supersedes;this.scopeStamp=scopeStamp;this.semanticallyAnchored=semanticallyAnchored;
  }
 }
 public static final class Ask {
  public final String entity,alias,property;public final long asOf;
  /** asOf=-1 for current; date-specific claims with unknown time are not asserted. */
  public Ask(String entity,String alias,String property,long asOf){if(entity!=null&&!valid(entity)||!valid(alias)||!valid(property)||asOf< -1)throw new IllegalArgumentException();this.entity=entity;this.alias=alias;this.property=property;this.asOf=asOf;}
 }
 public static final class Decision {
  public final Kind kind;public final List<String> evidenceIds;public final boolean objectiveFactVerified=false;
  Decision(Kind kind,Collection<String> ids){this.kind=kind;this.evidenceIds=Collections.unmodifiableList(new ArrayList<>(ids));}
 }
 private static boolean valid(String s){return s!=null&&!s.isEmpty()&&s.length()<=256;}
 private static Decision insufficient(){return new Decision(Kind.INSUFFICIENT_EVIDENCE,Collections.emptyList());}
 private static boolean factual(Claim c){return c.semanticallyAnchored&&(c.origin==Origin.OWNER_STATEMENT||c.origin==Origin.DOCUMENT||c.origin==Origin.OBSERVED);}
 public static Decision decide(List<Claim> records,Ask ask,LongSupplier currentScope){
  if(records==null||records.size()>128||ask==null||currentScope==null)return insufficient();
  try{
   long stamp=currentScope.getAsLong();if(stamp<=0)return insufficient();
   List<Claim> hits=new ArrayList<>();Set<String> ids=new HashSet<>(),entities=new HashSet<>();
   for(Claim c:records){
    if(c==null||!ids.add(c.id))return insufficient();
    if(c.scopeStamp!=stamp||!c.alias.equals(ask.alias)||!c.property.equals(ask.property))continue;
    if(ask.entity!=null&&!c.entity.equals(ask.entity))continue;
    if(ask.asOf>=0&&(c.at<=0||c.at>ask.asOf))continue;
    hits.add(c);entities.add(c.entity);
   }
   if(currentScope.getAsLong()!=stamp)return insufficient();
   if(entities.size()>1)return new Decision(Kind.CLARIFY_ALIAS,Collections.emptyList());
   Map<String,Claim> trusted=new HashMap<>();
   for(Claim c:hits)if(factual(c))trusted.put(c.id,c);
   Set<String> superseded=new HashSet<>();
   for(Claim c:trusted.values()){
    Claim old=trusted.get(c.supersedes);
    if(old!=null&&c.at>old.at&&old.at>0&&c.sourceId.equals(old.sourceId)&&c.origin==old.origin&&c.entity.equals(old.entity)&&c.property.equals(old.property))
     superseded.add(old.id);
   }
   Map<String,Claim> distinct=new TreeMap<>();
   for(Claim c:trusted.values()){
    if(superseded.contains(c.id))continue;
    Claim prior=distinct.get(c.value);
    if(prior==null||c.at>prior.at||c.at==prior.at&&c.id.compareTo(prior.id)>0)distinct.put(c.value,c);
   }
   if(currentScope.getAsLong()!=stamp||distinct.isEmpty())return insufficient();
   List<String> evidence=new ArrayList<>();
   for(Claim c:distinct.values())evidence.add(c.id);
   Collections.sort(evidence);
   return new Decision(distinct.size()==1?Kind.ANSWER_WITH_SOURCE:Kind.QUALIFY_CONFLICT,evidence);
  }catch(RuntimeException revoked){return insufficient();}
 }
 private ReadTimeClaimPolicy(){}
}
