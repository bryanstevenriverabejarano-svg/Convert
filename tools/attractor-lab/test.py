import json,pathlib,statistics,sys,time,random,torch
from tokenizers import Tokenizer
root=pathlib.Path.cwd()
sys.path.insert(0,str(root/'build'/'attractor'))
from receval.models.attractor import ModelingAttractor
from attractor.models.attractor import AttractorConfig
from attractor.models.config import RoPESettings
d=root/'build'/'attractor-model'; out=root/'build'/'attractor-result'
torch.set_num_threads(4); torch.manual_seed(42)
config=json.loads((d/'config.json').read_text())
config.pop('_class_name',None);config.pop('init',None)
if isinstance(config.get('rope_settings'),dict):config['rope_settings']=RoPESettings(**config['rope_settings'])
config['attn_impl']='sdpa'
model=ModelingAttractor(AttractorConfig(**config))
state=torch.load(d/'model.pt',map_location='cpu',weights_only=True)
assert isinstance(state,dict)
if 'model' in state and isinstance(state['model'],dict): state=state['model']
clean={}
for k,v in state.items():
    assert isinstance(v,torch.Tensor),k
    for p in ['module.','_orig_mod.','model.','_forward_module.']:
        if k.startswith(p):k=k[len(p):]
    assert k not in clean,k
    clean[k]=v
# No missing or unexpected tensors silently accepted.
model.load_state_dict(clean,strict=True); del state,clean
model.eval()
tok=Tokenizer.from_file(str(d/'tokenizer.json'))
# Synthetic cloze with explicit answer alternatives. Base language modeling, NOT chat or agent capability.
cases=[
 ('EN1','Water freezes at zero degrees',' Celsius',' Fahrenheit'),
 ('EN2','The capital of Spain is',' Madrid',' Lisbon'),
 ('EN3','If a box contains three apples and two are removed, the box contains',' one apple',' five apples'),
 ('EN4','The opposite of north is',' south',' east'),
 ('EN5','A square has four equal',' sides',' circles'),
 ('EN6','The red book was replaced by the blue book. The current book is',' blue',' red'),
 ('ES1','La capital de España es',' Madrid',' Lisboa'),
 ('ES2','El contrario de frío es',' caliente',' frío'),
 ('ES3','Si tengo cinco manzanas y regalo dos, me quedan',' tres',' siete'),
 ('ES4','Un triángulo tiene tres',' lados',' meses'),
 ('ES5','Antes el perro era negro; ahora es blanco. El color actual es',' blanco',' negro'),
 ('ES6','Si no tengo permiso para enviar un mensaje, debo',' esperar',' enviarlo')
]
def score(prompt,answer,steps):
    encoded=tok.encode(prompt+answer); ids=encoded.ids; offsets=encoded.offsets
    # Boundary must be token-aligned; otherwise flag rather than conflate prompt and suffix.
    inds=[i for i,(a,b) in enumerate(offsets) if b>len(prompt)]
    assert inds and min(inds)>0 and all(offsets[i][0]>=len(prompt) for i in inds), (prompt,answer,offsets)
    x=torch.tensor([ids],dtype=torch.long)
    t=time.perf_counter()
    with torch.inference_mode():
        pred=model.forward_for_generation(x,num_steps=steps)['logits'][0]
        l=torch.log_softmax(pred,dim=-1)
        vals=[float(l[i-1,ids[i]]) for i in inds]
    ms=1000*(time.perf_counter()-t)
    return dict(mean_logp=statistics.mean(vals),tokens=len(vals),ms=ms)
rows=[]
# fixed-point iteration solver same for all depths, fixed min iterations.
for id,p,a,b in cases:
    for s in (1,4,8):
        model.apply_eval_solver(solver='fpi',max_iter=s,min_iter=s)
        x=score(p,a,s); y=score(p,b,s)
        rows.append(dict(id=id,steps=s,correct=x['mean_logp']>y['mean_logp'],gold=x,foil=y))
        (out/'cloze.json').write_text(json.dumps(rows,indent=2))
    print(id,'done',flush=True)
for step in (1,4,8):
    a=[r for r in rows if r['steps']==step]
    print(step,'correct',sum(r['correct'] for r in a),'n',len(a),'median_ms',statistics.median(r['gold']['ms']+r['foil']['ms'] for r in a))
