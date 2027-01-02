"""Fine tune a selected public-corpus BPE recurrent checkpoint, offline synthetic tasks only.
No real actions. Compare replay vs no replay, choose by validation, never test.
"""
import pathlib,json,hashlib,time,math,random,collections,copy
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
from tokenizers import Tokenizer
R=pathlib.Path(__file__).parent
PRE=pathlib.Path('build/pretrained')
O=pathlib.Path('build/salve-instruction-result');O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
source=json.loads((PRE/'train_report.json').read_text())
candidates=[(sum(v['bits_per_byte'] for v in x['val'].values())/2,k,x) for k,x in source['models'].items() if x['kind']=='bpe']
best,name,desc=min(candidates)
h,l,V=desc['h'],desc['layers'],desc['vocab']
tokenizer=Tokenizer.from_file(str(PRE/'salve_bpe_1024.json'))
assert tokenizer.get_vocab_size()==V
assert hashlib.sha256((PRE/f'{name}.npz').read_bytes()).hexdigest()==desc['weight_sha256']
class Model(nn.Module):
 def __init__(self):
  super().__init__();self.emb=nn.Embedding(V,128);self.rnn=nn.GRU(128,h,l,batch_first=True);self.out=nn.Linear(h,V)
 def forward(self,x,h=None):
  y,h=self.rnn(self.emb(x),h);return self.out(y),h
with np.load(PRE/f'{name}.npz',allow_pickle=False) as f:state={k.replace('__','.'):torch.from_numpy(f[k].copy()) for k in f.files}
def new_model():
 net=Model();net.load_state_dict(state);return net
def encode(text):return tokenizer.encode(text).ids
def prompt(e):return ('Usuario: ' if e['language']=='es' else 'User: ')+e['prompt']+'\nSalve: '
def pair(e):return encode(prompt(e)),encode(e['answer']+'\n')
def normalize(text):return text.strip().lower().split('\n')[0].strip()
fixture={}
for sp in ('train','val','test'):
 fixture[sp]=[json.loads(x) for x in (R/'instruction_fixture'/f'{sp}.jsonl').read_text(encoding='utf-8').splitlines()]
assert len({x['prompt'] for x in fixture['train']}&{x['prompt'] for x in fixture['test']})==0
group=collections.defaultdict(list)
for e in fixture['train']:group[(e['task'],e['language'])].append(pair(e))
keys=sorted(group)
def balanced_subset(sp,nper):
 by=collections.defaultdict(list)
 for e in fixture[sp]:by[e['task'],e['language']].append(e)
 rng=random.Random(6891+(sp=='test'));out=[]
 for k,v in sorted(by.items()):rng.shuffle(v);out.extend(v[:nper])
 return out
val_set=balanced_subset('val',10);test_set=balanced_subset('test',30)
def free(net,e):
 x=torch.tensor([encode(prompt(e))]);out=[]
 with torch.no_grad():
  z,st=net(x)
  for _ in range(24):
   t=int(z[0,-1].argmax());out.append(t);txt=tokenizer.decode(out)
   if '\n' in txt:break
   z,st=net(torch.tensor([[t]]),st)
 return normalize(tokenizer.decode(out))
def evaluate(net,examples):
 net.eval();by=collections.defaultdict(lambda:[0,0]);answers=[]
 for e in examples:
  pred=free(net,e);ok=int(pred==normalize(e['answer']));k=e['language']+'-'+e['task'];by[k][0]+=ok;by[k][1]+=1
  answers.append({'id':e['id'],'prediction':pred,'gold':e['answer'],'correct':bool(ok)})
 return {'correct':sum(x[0] for x in by.values()),'n':sum(x[1] for x in by.values()),'by_task':dict(by),'outputs':answers}
meta=json.loads((R/'corpus.json').read_text());corpus={}
for d in meta:
 raw=(R/f"{d['id']}.txt").read_bytes();assert hashlib.sha256(raw).hexdigest()==d['sha256']
 corpus.setdefault((d['split'],d['lang']),[]).append(np.array(encode(raw.decode('utf-8')),np.int64))
length=np.array([len(tokenizer.id_to_token(i)) for i in range(V)],np.int64)
def literature(net,sp):
 net.eval();out={}
 with torch.no_grad():
  for lg in ('es','en'):
   d=corpus[sp,lg][0];r=np.random.default_rng(85551+(sp=='test')*100+(lg=='en'));loss=0.;bytes_=0
   for _ in range(64):
    start=int(r.integers(len(d)-129));ids=d[start:start+129];x=torch.from_numpy(ids[:-1])[None,:];y=torch.from_numpy(ids[1:])[None,:];z,_=net(x)
    loss+=F.cross_entropy(z.reshape(-1,V),y.reshape(-1),reduction='sum').item();bytes_+=int(length[ids[1:]].sum())
   out[lg]=loss/bytes_/math.log(2)
 return out
def instruction_batch(r,n=16):
 seq=[];mask=[]
 for j in range(n):
  k=keys[int(r.integers(len(keys)))];lst=group[k];a,b=lst[int(r.integers(len(lst)))];z=a+b
  seq.append(z);mask.append([False]*(len(a)-1)+[True]*len(b))
 T=max(len(z) for z in seq)-1;x=np.zeros((n,T),np.int64);y=np.zeros((n,T),np.int64);m=np.zeros((n,T),bool)
 for i,z in enumerate(seq):
  x[i,:len(z)-1]=z[:-1];y[i,:len(z)-1]=z[1:];m[i,:len(z)-1]=mask[i]
 return torch.from_numpy(x),torch.from_numpy(y),torch.from_numpy(m)
def replay_batch(r,n=16):
 rows=[]
 for j in range(n):
  lg='es' if j<n//2 else 'en';ds=corpus['train',lg];d=ds[int(r.integers(len(ds)))];i=int(r.integers(len(d)-129));rows.append(d[i:i+129])
 a=np.stack(rows);return torch.from_numpy(a[:,:-1]),torch.from_numpy(a[:,1:])
report={'note':'Synthetic instruction adaptation study; no actions executed; no Gemma equivalence. Equal task batch updates, replay adds extra corpus tokens. Validation only chooses checkpoint, heldout test is for final reporting.','selected_base':name,'models':{}}
base=new_model();report['baseline']={'val':evaluate(base,val_set),'test':evaluate(base,test_set),'literature_val_bpb':literature(base,'val'),'literature_test_bpb':literature(base,'test')}
(O/'instruction_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
for variant,replay in [('sft-only',False),('sft-replay',True)]:
 torch.manual_seed(9281);r=np.random.default_rng(32981);rr=np.random.default_rng(1891);net=new_model();optim=torch.optim.AdamW(net.parameters(),lr=0.0007);history=[];best_score=-float('inf');best_state=None
 for i in range(1,1401):
  net.train();x,y,mask=instruction_batch(r);z,_=net(x);loss=F.cross_entropy(z[mask],y[mask])
  if replay:
   a,b=replay_batch(rr);u,_=net(a);loss=loss+0.25*F.cross_entropy(u.reshape(-1,V),b.reshape(-1))
  optim.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);optim.step()
  if i in (100,300,600,1000,1400):
   val=evaluate(net,val_set);lit=literature(net,'val');quality=val['correct']/val['n']-0.1*max(0,sum(lit.values())/2-sum(report['baseline']['literature_val_bpb'].values())/2)
   history.append({'step':i,'correct':val['correct'],'n':val['n'],'lit_bpb':lit,'selection_score':quality})
   if quality>best_score:best_score=quality;best_step=i;best_state={k:v.detach().clone() for k,v in net.state_dict().items()}
   print(variant,i,val['correct'],val['n'],lit,flush=True)
 net.load_state_dict(best_state);file=O/f'{variant}.npz';np.savez(file,**{k.replace('.','__'):v.detach().numpy() for k,v in net.state_dict().items()})
 report['models'][variant]={'best_step':best_step,'params':sum(p.numel() for p in net.parameters()),'history':history,'literature_val_bpb':literature(net,'val'),'literature_test_bpb':literature(net,'test'),'val':evaluate(net,val_set),'test':evaluate(net,test_set),'sha256':hashlib.sha256(file.read_bytes()).hexdigest()}
 (O/'instruction_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
print(json.dumps({k:{'correct':x['test']['correct'],'n':x['test']['n'],'literature':x['literature_test_bpb']} for k,x in report['models'].items()}))
