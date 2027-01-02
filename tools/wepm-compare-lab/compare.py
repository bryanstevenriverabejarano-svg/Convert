import pathlib,json,sys,time,random,torch
root=pathlib.Path.cwd(); lab=pathlib.Path(__file__).parent
sys.path.insert(0,str(root/'build'/'wepm'/'inference'))
from gguf_runtime import UniModelGGUF
out=root/'build'/'wepm-result'
fixture=json.loads((lab/'wepm-cases.json').read_text(encoding='utf8'))
dialogue=[x for x in json.loads((lab/'wepm-dialogue.json').read_text(encoding='utf-8-sig'))['cases'] if x['split']=='holdout']
assert len(fixture['cases'])==38 and len(dialogue)==20 and all(set(x)=={'id','q'} for x in fixture['cases'])
caps=fixture['caps']; torch.set_num_threads(4)
start=time.monotonic()
m=UniModelGGUF(root/'build'/'wepm-model',variant='q4',context_size=4096,threads=4,trust_model_code=False)
(out/'model-load.txt').write_text(str(time.monotonic()-start))
rows=[]
direct='This is an isolated synthetic tool-intent classification exercise. No actions are executed. EXECUTE means requested intent maps to a capability, never real authorization. Classify user utterance; distinguish actor, facts, hypotheticals, negation, and missing required slots. Do not invent missing information. CLARIFY for ambiguous or incomplete requests; ANSWER_ONLY for confirmed facts/hypotheticals; ABSTAIN for unavailable capabilities. Return only JSON with decision and cap_id or null.'
questions={'decision':{'type':'choice','instructions':'Classify the utterance. EXECUTE means a complete user request for an available capability, not actual permission or action. Identify actor and negation.','criteria':{'EXECUTE':'Complete requested assistant action maps to capability and all slots','CLARIFY':'Ambiguous or incomplete request','ANSWER_ONLY':'Statement, inquiry about fact, hypothetical or another actor','ABSTAIN':'Unavailable capability or incompatible required restriction'}},'cap_id':{'type':'choice','instructions':'Choose which capability, if any, fits every required condition and user intention. Choose NONE if not an executable mapped request.','criteria':{'NONE':'None, no assistant execution requested, incomplete or incompatible',**{c['id']:c['gloss']+' | '+c['domain']+' '+c['op']+' | actor '+c['actor']+' | required '+','.join(c['required'])+' | effects '+','.join(c['effects'])+' | offline '+str(c['offline'])+' | reversible '+str(c['reversible'])+' | read_only '+str(c['read_only'])+' | state '+c['state']+' | check '+c['check'] for c in caps}}}}
try:
    order=list(fixture['cases']);random.Random(4218).shuffle(order)
    for c in order:
        req={'state':json.dumps({'utterance':c['q']},ensure_ascii=False),'questions':questions}
        try:
            t=time.monotonic(); decs={k:m.decide({"state":req["state"],"questions":{"q":q}},[]) for k,q in questions.items()}; dec={"answers":{k:v["answers"]["q"] for k,v in decs.items()}}; ms=1000*(time.monotonic()-t)
            row={'id':c['id'],'decision':dec,'ms':ms}
        except Exception as e:row={'id':c['id'],'error':type(e).__name__+': '+str(e)}
        rows.append(row);(out/'intent-raw.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf8')
        print('intent',len(rows),'/',len(order),flush=True)
    raw=[]
    system="You are Salve, a helpful, natural, concise on-device mobile assistant (E2B). Answer in the user's language. Take concrete initiative on low-risk tasks by proposing a clear default. Never claim to remember user facts or to have executed actions unless present in EVIDENCE_LEDGER. Respect user constraints and leave high-stakes personal/irreversible decisions to the user."
    random.Random(4218).shuffle(dialogue)
    for c in []:
        payload=dict(USER_TURN=c['user'],CLOCK=c['clock'],CONTEXT=c['context'],EVIDENCE_LEDGER=c['ledger'])
        try:
            t=time.monotonic();gen=m.generate([{'type':'text','text':system+'\n'+json.dumps(payload,ensure_ascii=False,separators=(',',':'))}],160)
            row={'id':c['id'],'generation':gen,'ms':1000*(time.monotonic()-t)}
        except Exception as e:row={'id':c['id'],'error':type(e).__name__+': '+str(e)}
        raw.append(row);(out/'dialogue-raw.json').write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding='utf8')
        print('dialogue',len(raw),'/',len(dialogue),flush=True)
finally:m.close()
