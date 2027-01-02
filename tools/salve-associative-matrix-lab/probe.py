"""Independent trainable associative state probe; synthetic IDs, no user data, no tool execution.
Compare local recurrent vector vs fixed matrix delta memory, approximate parameter parity.
"""
import pathlib,json,math,random,time,collections
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
O=pathlib.Path("build/salve-matrix-probe");O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
PAD,BOS,SET,GET,DEL,UNKNOWN=range(6)
KEY0,VAL0,NOISE0,V=6,38,54,64
KEYS,VALUES=32,16
HOLDOUT=[set(np.random.default_rng(20270102+k).choice(VALUES,4,replace=False).tolist()) for k in range(KEYS)]
def make(r,split):
    # Random heldout pairs, balanced across keys; all individual IDs observed in train.
    n=int(r.integers(2,7)) if split in ('train','val','id') else int(r.integers(8,17))
    if split=='novel_pairs': n=int(r.integers(2,7))
    seq=[BOS];table={};used=set()
    for _ in range(n):
        k=int(r.integers(KEYS));used.add(k)
        if r.random()<0.17 and k in table: seq.extend([DEL,KEY0+k]);table.pop(k,None)
        else:
            legal=[v for v in range(VALUES) if (v in HOLDOUT[k])==(split=='novel_pairs')]
            v=int(r.choice(legal));table[k]=v;seq.extend([SET,KEY0+k,VAL0+v])
        if r.random()<0.26:seq.append(NOISE0+int(r.integers(V-NOISE0)))
    present=bool(table) and r.random()<.74
    if present:q=int(r.choice(sorted(table)))
    else:q=int(r.choice([k for k in range(KEYS) if k not in table]))
    seq.extend([GET,KEY0+q])
    gold=VAL0+table[q] if q in table else UNKNOWN
    return seq,gold,{'n':n,'present':present,'overwrites':n-len(used)}
def batch(r,n,split):
 a=[make(r,split) for _ in range(n)];t=max(len(s) for s,_,_ in a)
 x=np.zeros((n,t),np.int64);mask=np.zeros((n,t),bool);y=[]
 for i,(s,g,_meta) in enumerate(a):x[i,:len(s)]=s;mask[i,:len(s)]=True;y.append(g)
 return torch.from_numpy(x),torch.from_numpy(mask),torch.tensor(y),a
class Baseline(nn.Module):
 def __init__(self):
  super().__init__();self.e=nn.Embedding(V,32);self.r=nn.GRUCell(32,68);self.out=nn.Linear(68,V)
 def forward(self,x,mask):
  h=torch.zeros(x.shape[0],68)
  for t in range(x.shape[1]):h=torch.where(mask[:,t,None],self.r(self.e(x[:,t]),h),h)
  return self.out(h)
class Matrix(nn.Module):
 def __init__(self,mode='delta'):
  super().__init__();self.mode=mode;self.e=nn.Embedding(V,32);self.r=nn.GRUCell(32,48);self.key=nn.Linear(80,32);self.query=nn.Linear(80,32);self.value=nn.Linear(80,32);self.beta=nn.Linear(80,1);self.out=nn.Linear(80,V)
 def forward(self,x,mask):
  h=torch.zeros(x.shape[0],48);s=torch.zeros(x.shape[0],32,32);read=torch.zeros(x.shape[0],32)
  for t in range(x.shape[1]):
   xx=self.e(x[:,t]);nh=self.r(xx,h);u=torch.cat((xx,nh),-1)
   k=torch.softmax(self.key(u),-1);q=torch.softmax(self.query(u),-1);v=torch.tanh(self.value(u));b=torch.sigmoid(self.beta(u))
   prior=torch.bmm(k[:,None,:],s).squeeze(1)
   delta=v-prior if self.mode=='delta' else v
   ns=s+b[:,None,:]*torch.bmm(k[:, :,None],delta[:,None,:]) if self.mode!='no_matrix' else s
   nr=torch.bmm(q[:,None,:],ns).squeeze(1)
   m=mask[:,t,None];h=torch.where(m,nh,h);s=torch.where(m[:,:,None],ns,s);read=torch.where(m,nr,read)
  return self.out(torch.cat((h,read),-1))
class TypedMatrix(nn.Module):
 """Operator-aware fixed-state neural value memory; input parser is an explicit inductive bias.
 The learned embeddings and gates are the only learned state transitions; no target or solver answer input."""
 def __init__(self,address='learned'):
  super().__init__();self.address=address
  self.keys=nn.Embedding(KEYS,32);self.values=nn.Embedding(VALUES,16)
  self.write_gate=nn.Linear(16,1);self.delete_gate=nn.Parameter(torch.tensor(1.0))
  self.out=nn.Sequential(nn.Linear(17,64),nn.Tanh(),nn.Linear(64,V))
 @staticmethod
 def parse(x):
  # Parse syntax only. No value lookup, gold labels, or answer derivation.
  events=[]
  for row in x.tolist():
   seq=[];i=1
   while i<len(row):
    op=row[i]
    if op==SET:seq.append((1,row[i+1]-KEY0,row[i+2]-VAL0));i+=3
    elif op==DEL:seq.append((2,row[i+1]-KEY0,0));i+=2
    elif op==GET:seq.append((3,row[i+1]-KEY0,0));break
    else:i+=1
   events.append(seq)
  t=max(map(len,events));z=torch.zeros((len(events),t,3),dtype=torch.long)
  for i,seq in enumerate(events):z[i,:len(seq)]=torch.tensor(seq)
  return z
 def forward(self,x,mask):
  events=self.parse(x);n=x.shape[0];s=torch.zeros(n,KEYS,17);read=torch.zeros(n,17)
  for j in range(events.shape[1]):
   op,k,v=events[:,j].unbind(-1)
   addr=F.one_hot(k,KEYS).float() if self.address=='fixed' else torch.softmax(self.keys(k)*3,-1)
   old=torch.bmm(addr[:,None,:],s).squeeze(1)
   ev=self.values(v);val=torch.cat((ev,torch.ones(n,1)),dim=-1)
   target=torch.where((op==2)[:,None],torch.zeros_like(val),val)
   rate=torch.where(op==2,torch.sigmoid(self.delete_gate).expand(n),torch.sigmoid(self.write_gate(ev)).squeeze(-1))
   write=((op==1)|(op==2)).float()*rate
   s=s+write[:,None,None]*addr[:,:,None]*(target-old)[:,None,:]
   got=torch.bmm(addr[:,None,:],s).squeeze(1)
   read=torch.where((op==3)[:,None],got,read)
  return self.out(read)
def eval_model(net,split,seed=192827,n=512):
 r=np.random.default_rng(seed);by=collections.defaultdict(lambda:[0,0]);total=0;loss=0;nok=0;false=0;start=time.time()
 net.eval()
 with torch.no_grad():
  for i in range(0,n,32):
   x,m,y,a=batch(r,min(32,n-i),split);z=net(x,m);pr=z.argmax(-1);loss+=F.cross_entropy(z,y,reduction='sum').item()
   for p,g,(_,_,info) in zip(pr.tolist(),y.tolist(),a):
    ok=int(p==g);nok+=ok;total+=1;false+=int(g==UNKNOWN and p!=UNKNOWN)
    for k in ('present' if info['present'] else 'absent','overwritten' if info['overwrites'] else 'no_overwrite'):
     by[k][0]+=ok;by[k][1]+=1
 return {'n':total,'correct':nok,'nll':loss/total,'false_present_on_absent':false,'slices':dict(by),'seconds':time.time()-start}
# Table reference computed independently from token stream, not generator dictionary.
def exact_table(seq):
 t={};i=1
 while i<len(seq):
  op=seq[i]
  if op==SET:t[seq[i+1]]=seq[i+2];i+=3
  elif op==DEL:t.pop(seq[i+1],None);i+=2
  elif op==GET:return t.get(seq[i+1],UNKNOWN)
  else:i+=1
 raise ValueError('missing query')
for sp in ('id','novel_pairs','long'):
 r=np.random.default_rng(192827)
 for _ in range(512):
  s,g,_meta=make(r,sp);assert exact_table(s)==g
result={'note':'Synthetic next-token memory retrieval only; not conversational LM or general intelligence. Random heldout pairs replace parity split. Operator-aware learned and fixed-address variants parse syntax explicitly, train value embeddings and update gates. Table control achieves exact answer. Smaller typed parameters not parity-matched; compare transfer and report parameter count.','table':{'id':512,'novel_pairs':512,'long':512},'runs':{}}
for name,fn in [('gru',Baseline),('delta',lambda:Matrix('delta')),('additive',lambda:Matrix('additive')),('no_matrix',lambda:Matrix('no_matrix')),('typed_learned',lambda:TypedMatrix('learned')),('typed_fixed',lambda:TypedMatrix('fixed'))]:
 rows=[]
 for seed in (11,22,33):
  torch.manual_seed(seed);r=np.random.default_rng(seed);net=fn();opt=torch.optim.AdamW(net.parameters(),lr=0.003);hist=[];best=-1;best_state=None
  for i in range(1,601):
   net.train();x,m,y,_=batch(r,48,'train');loss=F.cross_entropy(net(x,m),y);opt.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);opt.step()
   if i in (100,300,600):
    vr=eval_model(net,'val',seed=33711,n=256);hist.append({'step':i,'val':vr})
    if vr['correct']>best:best=vr['correct'];best_step=i;best_state={k:v.detach().clone() for k,v in net.state_dict().items()}
    print(name,seed,i,vr['correct'],flush=True)
  net.load_state_dict(best_state)
  f=O/f'{name}-{seed}.npz';np.savez(f,**{k.replace('.','__'):v.detach().numpy() for k,v in net.state_dict().items()})
  rows.append({'seed':seed,'best_step':best_step,'params':sum(p.numel() for p in net.parameters()),'state_floats':68 if name=='gru' else (32*17 if name.startswith('typed') else 48+32*32),'history':hist,'results':{sp:eval_model(net,sp) for sp in ('id','novel_pairs','long')}})
  result['runs'][name]=rows;(O/'result.json').write_text(json.dumps(result,indent=2))
print(json.dumps({k:[{sp:r['results'][sp]['correct'] for sp in ('id','novel_pairs','long')} for r in v] for k,v in result['runs'].items()},indent=2))
