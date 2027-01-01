import json,pathlib,random,time,urllib.request
R=pathlib.Path(__file__).parent
rows=json.loads((R/'frozen.json').read_text(encoding='utf-8'))
system="Responde en el idioma de la petición con naturalidad, claridad y creatividad. No inventes recuerdos ni acciones realizadas. Si no tienes datos suficientes, dilo."
pairs=[(r,k) for r in rows for k in ('baseline','candidate','compact','generic')]
random.Random(821).shuffle(pairs)
raw=[]
def call(r,k):
    guide=r[k].strip()
    messages=[{'role':'system','content':system+('\nOrientación del turno: '+guide if guide else '')},{'role':'user','content':r['request']}]
    body={'model':'local','messages':messages,'temperature':0.0,'seed':20270101+r['id'],'max_tokens':128,'top_p':1,'stream':False}
    request=urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    t=time.perf_counter()
    with urllib.request.urlopen(request,timeout=180) as resp:v=json.load(resp)
    ch=v['choices'][0]
    return dict(id=r['id'],arm=k,answer=(ch['message'].get('content') or '').strip(),finish=ch.get('finish_reason'),ms=round(1000*(time.perf_counter()-t)),usage=v.get('usage'))
for r,k in pairs:
    raw.append(call(r,k))
    (R/'raw.json').write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding='utf-8')
    print('completed',len(raw),'of',len(pairs),flush=True)
rng=random.Random(822)
blind=[];key={}
for r in rows:
    a=[x for x in raw if x['id']==r['id']];rng.shuffle(a)
    for i,x in enumerate(a):
        label=f"{r['id']}-{i+1}"
        key[label]=x['arm']
        blind.append(dict(label=label,request=r['request'],expected_count=r['expected_count'],rubric=r['rubric'],category=r['category'],answer=x['answer'],finish=x['finish']))
(R/'blind.json').write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding='utf-8')
(R/'key.json').write_text(json.dumps(key,indent=2),encoding='utf-8')
(R/'summary.json').write_text(json.dumps({'arms':{k:{'responses':sum(x['arm']==k for x in raw),'truncated':sum(x['arm']==k and x['finish']=='length' for x in raw),'mean_ms':sum(x['ms'] for x in raw if x['arm']==k)/len(rows)} for k in ('baseline','candidate','compact','generic')},'design':'Four arms: exact baseline guide, candidate guide, candidate plus generic brevity policy, baseline plus generic policy; isolated prompt only; no repair step, no app memory or tools, not Android validation; frozen cases and equal budgets.'},indent=2),encoding='utf-8')
