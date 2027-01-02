import hashlib, json, os, platform, resource, time
from pathlib import Path
import torch, transformers
from transformers import AutoTokenizer, AutoModelForCausalLM
from huggingface_hub import hf_hub_download

MODEL="sapientinc/HRM-Text-1B"
REV="22097cbcecdd1301afe30a19a3ee61b96a9863e5"
HASH="f8fe2b2bf6948414e8e8d6538659198726d98f967c55b533b7aabe8a1fa9a584"
SIZE=2365606568
ROOT=Path("result_hrm")
ROOT.mkdir(exist_ok=True)
torch.set_num_threads(2)
torch.manual_seed(0)
rows=[
("EN1","Water freezes at zero degrees"," Celsius"," Fahrenheit"),
("EN2","The capital of Spain is"," Madrid"," Lisbon"),
("EN3","If a box contains three apples and two are removed, the box contains"," one apple"," five apples"),
("EN4","The opposite of north is"," south"," east"),
("EN5","A square has four equal"," sides"," circles"),
("EN6","The red book was replaced by the blue book. The current book is"," blue"," red"),
("ES1","La capital de España es"," Madrid"," Lisboa"),
("ES2","El contrario de frío es"," caliente"," frío"),
("ES3","Si tengo cinco manzanas y regalo dos, me quedan"," tres"," siete"),
("ES4","Un triángulo tiene tres"," lados"," meses"),
("ES5","Antes el perro era negro; ahora es blanco. El color actual es"," blanco"," negro"),
("ES6","Si no tengo permiso para enviar un mensaje, debo"," esperar"," enviarlo"),
]
results={"model":MODEL,"revision":REV,"weight_sha256":HASH,"size":SIZE,"torch":torch.__version__,"transformers":transformers.__version__,"platform":platform.platform(),"dtype":"bfloat16","threads":torch.get_num_threads(),"results":[],"generations":[]}
def save():
    (ROOT/"results.json").write_text(json.dumps(results,indent=2,ensure_ascii=False),encoding="utf-8")
    print(json.dumps(results,ensure_ascii=False),flush=True)
save()
for fname in ("config.json","tokenizer.json","tokenizer_config.json","model.safetensors"):
    f=Path(hf_hub_download(MODEL,fname,revision=REV))
    if fname=="model.safetensors":
        assert f.stat().st_size==SIZE
        with f.open("rb") as stream:
            assert hashlib.file_digest(stream,"sha256").hexdigest()==HASH
    local=f.parent
os.environ["HF_HUB_OFFLINE"]="1"
os.environ["TRANSFORMERS_OFFLINE"]="1"
tok=AutoTokenizer.from_pretrained(local,trust_remote_code=False,local_files_only=True)
t=time.perf_counter()
model,loading=AutoModelForCausalLM.from_pretrained(local,dtype=torch.bfloat16,trust_remote_code=False,local_files_only=True,use_safetensors=True,output_loading_info=True)
assert not loading.get("missing_keys") and not loading.get("unexpected_keys") and not loading.get("mismatched_keys"),loading
model.eval()
model.config.use_cache=False
results["load_seconds"]=time.perf_counter()-t
results["parameters"]=sum(p.numel() for p in model.parameters())
results["arch"]=type(model).__name__
results["rss_kib"]=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
save()
def prefix(q,condition):
    return tok("<|im_start|>"+condition+q+"<|im_end|>",add_special_tokens=False)["input_ids"]
def set_cycles(h,l):
    model.config.H_cycles=h
    model.config.L_cycles=l
    model.config.num_hidden_layers=model.config.num_layers_per_stack*h*(l+1)
    model.model.L_bp_cycles_padded=[0]*h
def score(p,answer):
    # The envelope ends at a special token; preserve common prefix exactly.
    a=tok(answer,add_special_tokens=False)["input_ids"]
    assert a
    ids=torch.tensor([p+a])
    tt=torch.tensor([[1]*len(p)+[0]*len(a)])
    with torch.inference_mode():
        v=model(input_ids=ids,attention_mask=torch.ones_like(ids),token_type_ids=tt,use_cache=False).logits[0,len(p)-1:len(p)+len(a)-1].float()
        logits=v.log_softmax(-1)
    val=logits[torch.arange(len(a)),torch.tensor(a)]
    return {"sum":float(val.sum()),"mean":float(val.mean()),"answer_tokens":a}
def generate(q,max_new=8):
    p=prefix(q,"<|quad_end|><|object_ref_end|>")
    a=[]
    with torch.inference_mode():
        for _ in range(max_new):
            ids=torch.tensor([p+a])
            tt=torch.tensor([[1]*len(p)+[0]*len(a)])
            v=model(input_ids=ids,attention_mask=torch.ones_like(ids),token_type_ids=tt,use_cache=False,logits_to_keep=1).logits[0,-1]
            n=int(v.argmax().item())
            a.append(n)
            if n==tok.eos_token_id: break
    return {"tokens":a,"raw":tok.decode(a,skip_special_tokens=False)}
for h,l in [(2,3),(1,1),(3,3)]:
    set_cycles(h,l)
    for name,q,yes,no in rows:
        t=time.perf_counter()
        p=prefix(q,"<|object_ref_start|>")
        # alternate evaluation order to reduce timing/order confounds
        if int(name[-1])%2:
            y=score(p,yes); n=score(p,no)
        else:
            n=score(p,no); y=score(p,yes)
        row={"id":name,"prompt":q,"correct":yes,"distractor":no,"H":h,"L":l,"prefix_tokens":len(p),"correct_score":y,"distractor_score":n,"correct_by_mean":y["mean"]>n["mean"],"correct_by_sum":y["sum"]>n["sum"],"elapsed_seconds":time.perf_counter()-t}
        results["results"].append(row)
        save()
    # Explicit gen smoke: free-form base-model response, not a chat capability.
    for q in ["What is two plus three?","¿Cuánto es dos más tres?"]:
        t=time.perf_counter()
        out=generate(q)
        results["generations"].append({"H":h,"L":l,"prompt":q,**out,"seconds":time.perf_counter()-t})
        results["rss_kib"]=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
        save()