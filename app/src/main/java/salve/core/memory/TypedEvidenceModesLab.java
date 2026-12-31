package salve.core.memory;
import java.util.*;
import java.util.function.LongSupplier;

/** Isolated evidence-routing experiment. The corpus stays available; this only
 * selects source IDs and an explicit semantic qualifier for a particular ask.
 * Origin, kind, entity, source revision and span certification are trusted
 * upstream metadata, not inferred or asserted by this class. */
public final class TypedEvidenceModesLab {
 public enum Origin { OWNER_STATEMENT,DOCUMENT,OBSERVED,ASSISTANT_GENERATED,UNKNOWN }
 public enum Content { OBSERVATION,PLAN,FICTION,ATTRIBUTION,HYPOTHESIS,UNKNOWN }
 public enum Mode { CURRENT,HISTORICAL,FICTION_CONTENT,PLAN_CONTENT,ATTRIBUTED,BROWSE }
 public enum Status { SELECTED,CONFLICT,CLARIFY,INSUFFICIENT,BROWSE_ONLY }
 public enum Qualifier { REPORTED_CURRENT,REPORTED_HISTORICAL,WITHIN_FICTION,PROPOSED_ONLY,ATTRIBUTED_ONLY,NONE }
 public static final class Claim {
  public final String id,entity,alias,property,value,source,work,speaker,supersedes;
  public final Origin origin;public final Content content;
  public final long at,scope,revision;public final boolean anchored,currentRevision;
  public Claim(String id,String entity,String alias,String property,String value,String source,Origin origin,Content content,
               String work,String speaker,String supersedes,long at,long scope,long revision,boolean anchored,boolean currentRevision){
   if(!valid(id)||!valid(entity)||!valid(alias)||!valid(property)||!valid(value)||!valid(source)||
      origin==null||content==null||!optional(work)||!optional(speaker)||!optional(supersedes)||at<0||scope<=0||revision<0)
    throw new IllegalArgumentException("claim");
   this.id=id;this.entity=entity;this.alias=alias;this.property=property;this.value=value;this.source=source;
   this.origin=origin;this.content=content;this.work=work;this.speaker=speaker;this.supersedes=supersedes;
   this.at=at;this.scope=scope;this.revision=revision;this.anchored=anchored;this.currentRevision=currentRevision;
  }
 }
 public static final class Ask {
  public final String entity,alias,property,work,speaker;public final Mode mode;public final long asOf;public final boolean earliest;
  public Ask(String entity,String alias,String property,Mode mode,String work,String speaker,long asOf,boolean earliest){
   if(!optional(entity)||!valid(alias)||!valid(property)||mode==null||!optional(work)||!optional(speaker)||asOf< -1||
      (earliest&&mode!=Mode.HISTORICAL)||(earliest&&asOf>=0)||mode==Mode.CURRENT&&asOf>=0||mode==Mode.HISTORICAL&&!earliest&&asOf<0)
    throw new IllegalArgumentException("ask");
   this.entity=entity;this.alias=alias;this.property=property;this.mode=mode;this.work=work;this.speaker=speaker;this.asOf=asOf;this.earliest=earliest;
  }
 }
 public static final class Decision {
  public final Status status;public final Qualifier qualifier;public final List<String> ids;
  public final boolean objectiveFactVerified=false;
  Decision(Status status,Qualifier qualifier,Collection<String> ids){this.status=status;this.qualifier=qualifier;this.ids=Collections.unmodifiableList(new ArrayList<>(ids));}
 }
 private static boolean valid(String s){return s!=null&&!s.isEmpty()&&s.length()<=256;}
 private static boolean optional(String s){return s==null||valid(s);}
 private static boolean trusted(Claim c){return c.anchored&&c.currentRevision&&(c.origin==Origin.OWNER_STATEMENT||c.origin==Origin.DOCUMENT||c.origin==Origin.OBSERVED);}
 private static Decision no(Status s){return new Decision(s,Qualifier.NONE,Collections.emptyList());}
 private static boolean matchesMode(Claim c,Mode m){
  switch(m){
   case CURRENT:case HISTORICAL:return c.content==Content.OBSERVATION;
   case FICTION_CONTENT:return c.content==Content.FICTION&&c.work!=null;
   case PLAN_CONTENT:return c.content==Content.PLAN;
   case ATTRIBUTED:return c.content==Content.ATTRIBUTION&&c.speaker!=null;
   default:return false;
  }
 }
 private static Qualifier qualifier(Mode m){
  switch(m){
   case CURRENT:return Qualifier.REPORTED_CURRENT;case HISTORICAL:return Qualifier.REPORTED_HISTORICAL;
   case FICTION_CONTENT:return Qualifier.WITHIN_FICTION;case PLAN_CONTENT:return Qualifier.PROPOSED_ONLY;
   case ATTRIBUTED:return Qualifier.ATTRIBUTED_ONLY;default:return Qualifier.NONE;
  }
 }
 public static Decision decide(List<Claim> records,Ask ask,LongSupplier session){
  if(records==null||records.size()>128||ask==null||session==null)return no(Status.INSUFFICIENT);
  try{
   long stamp=session.getAsLong();if(stamp<=0)return no(Status.INSUFFICIENT);
   Set<String> seen=new HashSet<>(),entities=new HashSet<>(),broadEntities=new HashSet<>(),works=new HashSet<>(),speakers=new HashSet<>();
   List<Claim> candidates=new ArrayList<>(),broad=new ArrayList<>();
   for(Claim c:records){
    if(c==null||!seen.add(c.id))return no(Status.INSUFFICIENT);
    if(c.scope!=stamp||!c.alias.equals(ask.alias)||!c.property.equals(ask.property))continue;
    if(ask.entity!=null&&!ask.entity.equals(c.entity))continue;
    if(ask.asOf>=0&&(c.at<=0||c.at>ask.asOf))continue;
    broad.add(c);if(c.currentRevision)broadEntities.add(c.entity);
    if(!trusted(c)||!matchesMode(c,ask.mode))continue;
    if(ask.work!=null&&!ask.work.equals(c.work)||ask.speaker!=null&&!ask.speaker.equals(c.speaker))continue;
    candidates.add(c);entities.add(c.entity);if(c.work!=null)works.add(c.work);if(c.speaker!=null)speakers.add(c.speaker);
   }
   if(session.getAsLong()!=stamp)return no(Status.INSUFFICIENT);
   // Broad recall remains accessible; no confident factual qualifier accompanies it.
   if(ask.mode==Mode.BROWSE){
    List<String> ids=new ArrayList<>();for(Claim c:broad)ids.add(c.id);return new Decision(Status.BROWSE_ONLY,Qualifier.NONE,ids);
   }
   if(ask.entity==null&&ask.work==null&&ask.speaker==null&&broadEntities.size()>1||entities.size()>1||ask.mode==Mode.FICTION_CONTENT&&works.size()>1||ask.mode==Mode.ATTRIBUTED&&speakers.size()>1)return no(Status.CLARIFY);
   if(candidates.isEmpty())return no(Status.INSUFFICIENT);
   Map<String,Claim> byId=new HashMap<>();for(Claim c:candidates)byId.put(c.id,c);
   Set<String> superseded=new HashSet<>();
   if(!ask.earliest){
    for(Claim c:candidates){
     Claim old=byId.get(c.supersedes);
     if(old!=null&&c.at>old.at&&old.at>0&&c.source.equals(old.source)&&c.origin==old.origin&&c.content==old.content&&c.entity.equals(old.entity)&&c.property.equals(old.property)&&Objects.equals(c.work,old.work)&&Objects.equals(c.speaker,old.speaker))
      superseded.add(old.id);
    }
   }
   long first=Long.MAX_VALUE;
   if(ask.earliest){for(Claim c:candidates){if(c.at<=0)return no(Status.INSUFFICIENT);first=Math.min(first,c.at);}if(first==Long.MAX_VALUE)return no(Status.INSUFFICIENT);}
   Map<String,Claim> distinct=new TreeMap<>();
   for(Claim c:candidates){
    if(superseded.contains(c.id)||ask.earliest&&c.at!=first)continue;
    Claim prior=distinct.get(c.value);if(prior==null||c.at>prior.at||c.at==prior.at&&c.id.compareTo(prior.id)>0)distinct.put(c.value,c);
   }
   if(session.getAsLong()!=stamp||distinct.isEmpty())return no(Status.INSUFFICIENT);
   List<String> ids=new ArrayList<>();for(Claim c:distinct.values())ids.add(c.id);Collections.sort(ids);
   return new Decision(ids.size()==1?Status.SELECTED:Status.CONFLICT,qualifier(ask.mode),ids);
  }catch(RuntimeException revoked){return no(Status.INSUFFICIENT);}
 }
 private TypedEvidenceModesLab(){}
}
