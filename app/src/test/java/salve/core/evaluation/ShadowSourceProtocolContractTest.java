package salve.core.evaluation;
import java.util.*;
import static salve.core.evaluation.ShadowSourceProtocol.*;
public class ShadowSourceProtocolContractTest {
 static final String A="a".repeat(64),B="b".repeat(64);
 int ok=0;
 static Watermark w(String e,long n,boolean r){return new Watermark(e,n,r);}
 static Change up(long s,long id,String fp){return new Change(s,id,Kind.UPSERT,fp);}
 static Change del(long s,long id){return new Change(s,id,Kind.DELETE,null);}
 void check(boolean value,String name){org.junit.Assert.assertTrue(name,value);System.out.println("PASS "+name);ok++;}
 @org.junit.Test public void orderedChangeAndPublicationProtocol(){
  Watermark e0=w("db-A",0,true),e1=w("db-A",1,true),e2=w("db-A",2,true),e3=w("db-A",3,true);
  Change a=up(1,7,A),b=up(2,7,B),d=del(3,7);
  Plan p=plan(e0,e3,List.of(a,b,d),false);
  check(p.status==Status.READY&&p.operations.size()==3&&p.target.sequence==3,"ordered upsert, edit and explicit deletion");
  check(plan(e0,e3,List.of(a),false).status==Status.MORE,"bounded page with checkpoint");
  check(plan(e1,e3,List.of(b,d),false).status==Status.READY,"resume next page");
  check(plan(e1,e3,List.of(d),false).status==Status.GAP,"missing mutation");
  check(plan(e1,e3,List.of(a,b,d),false).status==Status.GAP,"stale replay blocked");
  check(plan(e0,e3,List.of(b,a),false).operations.isEmpty(),"reordered mutations yield no operations");
  check(plan(e1,w("db-B",1,true),List.of(),false).status==Status.SOURCE_CHANGED,"restore/index epoch mismatch");
  check(plan(e2,e1,List.of(),false).status==Status.SOURCE_CHANGED,"source rollback");
  check(plan(e1,w("db-A",2,false),List.of(b),false).status==Status.RESTORING,"partial restore not deletion");
  check(plan(e1,e2,List.of(),false).status==Status.GAP,"empty incomplete feed");
  check(plan(e1,e2,List.of(b),true).status==Status.CANCELLED,"cancel no mutation");
  check(plan(e2,e2,List.of(),false).status==Status.READY,"idle no reindex");
  check(canReadCandidates(e2,e2,false,true,true),"current complete mirror");
  check(!canReadCandidates(e2,e3,false,true,true),"new change blocks stale candidate release");
  check(!canReadCandidates(e2,e2,true,true,true),"pending vector not publishable");
  check(!canReadCandidates(e2,e2,false,false,true),"integrity failure");
  check(!canReadCandidates(e2,e2,false,true,false),"authorization lost before release");
  check(matchesCurrent(b,b,e2,e2,true),"exact current source");
  check(!matchesCurrent(a,b,e2,e2,true),"same ID changed fingerprint/revision");
  check(!matchesCurrent(b,d,e2,e3,true),"deleted candidate");
  check(!matchesCurrent(b,b,e2,w("db-B",2,true),true),"same ID different restored database");
  check(plan(e0,e3,List.of(new Change(1,7,Kind.SUPERSEDED,null)),false).status==Status.MORE&&plan(e0,e3,List.of(new Change(1,7,Kind.SUPERSEDED,null)),false).operations.isEmpty(),"superseded receipt advances without indexing");
  check(plan(e0,e3,List.of(new Change(1,7,Kind.SUPERSEDED,null),new Change(2,7,Kind.SUPERSEDED,null),d),false).operations.size()==1,"explicit coalesced delete without stale resurrection");
  System.out.println(ok+"/"+ok+" protocol checks passed; simulated metadata only");
 }
}


