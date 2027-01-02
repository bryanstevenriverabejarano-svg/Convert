"""Diagnostic of first instruction run: direct reproduction and ID-versus-OOD exact generation.
Load only verified public/synthetic artifact checkpoints and never execute outputs."""
import pathlib,json,hashlib,random,collections
import numpy as np
import torch
from torch import nn
from tokenizers import Tokenizer
from synthetic_instruction_v01 import example
R=pathlib.Path(__file__).parent
PRE=pathlib.Path('build/pretrained')
SFT=pathlib.Path('build/sft')
O=pathlib.Path('build/salve-instruction-diagnostic');O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
desc=json.loads((PRE/'train_report.json').read_text())['models']['bpe192x2']
rep=json.loads((SFT/'instruction_report.json').read_text())
assert rep['selected_base']=='bpe192x2'
V,h,l=desc['vocab'],desc['h'],desc['layers']
tok=Tokenizer.from_file(str(PRE/'salve_bpe_1024.json'))
class Model(nn.Module):
 def __init__(self):
  super().__init__();self.emb=nn.Embedding(V,128);self.rnn=nn.GRU(128,h,l,batch_first=True);self.out=nn.Linear(h,V)
 def forward(self,x,h=None):
  y,h=self.rnn(self.emb(x),h);return self.out(y),h
def load(path,digest):
 assert hashlib.sha256(path.read_bytes()).hexdigest()==digest
 net=Model()
 with np.load(path,allow_pickle=False) as f:net.load_state_dict({k.replace('__','.'):torch.from_numpy(f[k].copy()) for k in f.files})
 net.eval();return net
def norm(s):return s.strip().lower().split('\n')[0].strip()
def predict(net,e):
 p=('Usuario: ' if e['language']=='es' else 'User: ')+e['prompt']+'\nSalve: '
 x=torch.tensor([tok.encode(p).ids]);generated=[]
 with torch.no_grad():
  z,st=net(x)
  for _ in range(24):
   t=int(z[0,-1].argmax());generated.append(t);s=tok.decode(generated)
   if '\n' in s:break
   z,st=net(torch.tensor([[t]]),st)
 return norm(tok.decode(generated))
def balanced(rows,nper,seed):
 by=collections.defaultdict(list)
 for e in rows:by[e['task'],e['language']].append(e)
 rng=random.Random(seed);out=[]
 for k,v in sorted(by.items()):rng.shuffle(v);out.extend(v[:nper])
 return out
fixture={}
for sp in ('train','val','test'):
 fixture[sp]=[json.loads(x) for x in (R/'instruction_fixture'/f'{sp}.jsonl').read_text(encoding='utf-8').splitlines()]
# Split unchanged vs novel prompt: some finite template families saturate train.
# Fresh ID uses same training phrasing/range, excludes any exact prompt seen anywhere.
seen={e['prompt'] for sp in fixture for e in fixture[sp]}
fresh=[];r=random.Random(441893)
for i in range(150000):
 e=example(r,'train',i)
 if e['prompt'] in seen:continue
 seen.add(e['prompt']);fresh.append(e)
 if len(fresh)>=8000:break
sets={'train_sample':balanced(fixture['train'],30,551),'fresh_ID_no_duplicate':balanced(fresh,30,551),'val':balanced(fixture['val'],30,551),'test':balanced(fixture['test'],30,6892)}
# Compare exact test outputs using original subset IDs, so no difference due sampling.
by_id={e['id']:e for e in fixture['test']}
sets['exact_original_test']=[by_id[x['id']] for x in rep['models']['sft-replay']['test']['outputs']]
def score(net,rows):
 by=collections.defaultdict(lambda:[0,0]);preds=collections.Counter();out=[]
 for e in rows:
  p=predict(net,e);ok=int(p==norm(e['answer']));key=e['language']+'-'+e['task'];by[key][0]+=ok;by[key][1]+=1;preds[p]+=1;out.append({'id':e['id'],'prediction':p,'gold':e['answer'],'correct':bool(ok)})
 return {'correct':sum(v[0] for v in by.values()),'n':sum(v[1] for v in by.values()),'slices':dict(by),'prediction_frequencies':preds.most_common(12),'outputs':out}
result={'note':'Diagnostic: training sample is not validation; fresh ID excludes exact prompts from train, val and test, small finite families may have fewer cases. Original test subset reproduced exactly.','models':{}}
for name,net in [('baseline',load(PRE/'bpe192x2.npz',desc['weight_sha256'])),('sft-only',load(SFT/'sft-only.npz',rep['models']['sft-only']['sha256'])),('sft-replay',load(SFT/'sft-replay.npz',rep['models']['sft-replay']['sha256']))]:
 result['models'][name]={sp:score(net,rows) for sp,rows in sets.items()}
 print(name,{sp:(x['correct'],x['n']) for sp,x in result['models'][name].items()},flush=True)
 (O/'result.json').write_text(json.dumps(result,indent=2,ensure_ascii=False))
