package salve.core.cognition;

import java.util.*;
import java.util.function.LongSupplier;

/** Experimental bridge from model-proposed structured facts to bounded original-memory spans.
 * A successful anchor proves only that the quoted UTF-16 ranges exist in the authorized source,
 * not that those ranges entail the extracted claim. No source text is logged or stored here. */
public final class ClaimSpanAnchor {
 public enum Origin { OWNER_DECLARED, DOCUMENT, OBSERVED, ASSISTANT_TEXT, FICTION, UNKNOWN }
 public static final class Record {
  public final long id,timestamp,revision,scopeStamp;public final Origin origin;private final String text;
  public Record(long id,long time,long revision,long stamp,Origin origin,String text){
   if(id<=0||time<0||revision<0||stamp<=0||origin==null||text==null||text.isEmpty()||text.length()>32768)throw new IllegalArgumentException();
   this.id=id;this.timestamp=time;this.revision=revision;this.scopeStamp=stamp;this.origin=origin;this.text=text;
  }
 }
 public static final class Span {
  public final int start,end;private final String quote;
  public Span(int start,int end,String quote){
   if(start<0||end<=start||quote==null||quote.isEmpty()||quote.length()>512)throw new IllegalArgumentException();
   this.start=start;this.end=end;this.quote=quote;
  }
 }
 public static final class Proposal {
  public final long recordId,revision;public final Span subject,predicate,value,correction;
  public Proposal(long id,long revision,Span subject,Span predicate,Span value,Span correction){
   if(id<=0||revision<0||subject==null||predicate==null||value==null)throw new IllegalArgumentException();
   this.recordId=id;this.revision=revision;this.subject=subject;this.predicate=predicate;this.value=value;this.correction=correction;
  }
 }
 public static final class Anchored {
  public final long recordId,revision,timestamp;public final Origin origin;public final Span subject,predicate,value,correction;
  public final boolean semanticVerified=false; // Requires an independent semantic check; never infer from substring alone.
  private Anchored(Record r,Proposal p){recordId=r.id;revision=r.revision;timestamp=r.timestamp;origin=r.origin;subject=p.subject;predicate=p.predicate;value=p.value;correction=p.correction;}
 }
 private static boolean boundary(String text,int i){return i>=0&&i<=text.length()&&(i==0||i==text.length()||!Character.isLowSurrogate(text.charAt(i)));}
 private static boolean exact(String text,Span s){
  return s!=null&&s.end<=text.length()&&boundary(text,s.start)&&boundary(text,s.end)&&s.end-s.start==s.quote.length()&&text.regionMatches(s.start,s.quote,0,s.quote.length());
 }
 private static boolean overlaps(Span a,Span b){return a.start<b.end&&b.start<a.end;}
 public static Optional<Anchored> anchor(List<Record> offered,Proposal proposal,LongSupplier currentScope){
  if(offered==null||proposal==null||currentScope==null||offered.size()>64)return Optional.empty();
  try{
   long stamp=currentScope.getAsLong();if(stamp<=0)return Optional.empty();
   Record selected=null;Set<Long> ids=new HashSet<>();
   for(Record r:offered){
    if(r==null||!ids.add(r.id))return Optional.empty();
    if(r.id==proposal.recordId)selected=r;
   }
   if(selected==null||selected.scopeStamp!=stamp||selected.revision!=proposal.revision)return Optional.empty();
   if(!exact(selected.text,proposal.subject)||!exact(selected.text,proposal.predicate)||!exact(selected.text,proposal.value))return Optional.empty();
   if(overlaps(proposal.subject,proposal.predicate)||overlaps(proposal.subject,proposal.value)||overlaps(proposal.predicate,proposal.value))return Optional.empty();
   if(proposal.correction!=null&&!exact(selected.text,proposal.correction))return Optional.empty();
   if(currentScope.getAsLong()!=stamp)return Optional.empty();
   return Optional.of(new Anchored(selected,proposal));
  }catch(RuntimeException revoked){return Optional.empty();}
 }
 private ClaimSpanAnchor(){}
}
