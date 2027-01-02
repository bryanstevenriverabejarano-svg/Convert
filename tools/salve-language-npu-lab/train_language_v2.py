"""Second language pilot: longer byte training and native BPE from train-only public corpus."""
import pathlib,json,hashlib,time,math,random,collections,unicodedata
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
from tokenizers import Tokenizer,models,trainers,pre_tokenizers,decoders
R=pathlib.Path(__file__).parent
O=pathlib.Path("build/salve-language-v2-result");O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
man=json.loads((R/'corpus.json').read_text())
rawdocs={}
for d in man:
 raw=(R/f"{d['id']}.txt").read_bytes();assert hashlib.sha256(raw).hexdigest()==d['sha256']
 rawdocs.setdefault((d['split'],d['lang']),[]).append(raw)
(O/'corpus.json').write_text(json.dumps(man,indent=2))
# No validation or test text enters tokenization training.
tokenizer=Tokenizer(models.BPE(unk_token='<unk>'))
tokenizer.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False)
tokenizer.decoder=decoders.ByteLevel()
tokenizer.train_from_iterator([d.decode('utf-8') for lg in ('es','en') for d in rawdocs['train',lg]],trainer=trainers.BpeTrainer(vocab_size=1024,min_frequency=2,initial_alphabet=pre_tokenizers.ByteLevel.alphabet(),special_tokens=['<unk>']))
tokenizer.save(str(O/'salve_bpe_1024.json'))
SV=tokenizer.get_vocab_size();byte_lengths=np.array([len(tokenizer.id_to_token(i)) for i in range(SV)],np.int64)
def encode(raw,kind):
 if kind=='byte':return np.frombuffer(raw,dtype=np.uint8).astype(np.int64)
 s=raw.decode('utf-8');ids=tokenizer.encode(s).ids
 assert tokenizer.decode(ids)==s and 0 not in ids
 return np.array(ids,np.int64)
# Same raw passages for all models, author separated. Align UTF8 boundaries before slicing.
passages={}
for sp in ('val','test'):
 for lg in ('es','en'):
  d=rawdocs[sp,lg][0];r=np.random.default_rng(85551+(sp=='test')*100+(lg=='en'))
  result=[]
  for _ in range(32):
   a=int(r.integers(len(d)-520));b=a+512
   while a<b and d[a]&192==128:a+=1
   while b<len(d) and d[b]&192==128:b-=1
   result.append(d[a:b])
  passages[sp,lg]=result
class Model(nn.Module):
 def __init__(self,V,h,l,E=128):
  super().__init__();self.emb=nn.Embedding(V,E);self.rnn=nn.GRU(E,h,l,batch_first=True);self.out=nn.Linear(h,V)
 def forward(self,x,h=None):
  y,h=self.rnn(self.emb(x),h);return self.out(y),h
def evaluate(net,kind,sp,V,lengths):
 net.eval();out={}
 with torch.no_grad():
  for lg in ('es','en'):
   total=0.;correct=0;n=0;bytes_=0
   for raw in passages[sp,lg]:
    ids=encode(raw,kind);x=torch.from_numpy(ids[:-1])[None,:];y=torch.from_numpy(ids[1:])[None,:];z,_=net(x)
    total+=F.cross_entropy(z.reshape(-1,V),y.reshape(-1),reduction='sum').item();correct+=int((z.argmax(-1)==y).sum());n+=y.numel();bytes_+=int(lengths[ids[1:]].sum())
   out[lg]={'tokens':n,'bytes':bytes_,'bits_per_byte':total/bytes_/math.log(2),'next_token_acc':correct/n}
 return out
def generate(net,kind,prompt,V,seed):
 g=torch.Generator().manual_seed(seed);net.eval();out=[]
 with torch.no_grad():
  x=torch.from_numpy(encode(prompt.encode('utf-8'),kind))[None,:];z,h=net(x)
  for _ in range(100 if kind=='byte' else 50):
   values,ids=torch.topk(z[0,-1]/0.85,20);v=ids[torch.multinomial(torch.softmax(values,0),1,generator=g)].item();out.append(v);z,h=net(torch.tensor([[v]]),h)
 return bytes(out).decode('utf-8',errors='replace') if kind=='byte' else tokenizer.decode(out)
report={'note':'Longer budget and BPE comparison. Models have different parameter and byte budgets; not a controlled causal comparison. Same held-out author passages, score per original byte. No instructions training.' ,'models':{},'tokenizer_sha256':hashlib.sha256((O/'salve_bpe_1024.json').read_bytes()).hexdigest()}
BS,T=16,64
for name,kind,h,l,steps in [('byte188-long','byte',188,1,6000),('bpe256','bpe',256,1,4500),('bpe192x2','bpe',192,2,4500)]:
 V=256 if kind=='byte' else SV;lengths=np.ones(V,np.int64) if kind=='byte' else byte_lengths
 docs={lg:[encode(d,kind) for d in rawdocs['train',lg]] for lg in ('es','en')}
 torch.manual_seed(20270102);rng=np.random.default_rng(33891);net=Model(V,h,l);opt=torch.optim.AdamW(net.parameters(),lr=0.003,weight_decay=0.01)
 best=float('inf');checkpoint=None;history=[];observed=0;start=time.time()
 for step in range(1,steps+1):
  net.train();rows=[]
  for lg in ('es','en'):
   for _ in range(BS//2):
    d=docs[lg][int(rng.integers(len(docs[lg])))];i=int(rng.integers(len(d)-T-1));rows.append(d[i:i+T+1])
  a=np.stack(rows);x=torch.from_numpy(a[:,:-1]);y=torch.from_numpy(a[:,1:]);observed+=int(lengths[a[:,1:]].sum());z,_=net(x);loss=F.cross_entropy(z.reshape(-1,V),y.reshape(-1));opt.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);opt.step()
  if step in (1,200,600,1200,2400,3600,4500,6000):
   val=evaluate(net,kind,'val',V,lengths);metric=sum(v['bits_per_byte'] for v in val.values())/2;history.append({'step':step,'bytes_seen':observed,'loss':loss.item(),'val':val})
   if metric<best:best=metric;beststep=step;checkpoint={k:v.detach().clone() for k,v in net.state_dict().items()}
   print(name,step,observed,'val_bpb',round(metric,4),flush=True)
 net.load_state_dict(checkpoint);f=O/f'{name}.npz';np.savez(f,**{k.replace('.','__'):v.detach().numpy() for k,v in net.state_dict().items()})
 report['models'][name]={'kind':kind,'vocab':V,'h':h,'layers':l,'params':sum(p.numel() for p in net.parameters()),'step':beststep,'train_tokens':steps*BS*T,'train_bytes_seen':observed,'seconds':time.time()-start,'history':history,'val':evaluate(net,kind,'val',V,lengths),'test':evaluate(net,kind,'test',V,lengths),'samples':[{'prompt':p,'sample':generate(net,kind,p,V,34+i)} for i,p in enumerate(['Una mañana, la viajera abrió la puerta','The small lantern was waiting beside'])],'weight_sha256':hashlib.sha256(f.read_bytes()).hexdigest()}
 (O/'train_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
print(json.dumps({k:{'params':v['params'],'test':v['test']} for k,v in report['models'].items()}),flush=True)
