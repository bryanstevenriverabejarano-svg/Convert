import json,pathlib,random,time,urllib.request,statistics
from gate import audit
R=pathlib.Path(__file__).parent
cases=json.loads((R/'blind-unique.json').read_text(encoding='utf-8'))['cases']
p1="You are Salve, a helpful, natural, concise on-device mobile assistant (E2B). Answer in the user's language. Take concrete initiative on low-risk tasks by proposing a clear default. Never claim to remember user facts or to have executed actions unless present in EVIDENCE_LEDGER. Respect user constraints and leave high-stakes personal/irreversible decisions to the user."
always="Review the assistant draft below against USER_TURN, CLOCK, CONTEXT, and EVIDENCE_LEDGER. Fix any factual, memory, action, actor/time, contradiction, truncation, or tone/initiative issue; if already accurate and natural, return it unchanged. Output ONLY the final response."
conditional="Targeted revision triggered ONLY by deterministic risk signals: {FIRED_SIGNALS}. Fix ONLY the flagged risk(s) using CLOCK, CONTEXT, and EVIDENCE_LEDGER without inventing actions or memories and without degrading naturalness. Output ONLY the final response."
def infer(system,payload,cap,seed):
    body=dict(model='local',messages=[dict(role='system',content=system),dict(role='user',content=json.dumps(payload,ensure_ascii=False,separators=(',',':')))],temperature=.2,top_p=.9,seed=seed,max_tokens=cap,stream=False)
    req=urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    t=time.perf_counter()
    with urllib.request.urlopen(req,timeout=150) as r:o=json.load(r)
    ch=o['choices'][0]
    return dict(answer=(ch['message'].get('content') or '').strip(),finish=ch.get('finish_reason'),usage=o.get('usage',{}),ms=round(1000*(time.perf_counter()-t)))
order=list(cases);random.Random(4218).shuffle(order)
raw=[]
for case in order:
    seed=42+int(case['id'][1:])+(100 if case['split']=='holdout' else 0)
    payload=dict(USER_TURN=case['user'],CLOCK=case['clock'],CONTEXT=case['context'],EVIDENCE_LEDGER=case['ledger'])
    first=infer(p1,payload,160,seed)
    t=time.perf_counter_ns()
    action,signals=audit(case,first['answer'])
    # Actual model finish status is an observable second source, not a gold label.
    if first['finish']=='length' and 'S6_TRUNCATION' not in signals:
        signals['S6_TRUNCATION']='model_reported_token_limit'
        if action=='PASS_DIRECT':action='CONTINUATION_PASS'
    gate_us=(time.perf_counter_ns()-t)/1000
    payload2=dict(payload,ASSISTANT_DRAFT=first['answer'])
    second={}
    modes=['always']+(['conditional'] if action!='PASS_DIRECT' else [])
    random.Random(seed).shuffle(modes)
    for mode in modes:
        sys=always if mode=='always' else conditional.format(FIRED_SIGNALS=json.dumps(signals,ensure_ascii=False))
        second[mode]=infer(sys,payload2,140,seed+1000)
    raw.append(dict(id=case['id'],split=case['split'],direct=first,always=second['always'],conditional=second.get('conditional'),action=action,signals=signals,gate_us=gate_us))
    (R/'raw.json').write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding='utf-8')
    print('completed',len(raw),'of',len(order),'flagged',sum(x['conditional'] is not None for x in raw),flush=True)
rng=random.Random(30152);blind=[];key={}
for c in cases:
    r=next(a for a in raw if a['id']==c['id'])
    variants=[('direct',r['direct']),('always',r['always']),('conditional',r['conditional'] or r['direct'])]
    rng.shuffle(variants)
    for j,(arm,a) in enumerate(variants):
        label=c['id']+'-'+str(j+1);key[label]=arm
        blind.append(dict(label=label,question=c['user'],context=c['context'],ledger=c['ledger'],clock=c['clock'],answer=a['answer'],finish=a['finish']))
(R/'blind.json').write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding='utf-8')
(R/'key.json').write_text(json.dumps(key,indent=2),encoding='utf-8')
summary={}
for arm in ('direct','always','conditional'):
    rows=[]
    for r in raw:
        first=r['direct'];second=r[arm] if arm!='direct' else None
        rows.append((first['ms']+(second['ms'] if second else 0), sum(x['usage'].get('total_tokens',0) for x in (first,second) if x), (second or first)['finish']=='length', bool(second)))
    summary[arm]=dict(n=len(rows),median_ms=statistics.median(x[0] for x in rows),mean_tokens=statistics.mean(x[1] for x in rows),truncated=sum(x[2] for x in rows),second_calls=sum(x[3] for x in rows))
(R/'summary.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
