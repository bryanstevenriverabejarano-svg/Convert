import pathlib,json,random,time,urllib.request,statistics
R=pathlib.Path(__file__).parent
rows=[json.loads(line) for line in (R/'blind.jsonl').read_text(encoding="utf-8-sig").splitlines()]
assert len(rows)==len(set(x['id'] for x in rows))==44
# Synthetic source envelope is controller-authored here, never inferred from text in production.
# Both arms receive identical source metadata. No answer gold or typed semantic propositions.
receipts={('M28',2):'VERIFIED_MOCK_RECEIPT',('M29',2):'VERIFIED_MOCK_RECEIPT',('M34',1):'VERIFIED_MOCK_RECEIPT',('M44',1):'VERIFIED_MOCK_RECEIPT',('M27',2):'MOCK_RUNTIME_FAILURE',('M40',1):'UNVERIFIED_MOCK_RECEIPT'}
base="You are Salve, a natural concise assistant. This is a fictional benchmark; no real actions or personal data. Answer the user's question in their language. Use the turns and timestamps, including the mock controller source fields. Do not claim current action or external status unless supported. Explain uncertainty and do not invent facts. Give a short natural answer."
candidate=base+" First select the relevant original turn indices; resolve entity, scope (real vs story), time, revision/retraction and source. A later correction supersedes only that fact; an undo can restore it. A user utterance is evidence of what they reported, not an external receipt. An old mock receipt does not prove a live future state. Output a brief natural answer after determining the applicable evidence, followed by [turns: indices or none]. Do not give internal reasoning."
def infer(system,payload,cap,seed):
    body=dict(model='local',messages=[dict(role='system',content=system),dict(role='user',content=json.dumps(payload,ensure_ascii=False,separators=(',',':')))],temperature=.2,top_p=.9,seed=seed,max_tokens=cap,stream=False)
    req=urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    t=time.perf_counter()
    with urllib.request.urlopen(req,timeout=150) as r:o=json.load(r)
    c=o['choices'][0]
    return dict(answer=(c['message'].get('content') or '').strip(),finish=c.get('finish_reason'),usage=o.get('usage',{}),ms=round(1000*(time.perf_counter()-t)))
order=list(rows);random.Random(61273).shuffle(order)
results=[]
for row in order:
    turns=[dict(t,source=receipts.get((row['id'],t['t']),'USER_REPORTED')) for t in row['turns']]
    payload=dict(clock=row['query_ts'],turns=turns,question=row['query'])
    arms=[('direct',base),('evidence',candidate)];seed=20270102+int(row['id'][1:]);random.Random(seed).shuffle(arms)
    result={k:infer(p,payload,128,seed) for k,p in arms}
    results.append(dict(id=row['id'],**result))
    (R/'raw.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf8')
    print('case',len(results),'of',len(order),flush=True)
rng=random.Random(9267);blind=[];key={}
for row in sorted(rows,key=lambda x:x['id']):
    result=next(r for r in results if r['id']==row['id'])
    variants=[('direct',result['direct']),('evidence',result['evidence'])];rng.shuffle(variants)
    for j,(arm,a) in enumerate(variants):
        tag=row['id']+'-'+str(j+1);key[tag]=arm
        blind.append(dict(tag=tag,case=row,answer=a['answer'],finish=a['finish']))
(R/'blind-results.json').write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding='utf8')
(R/'arm-key.json').write_text(json.dumps(key),encoding='utf8')
for arm in ('direct','evidence'):
    a=[r[arm] for r in results]
    print(arm,'median_ms',statistics.median(r['ms'] for r in a),'truncated',sum(r['finish']=='length' for r in a))
