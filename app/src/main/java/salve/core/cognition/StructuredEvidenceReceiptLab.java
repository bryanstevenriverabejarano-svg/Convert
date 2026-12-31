package salve.core.cognition;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.LongSupplier;

/** Isolated tool-to-evidence bridge. A controller-produced typed field can be
 * referenced exactly, but the original receipt's provenance still determines
 * what it means. This does not certify external truth or trust arbitrary model text.
 * Caller must provide authenticated live source snapshots, not model-created receipts. */
public final class StructuredEvidenceReceiptLab {
 public enum Origin { OWNER_DECLARED,DOCUMENT_FIELD,OBSERVED_TOOL,ASSISTANT_TEXT,UNKNOWN }
 public enum Kind { OBSERVATION,PLAN,FICTION,ATTRIBUTION,UNKNOWN }
 public static final class Field {
  public final String entity,property,value;
  public Field(String entity,String property,String value){if(!valid(entity,128)||!valid(property,128)||!valid(value,1024))throw new IllegalArgumentException("field");
    this.entity=entity;this.property=property;this.value=value;}
  String key(){return entity.length()+":"+entity+property;}
 }
 public static final class Snapshot {
  public final String source;public final long revision,scope,at;
  public final Origin origin;public final Kind kind;public final boolean controllerVerified,complete;
  private final List<Field> fields;private final byte[] digest;
  public Snapshot(String source,long revision,long scope,long at,Origin origin,Kind kind,boolean controllerVerified,boolean complete,List<Field> fields){
   if(!valid(source,128)||revision<0||scope<=0||at<0||origin==null||kind==null||fields==null||fields.size()>128||fields.isEmpty())throw new IllegalArgumentException("snapshot");
   this.source=source;this.revision=revision;this.scope=scope;this.at=at;this.origin=origin;this.kind=kind;this.controllerVerified=controllerVerified;this.complete=complete;
   List<Field> copy=new ArrayList<>(fields);Set<String> seen=new HashSet<>();
   for(Field f:copy)if(f==null||!seen.add(f.key()))throw new IllegalArgumentException("duplicate field");
   copy.sort(Comparator.comparing(Field::key));this.fields=Collections.unmodifiableList(copy);digest=hash(this);
  }
  public byte[] digest(){return digest.clone();}
 }
 public static final class Proposal {
  public final String source,entity,property,value;public final long revision;
  private final byte[] sourceDigest;
  public Proposal(String source,long revision,byte[] sourceDigest,String entity,String property,String value){
   if(!valid(source,128)||revision<0||sourceDigest==null||sourceDigest.length!=32||!valid(entity,128)||!valid(property,128)||!valid(value,1024))throw new IllegalArgumentException("proposal");
   this.source=source;this.revision=revision;this.sourceDigest=sourceDigest.clone();this.entity=entity;this.property=property;this.value=value;
  }
 }
 public static final class AnchoredField {
  public final String source,entity,property,value;public final long revision,at,scope;
  public final Origin origin;public final Kind kind;
  public final boolean exactStructuredField=true,objectiveFactVerified=false;
  private AnchoredField(Snapshot s,Field f){source=s.source;entity=f.entity;property=f.property;value=f.value;revision=s.revision;at=s.at;scope=s.scope;origin=s.origin;kind=s.kind;}
 }
 private static boolean valid(String s,int max){return s!=null&&!s.isEmpty()&&s.length()<=max;}
 private static void add(MessageDigest h,String s){byte[] b=s.getBytes(StandardCharsets.UTF_8);h.update(ByteBuffer.allocate(4).putInt(b.length).array());h.update(b);}
 private static byte[] hash(Snapshot s){
  try{MessageDigest h=MessageDigest.getInstance("SHA-256");add(h,s.source);h.update(ByteBuffer.allocate(24).putLong(s.revision).putLong(s.scope).putLong(s.at).array());add(h,s.origin.name());add(h,s.kind.name());h.update((byte)(s.controllerVerified?1:0));h.update((byte)(s.complete?1:0));
   for(Field f:s.fields){add(h,f.entity);add(h,f.property);add(h,f.value);}return h.digest();
  }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public static Optional<AnchoredField> validate(List<Snapshot> live,Proposal p,LongSupplier session){
  if(live==null||live.size()>64||p==null||session==null)return Optional.empty();
  try{
   long stamp=session.getAsLong();if(stamp<=0)return Optional.empty();
   Set<String> seen=new HashSet<>();Snapshot selected=null;
   for(Snapshot s:live){if(s==null||!seen.add(s.source))return Optional.empty();if(s.source.equals(p.source))selected=s;}
   if(selected==null||selected.scope!=stamp||selected.revision!=p.revision||!selected.controllerVerified||!selected.complete||
    selected.origin==Origin.ASSISTANT_TEXT||selected.origin==Origin.UNKNOWN||selected.kind==Kind.UNKNOWN||
    !MessageDigest.isEqual(selected.digest,p.sourceDigest)||!MessageDigest.isEqual(hash(selected),selected.digest))return Optional.empty();
   Field match=null;for(Field f:selected.fields)if(f.entity.equals(p.entity)&&f.property.equals(p.property)&&f.value.equals(p.value)){match=f;break;}
   if(match==null||session.getAsLong()!=stamp)return Optional.empty();
   return Optional.of(new AnchoredField(selected,match));
  }catch(RuntimeException revoked){return Optional.empty();}
 }
 private StructuredEvidenceReceiptLab(){}
}
