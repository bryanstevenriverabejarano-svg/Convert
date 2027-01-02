"""Function-preserving widening of own BPE GRU; equal continuation tokens, no private data.
Compare original 192x2 versus doubled 384x2 from exact checkpoint. Not Gemma equivalence."""
import pathlib,json,hashlib,time,math,random
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
from tokenizers import Tokenizer
R=pathlib.Path(__file__).parent; PRE=pathlib.Path('build/pretrained')
O=pathlib.Path('build/salve-instruction-result');O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
desc=json.loads((PRE/'train_report.json').read_text())['models']['bpe192x2'];V,H,L=desc['vocab'],desc['h'],desc['layers'];assert H==192 and L==2
path=PRE/'bpe192x2.npz';assert hashlib.sha256(path.read_bytes()).hexdigest()==desc['weight_sha256']
tok=Tokenizer.from_file(str(PRE/'salve_bpe_1024.json'))
assert tok.get_vocab_size()==V
with np.load(path,allow_pickle=False) as f:old={k.replace('__','.'):torch.from_numpy(f[k].copy()) for k in f.files}
class Model(nn.Module):
 def __init__(self,h):
  super().__init__();self.emb=nn.Embedding(V,128);self.rnn=nn.GRU(128,h,L,batch_first=True);self.out=nn.Linear(h,V)
 def forward(self,x,h=None):
  y,h=self.rnn(self.emb(x),h);return self.out(y),h
def original():
 m=Model(H);m.load_state_dict(old);return m
def wide():
 m=Model(2*H);w={}
 idx=torch.arange(H).repeat_interleave(2);rows=torch.cat([idx+g*H for g in range(3)])
 w['emb.weight']=old['emb.weight'].clone()
 for i in range(L):
  W=old[f'rnn.weight_ih_l{i}'][rows]
  if i>0:W=W[:,idx]/2
  w[f'rnn.weight_ih_l{i}']=W.clone()
  w[f'rnn.weight_hh_l{i}']=(old[f'rnn.weight_hh_l{i}'][rows][:,idx]/2).clone()
  for k in ('bias_ih','bias_hh'):w[f'rnn.{k}_l{i}']=old[f'rnn.{k}_l{i}'][rows].clone()
 w['out.weight']=(old['out.weight'][:,idx]/2).clone();w['out.bias']=old['out.bias'].clone()
 m.load_state_dict(w);return m
base_net=original().eval();wide_net=wide().eval()
torch.manual_seed(781);xs=torch.randint(1,V,(4,128))
with torch.no_grad():
 z,ha=base_net(xs);q,hb=wide_net(xs);err=float((z-q).abs().max());state_err=float((ha.repeat_interleave(2,-1)-hb).abs().max());same=int((z.argmax(-1)==q.argmax(-1)).sum())
assert err<2e-4 and state_err<2e-4,(err,state_err)
report={'note':'Own checkpoint widening via unit duplication and split outgoing weights. Initial FP32 equivalence checked before tiny symmetry-breaking noise. Equal continuation batches; larger model has higher compute. Public authored corpus only; no conversation/AGI claim.','initial_parity':{'logit_max_error':err,'state_max_error':state_err,'same_argmax':same,'n':512},'models':{}}
man=json.loads((R/'corpus.json').read_text());rawdocs={}
for d in man:
 raw=(R/f"{d['id']}.txt").read_bytes();assert hashlib.sha256(raw).hexdigest()==d['sha256']
 rawdocs.setdefault((d['split'],d['lang']),[]).append(raw)
lengths=np.array([len(tok.id_to_token(i)) for i in range(V)],np.int64)
def enc(raw):
 t=raw.decode('utf-8');ids=tok.encode(t).ids;assert tok.decode(ids)==t;return np.array(ids,np.int64)
docs={lg:[enc(d) for d in rawdocs['train',lg]] for lg in ('es','en')}
passages={}
for sp in ('val','test'):
 for lg in ('es','en'):
  d=rawdocs[sp,lg][0];r=np.random.default_rng(85551+(sp=='test')*100+(lg=='en'))
  result=[]
  for _ in range(32):
   a=int(r.integers(len(d)-520));b=a+512
   while a<b and d[a]&192==128:a+=1
   while b<len(d) and d[b]&192==128:b-=1
   result.append(enc(d[a:b]))
  passages[sp,lg]=result
def evaluate(net,sp):
 net.eval();out={}
 with torch.no_grad():
  for lg in ('es','en'):
   total=0.;correct=0;n=0;bytes_=0
   for ids in passages[sp,lg]:
    x=torch.from_numpy(ids[:-1])[None,:];y=torch.from_numpy(ids[1:])[None,:];z,_=net(x)
    total+=F.cross_entropy(z.reshape(-1,V),y.reshape(-1),reduction='sum').item();correct+=int((z.argmax(-1)==y).sum());n+=y.numel();bytes_+=int(lengths[ids[1:]].sum())
   out[lg]={'tokens':n,'bytes':bytes_,'bits_per_byte':total/bytes_/math.log(2),'next_token_acc':correct/n}
 return out
def generate(net,prompt,seed):
 g=torch.Generator().manual_seed(seed);net.eval();out=[]
 with torch.no_grad():
  x=torch.tensor([tok.encode(prompt).ids]);z,st=net(x)
  for _ in range(64):
   vals,ids=torch.topk(z[0,-1]/.8,20);v=ids[torch.multinomial(torch.softmax(vals,0),1,generator=g)].item();out.append(v);z,st=net(torch.tensor([[v]]),st)
 return tok.decode(out)
def batch(seed):
 r=np.random.default_rng(seed);rows=[]
 for lg in ('es','en'):
  for _ in range(8):
   d=docs[lg][int(r.integers(len(docs[lg])))];i=int(r.integers(len(d)-65));rows.append(d[i:i+65])
 a=np.stack(rows);return torch.from_numpy(a[:,:-1]),torch.from_numpy(a[:,1:]),int(lengths[a[:,1:]].sum())
seeds=np.random.default_rng(737831).integers(1,2**30,size=1800)
report['baseline']={'val':evaluate(base_net,'val'),'test':evaluate(base_net,'test')}
for name,net in [('continued192x2',original()),('widened384x2',wide())]:
 torch.manual_seed(192837)
 if name.startswith('widened'):
  with torch.no_grad():
   for p in list(net.rnn.parameters())+list(net.out.parameters()):p.add_(torch.randn_like(p)*1e-4)
 opt=torch.optim.AdamW(net.parameters(),lr=.0005,weight_decay=.01);hist=[];best=float('inf');best_state=None;observed=0;start=time.time()
 for step,seed in enumerate(seeds,1):
  net.train();x,y,nb=batch(int(seed));observed+=nb;z,_=net(x);loss=F.cross_entropy(z.reshape(-1,V),y.reshape(-1));opt.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);opt.step()
  if step in (1,100,300,600,1200,1800):
   val=evaluate(net,'val');metric=sum(v['bits_per_byte'] for v in val.values())/2;hist.append({'step':step,'loss':loss.item(),'val':val,'bytes_seen':observed})
   if metric<best:best=metric;best_step=step;best_state={k:x.detach().clone() for k,x in net.state_dict().items()}
   print(name,step,metric,flush=True)
 net.load_state_dict(best_state);file=O/f'{name}.npz';np.savez(file,**{k.replace('.','__'):x.detach().numpy() for k,x in net.state_dict().items()})
 report['models'][name]={'h':net.rnn.hidden_size,'layers':L,'vocab':V,'params':sum(p.numel() for p in net.parameters()),'best_step':best_step,'history':hist,'val':evaluate(net,'val'),'test':evaluate(net,'test'),'train_tokens':1800*16*64,'train_bytes_seen':observed,'seconds':time.time()-start,'weight_sha256':hashlib.sha256(file.read_bytes()).hexdigest(),'samples':[{'prompt':p,'sample':generate(net,p,34+i)} for i,p in enumerate(['Una mañana, la viajera abrió la puerta','The small lantern was waiting beside'])]}
 (O/'instruction_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False),encoding='utf-8')
print(json.dumps({k:{'params':v['params'],'test':v['test']} for k,v in report['models'].items()}),flush=True)
