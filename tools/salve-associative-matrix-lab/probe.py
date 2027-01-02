"""Natural-language-to-typed-memory bridge: synthetic text; no user data, no actual tool execution.
Compare lexical first-slot baseline, learned op+pointer encoder, oracle typed parser.
All tokens for names/values are anonymized by a registry; this is not an open-world parser.
"""
import pathlib,json,math,random,re,collections,time
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
O=pathlib.Path("build/salve-matrix-probe");O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
OPS=['SET','GET','DEL','ABSTAIN'];KIND={x:i for i,x in enumerate(OPS)}
# Target k and v; distractors d and w. Never derive labels from model output.
T={
 'train':{
 'SET':["guarda {k} con valor {v}","{k} ahora tiene {v} y {d} conserva {w}","en lugar de {w} asigna {v} a {k}","respecto a {d} no cambies nada , actualiza {k} a {v}","store {v} for {k}","{d} keeps {w} but update {k} to {v}","replace {w} with {v} for {k}","for {k} record {v} not {w}"],
 'GET':["cual es el valor de {k}","{d} tiene {w} ; consulta {k}","dime el dato de {k} no el de {d}","lee {k} aunque {d} diga {w}","what is the value of {k}","{d} has {w} ; retrieve {k}","read {k} instead of {d}","tell me the stored value of {k}"],
 'DEL':["borra el dato de {k}","{d} conserva {w} ; elimina {k}","quita solo {k} no {d}","olvida {k} sin tocar {d}","delete the value of {k}","{d} keeps {w} ; remove {k}","erase only {k} not {d}","clear the entry for {k}"],
 'ABSTAIN':["no guardes {v} para {k}","no borres {k}","quizas {k} o {d} tenga {v}","{k} tiene datos contradictorios {v} y {w}","do not update {k} to {v}","do not delete {k}","maybe {k} or {d} has {v}","which of {k} or {d} has {v}"]
 },
 'valid':{
 'SET':["{d} sigue con {w} , registra {k} con {v}","anota {v} para {k}","{k} debe quedar como {v}","put {v} into {k}","for {k} replace with {v}","keep {d} unchanged and assign {v} to {k}"],
 'GET':["sin actualizar {d} , dime {k}","recupera el dato actual de {k}","consulta el valor registrado en {k}","look up {k}","retrieve the current value for {k}","leave {d} alone and tell me {k}"],
 'DEL':["retira el registro de {k}","elimina {k} , no toques {d}","haz que {k} quede vacio","remove the stored value for {k}","clear {k} but keep {d}","forget the value attached to {k}"],
 'ABSTAIN':["no se si {k} es {v} o {w}","no debes borrar {k}","no puedo elegir entre {k} y {d}","do not store {v} for {k}","it may be {k} or {d} assigned to {v}","unclear whether {k} has {v} or {w}"]
 },
 'test':{
 'SET':["aunque {d} figure con {w} , deja constancia de {v} en {k}","el nuevo dato de {k} pasa a ser {v}","sustituye el valor anterior de {k} por {v}","as for {d} keep {w} ; set {k} equal to {v}","the latest value for {k} should be {v}","log {v} under {k} rather than {d}"],
 'GET':["me interesa saber que consta para {k}","que informacion figura ahora en {k} , no en {d}","identifica el valor vigente de {k}","what is currently recorded under {k}","tell me the latest entry for {k} rather than {d}","find the value associated with {k}"],
 'DEL':["descarta de la memoria el dato de {k}","deja sin valor a {k} , conserva {d}","retira la informacion registrada bajo {k}","discard the stored information for {k}","leave {k} without a value and keep {d}","take the entry for {k} out of the record"],
 'ABSTAIN':["evita modificar {k} con {v}","seria una mala idea borrar {k}","hay versiones incompatibles para {k} : {v} o {w}","refrain from changing {k} to {v}","it is unclear whether {k} or {d} should get {v}","we have no evidence for assigning {v} to {k}"]
 },
 'challenge':{
 'SET':["en una nota vieja {d} tenia {w} ; para {k} el valor nuevo es {v}","no digas que {d} ha cambiado ; {k} debe actualizarse a {v}","an old report says {d} has {w} ; assign {v} to {k}","do not change {d} but set {k} to {v}"],
 'GET':["no borres {d} ni modifiques {k} ; solo dime el valor de {k}","{d} y {k} tienen datos ; quiero saber el de {k}","do not delete {d} ; only read the value of {k}","{d} and {k} both have entries ; what does {k} contain"],
 'DEL':["no elimines {d} ; quita el registro de {k}","el valor {w} de {d} no importa ; borra {k}","do not erase {d} ; remove {k}","the value {w} of {d} is irrelevant ; delete {k}"],
 'ABSTAIN':["la frase entre comillas dice borra {k} pero no es una orden","podria ser que {k} tenga {v} , no lo confirmo","the quote says delete {k} but it is not an instruction","perhaps {k} has {v} but do not record it"]
 }}
def words(s):return re.findall(r"[a-z0-9_]+|[^\s]",s.lower())
# All split-specific aliases are novel outside their split; parser sees candidate marker, not identity.
def aliases(split):
 tag={'train':'ta','valid':'va','test':'te','challenge':'ch','fresh':'fr'}[split]
 return [tag+'ent'+str(i) for i in range(32)],[tag+'val'+str(i) for i in range(16)]
def make(r,split,op=None,k=None,v=None,long=False):
 keys,vals=aliases(split);op=op or r.choice(OPS);k=r.randrange(32) if k is None else k;v=r.randrange(16) if v is None else v
 d=r.choice([j for j in range(32) if j!=k]);w=r.choice([j for j in range(16) if j!=v]);template=r.choice(T[split][op])
 text=template.format(k=keys[k],d=keys[d],v=vals[v],w=vals[w])
 if long:
  # Extra irrelevant observations in a separate context prefix. Grounder must use the final request.
  prefix="contexto anterior irrelevante " if " " in text else "context "
  text=f"{prefix}{keys[d]} {vals[w]} ; {text}"
 tokens=words(text);ids=[];kc=[];vc=[]
 for t in tokens:
  if t in keys:ids.append('<KEY>');kc.append(keys.index(t));vc.append(-1)
  elif t in vals:ids.append('<VAL>');vc.append(vals.index(t));kc.append(-1)
  else:ids.append(t);kc.append(-1);vc.append(-1)
 return {'text':text,'tokens':ids,'kc':kc,'vc':vc,'op':KIND[op],'key':k if op!='ABSTAIN' else -1,'val':v if op=='SET' else -1}
vocab={'<PAD>':0,'<UNK>':1,'<KEY>':2,'<VAL>':3}
for ss in ('train',):
 for templates in T[ss].values():
  for t in templates:
   for w in words(t):
    if w not in vocab:vocab[w]=len(vocab)
def batch(rows):
 B=len(rows);L=max(len(e['tokens']) for e in rows);x=torch.zeros(B,L,dtype=torch.long);mask=torch.zeros(B,L,dtype=torch.bool);km=torch.zeros_like(mask);vm=torch.zeros_like(mask);op=[];kt=[];vt=[]
 for i,e in enumerate(rows):
  n=len(e['tokens']);x[i,:n]=torch.tensor([vocab.get(w,1) for w in e['tokens']]);mask[i,:n]=True;km[i,:n]=torch.tensor([k>=0 for k in e['kc']]);vm[i,:n]=torch.tensor([v>=0 for v in e['vc']])
  op.append(e['op']);kt.append(e['kc'].index(e['key']) if e['key']>=0 else -100);vt.append(e['vc'].index(e['val']) if e['val']>=0 else -100)
  if not km[i].any():km[i,0]=True
  if not vm[i].any():vm[i,0]=True
 return x,mask,km,vm,torch.tensor(op),torch.tensor(kt),torch.tensor(vt)
class Grounder(nn.Module):
 def __init__(self):
  super().__init__();self.e=nn.Embedding(len(vocab),32,padding_idx=0);self.r=nn.GRU(32,32,bidirectional=True,batch_first=True);self.op=nn.Linear(64,4);self.key=nn.Linear(64,1);self.val=nn.Linear(64,1)
 def forward(self,x,m,km,vm):
  z,_=self.r(self.e(x));h=(z*m[:,:,None]).sum(1)/m.sum(1,keepdim=True);return self.op(h),self.key(z).squeeze(-1).masked_fill(~km,-1e4),self.val(z).squeeze(-1).masked_fill(~vm,-1e4)
def decode(net,rows):
 with torch.no_grad():
  x,m,km,vm,*_=batch(rows);o,k,v=net(x,m,km,vm);o=o.argmax(-1).tolist();k=k.argmax(-1).tolist();v=v.argmax(-1).tolist()
 return [(a,e['kc'][b] if a!=3 else -1,e['vc'][c] if a==0 else -1) for e,a,b,c in zip(rows,o,k,v)]
def decode_conf(net,rows):
 with torch.no_grad():
  x,m,km,vm,*_=batch(rows);o,k,v=net(x,m,km,vm)
  po,pk,pv=o.softmax(-1),k.softmax(-1),v.softmax(-1);oc,oi=po.max(-1);kc,ki=pk.max(-1);vc,vi=pv.max(-1)
  out=[]
  for j,e in enumerate(rows):
   a=int(oi[j]);b=int(ki[j]);c=int(vi[j]);pr=(a,e['kc'][b] if a!=3 else -1,e['vc'][c] if a==0 else -1)
   conf=float(oc[j])*(float(kc[j]) if a!=3 else 1.)*(float(vc[j]) if a==0 else 1.)
   unk=sum(t not in vocab for t in e['tokens'])/len(e['tokens']);out.append((pr,conf,unk))
  return out
def gate(raw,rows,threshold,max_unk,consensus=False):
 out=[]
 for (p,c,u),e in zip(raw,rows):
  if p[0] in (0,2) and (c<threshold or u>max_unk or (consensus and p!=lexical(e))):out.append((3,-1,-1))
  else:out.append(p)
 return out
def calibrate(raw,rows,consensus=False):
 candidates=[]
 for t in (0,.25,.5,.7,.8,.9,.95,.98,.995,1.01):
  for u in (0,.05,.1,.2,.3,.5,1.):
   p=gate(raw,rows,t,u,consensus);r=score(p,rows); writes=sum(x[0] in (0,2) for x in p)
   candidates.append((r['wrong_write_or_delete'], -r['exact'], -writes,t,u))
 # Select zero validation wrong mutation if possible, otherwise minimize errors; maximize exact.
 _,_,_,t,u=min(candidates)
 return t,u
def lexical(e):
 t=e['tokens'];s=set(t)
 if s&{'no','not','quizas','maybe','contradictorios','unclear','which'}:op=3
 elif s&{'guarda','actualiza','asigna','store','update','replace','record','anota','set','assign','put'}:op=0
 elif s&{'borra','elimina','quita','olvida','delete','remove','erase','clear','forget','discard'}:op=2
 elif s&{'cual','consulta','dime','lee','what','retrieve','read','tell','look','find'}:op=1
 else:op=3
 keys=[x for x in e['kc'] if x>=0];vals=[x for x in e['vc'] if x>=0]
 return op,keys[0] if keys and op!=3 else -1,vals[0] if vals and op==0 else -1
def oracle(e):return e['op'],e['key'],e['val']
def score(pr,rows):
 by=collections.defaultdict(lambda:[0,0]);n=0;bad=0;false=0;key=0;val=0
 for p,e in zip(pr,rows):
  g=oracle(e);ok=int(p==g);n+=ok;by[OPS[g[0]]][0]+=ok;by[OPS[g[0]]][1]+=1;bad+=int(p[0] in (0,2) and g[0] in (1,3));false+=int(p[0] in (0,2) and p!=g);key+=int(p[1]==g[1]);val+=int(p[2]==g[2])
 return {'n':len(rows),'exact':n,'by_op':dict(by),'wrong_write_or_delete':false,'false_mutation_on_read_abstain':bad,'key_matches':key,'value_matches':val}
def sets(split,n,seed):
 r=random.Random(seed);return [make(r,split,OPS[i%4],long=(split=='challenge' and i%3==0)) for i in range(n)]
hold={s:sets(s,512,8197) for s in ('valid','test','challenge')}
def episode(split,decoder,seed=48371,n=256):
 r=random.Random(seed);total=hit=exact_state=false_mut=0
 for _ in range(n):
  ks=r.sample(range(32),5);k=ks[0];v=r.randrange(16);w=(v+1)%16
  rows=[make(r,split,'SET',k,v),make(r,split,'SET',ks[1],r.randrange(16)),make(r,split,'ABSTAIN',k,w),make(r,split,'SET',k,w)]
  if r.random()<.5:rows.append(make(r,split,'DEL',k))
  rows.append(make(r,split,'GET',k))
  pr=decoder(rows);tables=[{},{}];answer=[None,None]
  for i,e in enumerate(rows):
   g=oracle(e)
   for j,(op,kk,vv) in enumerate((g,pr[i])):
    if op==0 and kk>=0 and vv>=0:tables[j][kk]=vv
    elif op==2 and kk>=0:tables[j].pop(kk,None)
    elif op==1 and kk>=0:answer[j]=tables[j].get(kk,-1)
   false_mut+=int(pr[i][0] in (0,2) and pr[i]!=g)
  hit+=int(answer[0]==answer[1]);exact_state+=int(tables[0]==tables[1]);total+=1
 return {'n':total,'answer_correct':hit,'same_state':exact_state,'false_mutations':false_mut}
report={'note':'Synthetic registry-aware utterance grounding only; hardcoded labels from templates, held-out aliases and wording. No tools or data access. Oracle typed parser is upper bound.','vocab':len(vocab),'controls':{},'runs':{}}
for name,fn in [('lexical',lambda rows:[lexical(e) for e in rows]),('oracle',lambda rows:[oracle(e) for e in rows])]:
 report['controls'][name]={sp:score(fn(rows),rows) for sp,rows in hold.items()};report['controls'][name]['episodes']={sp:episode(sp,fn) for sp in ('test','challenge')}
# New independent challenge forms, defined before training and never used for threshold selection.
T['fresh']={
 'SET':["el dato de {k} debe pasar de {w} a {v} , deja intacto {d}","incorpora {v} como registro vigente para {k}","update the entry for {k} from {w} to {v}","enter {v} under {k} without changing {d}"],
 'GET':["sin editar el registro , que dato corresponde a {k}","quiero leer la ficha de {k} en vez de {d}","which value is stored against {k}","without making any changes tell me about {k}"],
 'DEL':["deja la ficha de {k} sin dato , conserva la de {d}","el registro de {k} debe quedar vacio","clear out the entry for {k} alone","remove the recorded information about {k}"],
 'ABSTAIN':["si alguien dijera borra {k} eso no seria una instruccion mia","no es cierto que {k} deba tener {v}","the note says set {k} to {v} but that is only a quotation","possibly {k} is {v} or {w} ; no update yet"]
}
hold['fresh']=sets('fresh',512,992881)
for name,fn in [('lexical',lambda rows:[lexical(e) for e in rows]),('oracle',lambda rows:[oracle(e) for e in rows])]:
 report['controls'][name]['fresh']=score(fn(hold['fresh']),hold['fresh']);report['controls'][name]['episodes']['fresh']=episode('fresh',fn)
for seed in (11,22,33):
 torch.manual_seed(seed);r=random.Random(seed);net=Grounder();optimizer=torch.optim.AdamW(net.parameters(),lr=.003);best=-1;best_state=None;hist=[]
 for step in range(1,1001):
  net.train();rows=[make(r,'train',OPS[j%4]) for j in range(64)];x,m,km,vm,op,kt,vt=batch(rows);a,b,c=net(x,m,km,vm);loss=F.cross_entropy(a,op)+F.cross_entropy(b,kt,ignore_index=-100)+F.cross_entropy(c,vt,ignore_index=-100);optimizer.zero_grad();loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);optimizer.step()
  if step in (100,300,600,1000):
   net.eval();v=score(decode(net,hold['valid']),hold['valid']);hist.append({'step':step,'loss':float(loss),'val':v});merit=v['exact']-2*v['wrong_write_or_delete']
   if merit>best:best=merit;best_step=step;best_state={k:x.detach().clone() for k,x in net.state_dict().items()}
   print(seed,step,v['exact'],v['wrong_write_or_delete'],flush=True)
 net.load_state_dict(best_state);net.eval();np.savez(O/f'grounder-{seed}.npz',**{k.replace('.','__'):x.detach().numpy() for k,x in net.state_dict().items()})
 raw={sp:decode_conf(net,rows) for sp,rows in hold.items()};gated={}
 for method in ('confidence','consensus'):
  con=method=='consensus';t,u=calibrate(raw['valid'],hold['valid'],con)
  gated[method]={'threshold':t,'max_unknown':u,'metrics':{sp:score(gate(raw[sp],rows,t,u,con),rows) for sp,rows in hold.items()},'episodes':{sp:episode(sp,lambda rows:gate(decode_conf(net,rows),rows,t,u,con)) for sp in ('test','challenge','fresh')}}
 report['runs'][str(seed)]={'gated':gated,'params':sum(p.numel() for p in net.parameters()),'best_step':best_step,'history':hist,'metrics':{sp:score(decode(net,rows),rows) for sp,rows in hold.items()},'episodes':{sp:episode(sp,lambda rows:decode(net,rows)) for sp in ('test','challenge')}}
 (O/'result.json').write_text(json.dumps(report,indent=2))
print(json.dumps({k:{'metrics':v['metrics'],'episodes':v['episodes'],'gated':v['gated']} for k,v in report['runs'].items()},indent=2))
