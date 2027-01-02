"""Experimental character/byte language modeling. No private data. No production changes."""
import pathlib,json,hashlib,time,math,random,collections,os
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F

R=pathlib.Path(__file__).parent
O=pathlib.Path("build/salve-language-result");O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
manifest=json.loads((R/'corpus.json').read_text())
docs={}
for d in manifest:
    raw=(R/f"{d['id']}.txt").read_bytes()
    assert hashlib.sha256(raw).hexdigest()==d['sha256']
    docs.setdefault((d['split'],d['lang']),[]).append(np.frombuffer(raw,dtype=np.uint8).copy())
assert set(x['author'] for x in manifest if x['split']=='train').isdisjoint(x['author'] for x in manifest if x['split']!='train')
(O/'corpus.json').write_text(json.dumps(manifest,indent=2))
V=256;E=128;BS=16;T=64;STEPS=1200
class Model(nn.Module):
    def __init__(self,h,l):
        super().__init__();self.h=h;self.l=l;self.emb=nn.Embedding(V,E);self.rnn=nn.GRU(E,h,l,batch_first=True);self.out=nn.Linear(h,V)
    def forward(self,x,h=None):
        y,h=self.rnn(self.emb(x),h);return self.out(y),h
def windows(split,lang,r,n,t):
    a=docs[(split,lang)]; rows=[]
    for _ in range(n):
        d=a[int(r.integers(len(a)))];i=int(r.integers(len(d)-t-1));rows.append(d[i:i+t+1])
    return np.stack(rows).astype(np.int64)
def batch(r):
    a=np.concatenate([windows('train',lg,r,BS//2,T) for lg in ('es','en')],axis=0);return torch.from_numpy(a[:,:-1]),torch.from_numpy(a[:,1:])
evals={(sp,lg):windows(sp,lg,np.random.default_rng(5400+(sp=='test')*100+(lg=='en')),128,128) for sp in ('val','test') for lg in ('es','en')}
def evaluate(net,sp):
    net.eval();out={}
    with torch.no_grad():
        for lg in ('es','en'):
            vals=evals[(sp,lg)];total=0.;correct=0;n=0
            for i in range(0,len(vals),16):
                x=torch.from_numpy(vals[i:i+16,:-1]);y=torch.from_numpy(vals[i:i+16,1:]);z,_=net(x);total+=F.cross_entropy(z.reshape(-1,V),y.reshape(-1),reduction='sum').item();correct+=int((z.argmax(-1)==y).sum());n+=y.numel()
            out[lg]={'n':n,'nll':total/n,'bits_per_byte':total/n/math.log(2),'next_byte_acc':correct/n}
    return out
# Add-alpha three-byte context + hierarchical backoff. Training docs only.
def ngram():
    counter=[collections.defaultdict(collections.Counter) for _ in range(4)]
    for lg in ('es','en'):
        for d in docs[('train',lg)]:
            seq=d.tolist()
            for i,v in enumerate(seq):
                for k in range(min(i,3)+1):counter[k][tuple(seq[i-k:i])][v]+=1
    out={}
    for sp in ('val','test'):
        out[sp]={}
        for lg in ('es','en'):
            loss=0.;n=0;ok=0
            for row in evals[(sp,lg)]:
                row=row.tolist()
                for i in range(1,len(row)):
                    v=row[i];p=np.full(V,1/V,dtype=float)
                    for k in range(min(i,3)+1):
                        c=counter[k].get(tuple(row[i-k:i]))
                        if c:
                            den=sum(c.values());p*=8/(den+8)
                            for a,b in c.items():p[a]+=b/(den+8)
                    loss-=math.log(p[v]);ok+=int(p.argmax()==v);n+=1
            out[sp][lg]={'n':n,'bits_per_byte':loss/n/math.log(2),'next_byte_acc':ok/n}
    return out
def generate(net,prompt,seed):
    net.eval();g=torch.Generator().manual_seed(seed)
    prev=torch.tensor([list(prompt.encode('utf-8'))]);out=bytearray()
    with torch.no_grad():
        z,h=net(prev)
        for _ in range(120):
            logits=z[0,-1]/0.9;values,ids=torch.topk(logits,16);b=ids[torch.multinomial(torch.softmax(values,0),1,generator=g)].item();out.append(b);z,h=net(torch.tensor([[b]]),h)
    return bytes(out).decode('utf-8',errors='replace')
report={'note':'Pilot real byte-level next-token training on public-domain literature; never claim it equals Gemma. Author-disjoint held-out works. No dialogue instruction tuning. Compare fixed-size neural states and same update budget.','steps':STEPS,'batch':BS,'seq':T,'models':{},'ngram':ngram()}
(O/'train_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
for name,h,l in [('single188',188,1),('two128',128,2)]:
    torch.manual_seed(20270102);r=np.random.default_rng(33891);net=Model(h,l);optim=torch.optim.AdamW(net.parameters(),lr=0.003,weight_decay=0.01)
    params=sum(p.numel() for p in net.parameters());history=[];t0=time.time();best=float('inf');beststep=0;beststate=None
    for step in range(1,STEPS+1):
        net.train();x,y=batch(r);z,_=net(x);loss=F.cross_entropy(z.reshape(-1,V),y.reshape(-1));optim.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);optim.step()
        if step in (1,100,200,400,600,800,1000,1200):
            val=evaluate(net,'val');metric=sum(v['nll'] for v in val.values())/2;history.append({'step':step,'loss':loss.item(),'val':val})
            if metric<best:
                best=metric;beststep=step;beststate={k:v.detach().clone() for k,v in net.state_dict().items()}
            print(name,step,'train',round(loss.item(),4),'val',round(metric,4),flush=True)
    net.load_state_dict(beststate);weights={k.replace('.','__'):v.detach().numpy() for k,v in net.state_dict().items()};f=O/f'{name}.npz';np.savez(f,**weights)
    report['models'][name]={'h':h,'layers':l,'params':params,'best_val_step':beststep,'trained_bytes':STEPS*BS*T,'seconds':time.time()-t0,'history':history,'val':evaluate(net,'val'),'test':evaluate(net,'test'),'samples':[{'prompt':p,'sample':generate(net,p,19+i)} for i,p in enumerate(['Una mañana, la viajera abrió la puerta','The small lantern was waiting beside'])],'weight_sha256':hashlib.sha256(f.read_bytes()).hexdigest()}
    (O/'train_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
print(json.dumps({k:{'params':v['params'],'test':v['test']} for k,v in report['models'].items()}),flush=True)
