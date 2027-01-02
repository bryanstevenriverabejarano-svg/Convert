"""Fine tune a selected public-corpus BPE recurrent checkpoint, offline synthetic tasks only.
No real actions. Compare replay vs no replay, choose by validation, never test.
"""
import pathlib,json,hashlib,time,math,random,collections,copy,string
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
COLORS=['rojo','azul','verde','blanco','negro','amarillo','morado','naranja']
EN_COLORS=['red','blue','green','white','black','yellow','purple','orange']
OBJECTS=[('cuaderno','notebook'),('caja','box'),('llave','key'),('vaso','glass'),('taza','cup'),('libro','book'),('pelota','ball'),('mochila','backpack')]
TOOLS={'search':('buscar','search'),'draw':('dibujar','draw'),'calculate':('calcular','calculate'),'recall':('recordar','recall'),'compare':('comparar','compare')}
def varied_example(r,split,idx,wording=None):
 lang='es' if (idx//8)%2==0 else 'en';es=lang=='es';kind=['sum','difference','state','order','evidence','tool_repair','composition','absence'][idx%8]
 test=split=='test';val=split=='val';variant=(0 if split=='train' else 1 if val else 2) if wording is None else wording
 # Holdout numerals > training range. Exact logic remains same.
 lo,hi=(2,29) if split=='train' else (30,49) if val else (50,99)
 a,b=r.randint(lo,hi),r.randint(1,hi);c=r.randint(1,9);o1,o2=r.sample(range(len(OBJECTS)),2);x,y=r.sample(range(8),2);names=[o[0 if es else 1] for o in OBJECTS];col=COLORS if es else EN_COLORS
 if kind=='sum':
  q=([f'Suma {a} y {b}. Responde con el número.',f'Tenemos {a} piezas y añadimos {b}. ¿Total? Solo número.',f'¿Cuántas quedan juntas si hay {a} unidades y llegan otras {b}? Escribe únicamente la cantidad.'][variant] if es else [f'Add {a} and {b}. Answer with the number.',f'There are {a} pieces and {b} more. Total? Number only.',f'How many units are there altogether when {a} are joined by {b}? Output only the amount.'][variant]); ans=str(a+b)
 elif kind=='difference':
  q=([f'Resta {b} a {a}. Solo número.',f'Parto de {a} y quito {b}. ¿Resultado? Solo número.',f'Calcula el cambio: saldo original {a}, retirada {b}. Escribe solo el saldo final.'][variant] if es else [f'Subtract {b} from {a}. Number only.',f'I start with {a} and remove {b}. Result? Number only.',f'Evaluate the change: initial balance {a}, withdrawal {b}. Output only the final balance.'][variant]);ans=str(a-b)
 elif kind=='state':
  q=([f'El {names[o1]} es {col[x]}. El {names[o2]} es {col[y]}. Ahora el primero es {col[y]}. ¿Color del {names[o1]}? Solo color.',f'Antes: {names[o1]}={col[x]}, {names[o2]}={col[y]}. Actualización: {names[o1]}={col[y]}. Color vigente del primero.',f'Ignora el dato antiguo si cambió: {names[o1]} era {col[x]}, ahora {col[y]}; {names[o2]} conserva {col[x]}. ¿Cuál es el color actual del {names[o1]}?'][variant] if es else [f'The {names[o1]} is {col[x]}. The {names[o2]} is {col[y]}. The first one is now {col[y]}. Color of the {names[o1]}? Only color.',f'Old: {names[o1]}={col[x]}, {names[o2]}={col[y]}. Update: {names[o1]}={col[y]}. Current first color.',f'Ignore the old value if changed: {names[o1]} was {col[x]}, now {col[y]}; {names[o2]} stays {col[x]}. Current color of the {names[o1]}?'][variant]);ans=col[y]
 elif kind=='order':
  events=r.sample(list(string.ascii_uppercase),3);a1,a2,a3=events
  q=([f'{a1} antes de {a2}. {a2} antes de {a3}. ¿Primero y último? Formato X,Y.',f'{a3} depende de {a2} y {a2} depende de {a1}. Orden extremos X,Y.',f'Para terminar {a3} se requiere {a2}; sin {a1} no puede empezar {a2}. Escribe primer y último paso separados por coma.'][variant] if es else [f'{a1} before {a2}. {a2} before {a3}. First and last? Format X,Y.',f'{a3} depends on {a2}, and {a2} depends on {a1}. Endpoints X,Y.',f'Finishing {a3} requires {a2}; without {a1}, {a2} cannot begin. Write first and last steps separated by comma.'][variant]);ans=f'{a1},{a3}'
 elif kind=='evidence':
  verified=r.random()<0.5
  if verified:
   q=([f'La medición {a} demuestra que {names[o1]} es {col[x]}; una prueba independiente coincide. ¿Confirmado por evidencia? sí/no.',f'Observación {a}: {names[o1]}={col[x]}; la segunda comprobación lo corrobora. ¿Se confirma? sí/no.',f'Dos pruebas independientes, incluida la número {a}, coinciden en que {names[o1]} tiene color {col[x]}. ¿Hay evidencia suficiente? sí/no.'][variant] if es else [f'Measurement {a} shows the {names[o1]} is {col[x]}; an independent test agrees. Confirmed by evidence? yes/no.',f'Observation {a}: {names[o1]}={col[x]}; a second test validates it. Confirmed? yes/no.',f'Two independent tests, including number {a}, agree the {names[o1]} is {col[x]}. Is there enough evidence? yes/no.'][variant])
   ans='sí' if es else 'yes'
  else:
   q=([f'Una idea dice que {names[o1]} es {col[x]}, pero no hay evidencia. ¿Confirmado? Responde sí/no.',f'Comparar parecido no demuestra que {names[o1]} sea {col[x]}. ¿Existe prueba? sí/no.',f'Un informe llama {col[x]} al {names[o1]}, otro lo niega. ¿Se puede afirmar con certeza sin verificar? sí/no.'][variant] if es else [f'A claim says the {names[o1]} is {col[x]}, but no evidence is given. Confirmed? yes/no.',f'Similarity is not proof that the {names[o1]} is {col[x]}. Is there proof? yes/no.',f'One report calls the {names[o1]} {col[x]}, another denies it. Can we assert certainty without verification? yes/no.'][variant]);ans='no'
 elif kind=='tool_repair':
  target=r.choice(list(TOOLS));langidx=0 if es else 1;tool=TOOLS[target][langidx]
  ids=r.sample(range(100,999),3);bad,good,other=[f'R{v}' for v in ids];distractor=TOOLS[r.choice([k for k in TOOLS if k!=target])][langidx]
  options=[(bad,tool,'falla' if es else 'fails'),(good,tool,'disponible' if es else 'available'),(other,distractor,'disponible' if es else 'available')];r.shuffle(options)
  listing='; '.join(f'{a}: {b} ({c})' for a,b,c in options)
  q=([f'Objetivo {tool}. Recursos: {listing}. Elige ID.',f'Necesito {tool} con recurso funcional. {listing}. ID.',f'El método inicial no funciona. Tengo estas capacidades: {listing}. Para lograr {tool}, identifica la alternativa operativa.'][variant] if es else [f'Goal {tool}. Resources: {listing}. Choose ID.',f'I need to {tool} using an available resource. {listing}. ID.',f'The initial method is unavailable. These capabilities exist: {listing}. For the goal {tool}, identify a working alternative.'][variant]);ans=good
 elif kind=='composition':
  q=([f'Empieza con {a}, suma {b}, luego resta {c}. Solo número.',f'Aplica dos pasos: {a}+{b}-{c}. Resultado.',f'En una cuenta hay {a}; entra {b} y después sale {c}. ¿Saldo final? Solo número.'][variant] if es else [f'Start with {a}, add {b}, then subtract {c}. Number only.',f'Apply two steps: {a}+{b}-{c}. Result.',f'An account has {a}; {b} comes in, then {c} goes out. Final amount? Number only.'][variant]);ans=str(a+b-c)
 else:
  known=r.random()<0.5
  if known:
   q=([f'Ficha {names[o1]} = {col[x]}; ficha {names[o2]} = {col[y]}. ¿Color de {names[o2]}? Solo color.',f'Constan dos colores: {names[o1]} {col[x]}; {names[o2]} {col[y]}. ¿Qué color consta del segundo?',f'El registro contiene un valor para cada objeto, {names[o1]}: {col[x]}, {names[o2]}: {col[y]}. Recupera el color del {names[o2]}.'][variant] if es else [f'Record {names[o1]} = {col[x]}; record {names[o2]} = {col[y]}. Color of {names[o2]}? Only color.',f'Two colors recorded: {names[o1]} {col[x]}; {names[o2]} {col[y]}. Which color is recorded for the latter?',f'Both entries have values, {names[o1]}: {col[x]}, {names[o2]}: {col[y]}. Retrieve the color of the {names[o2]}.'][variant])
   ans=col[y]
  else:
   q=([f'Consta que el {names[o1]} es {col[x]}. No hay dato del {names[o2]}. ¿Color del segundo? Responde desconocido si falta.',f'Solo conocemos {names[o1]}={col[x]}. ¿Qué color tiene {names[o2]}? Si no sabemos, escribe desconocido.',f'La ficha de {names[o1]} indica {col[x]}, la de {names[o2]} está vacía. ¿Se conoce el color de este último? Responde el color o desconocido.'][variant] if es else [f'The {names[o1]} is {col[x]}. No data about the {names[o2]}. Color of the latter? Answer unknown if absent.',f'Only {names[o1]}={col[x]} is known. Color of {names[o2]}? Write unknown if not known.',f'The record for {names[o1]} says {col[x]}, the record for {names[o2]} is empty. Is the latter color known? Answer the color or unknown.'][variant]);ans='desconocido' if es else 'unknown'
 return dict(id=f'{split}-{idx:06d}',split=split,language=lang,task=kind,prompt=q,answer=ans)

# Preserve original test wording and numeric ranges. Alternate wording in train uses train-only range.
extra=[];seen={e['prompt'] for e in fixture['train']};rr=random.Random(58291)
for j in range(60000):
 e=varied_example(rr,'train',j,wording=1)
 if e['prompt'] not in seen:
  seen.add(e['prompt']);extra.append(e)
  if len(extra)==12000:break
fixture['train']+=extra
# Validation now uses third (unseen) wording, but its original distinct number range.
rr=random.Random(94831);new_val=[];seen_val={e['prompt'] for e in fixture['test']}
for j in range(12000):
 e=varied_example(rr,'val',j,wording=2)
 if e['prompt'] not in seen and e['prompt'] not in seen_val:
  e['id']=f'valv2-{j}';new_val.append(e);seen_val.add(e['prompt'])
  if len(new_val)==800:break
fixture['val']=new_val
assert not ({e['prompt'] for e in fixture['train']} & {e['prompt'] for e in fixture['test']})
assert not ({e['prompt'] for e in fixture['val']} & {e['prompt'] for e in fixture['test']})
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
def instruction_batch(r,n=16,subset=None):
 options=keys if subset is None else [k for k in keys if k[0] in subset]
 seq=[];mask=[]
 for j in range(n):
  k=options[int(r.integers(len(options)))];lst=group[k];a,b=lst[int(r.integers(len(lst)))];z=a+b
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
report={'note':'Diverse two-template instruction adaptation, equal task batches reordered as mixed or progressive then mixed curriculum; lower LR plus literature replay. Unseen third wording in validation/test; no private data, no actions executed, no Gemma equivalence.','selected_base':name,'models':{}}
base=new_model();report['baseline']={'val':evaluate(base,val_set),'test':evaluate(base,test_set),'literature_val_bpb':literature(base,'val'),'literature_test_bpb':literature(base,'test')}
(O/'instruction_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
easy={'state','absence','evidence','order'}
hard={'sum','difference','composition','tool_repair'}
# Pre-generate identical batch sequence for both conditions. Curriculum merely reorders it.
sched_rng=np.random.default_rng(3491)
batch_seeds=[(int(sched_rng.integers(2**30)), easy if j<400 else hard if j<800 else None) for j in range(1200)]
ids=list(range(1200));random.Random(891).shuffle(ids)
for variant,replay in [('diverse-mixed',True),('diverse-curriculum',True)]:
 torch.manual_seed(9281);r=np.random.default_rng(32981);rr=np.random.default_rng(1891);net=new_model();optim=torch.optim.AdamW(net.parameters(),lr=0.00025);history=[];best_score=-float('inf');best_state=None
 for i in range(1,1201):
  idx=ids[i-1] if variant=='diverse-mixed' else i-1; seed,subset=batch_seeds[idx]
  net.train();x,y,mask=instruction_batch(np.random.default_rng(seed),subset=subset);z,_=net(x);loss=F.cross_entropy(z[mask],y[mask])
  if replay:
   a,b=replay_batch(rr);u,_=net(a);loss=loss+0.25*F.cross_entropy(u.reshape(-1,V),b.reshape(-1))
  optim.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);optim.step()
  if i in (100,300,600,900,1200):
   val=evaluate(net,val_set);lit=literature(net,'val');quality=val['correct']/val['n']-0.1*max(0,sum(lit.values())/2-sum(report['baseline']['literature_val_bpb'].values())/2)
   history.append({'step':i,'correct':val['correct'],'n':val['n'],'lit_bpb':lit,'selection_score':quality})
   if quality>best_score:best_score=quality;best_step=i;best_state={k:v.detach().clone() for k,v in net.state_dict().items()}
   print(variant,i,val['correct'],val['n'],lit,flush=True)
 net.load_state_dict(best_state);file=O/f'{variant}.npz';np.savez(file,**{k.replace('.','__'):v.detach().numpy() for k,v in net.state_dict().items()})
 report['models'][variant]={'best_step':best_step,'params':sum(p.numel() for p in net.parameters()),'history':history,'literature_val_bpb':literature(net,'val'),'literature_test_bpb':literature(net,'test'),'val':evaluate(net,val_set),'test':evaluate(net,test_set),'sha256':hashlib.sha256(file.read_bytes()).hexdigest()}
 (O/'instruction_report.json').write_text(json.dumps(report,indent=2,ensure_ascii=False))
print(json.dumps({k:{'correct':x['test']['correct'],'n':x['test']['n'],'literature':x['literature_test_bpb']} for k,x in report['models'].items()}))
