import json,itertools,random,time,sys,collections
from pathlib import Path

def apply(graph,seq):
    current={graph['start']}
    for rel in seq:
        current={b for a,r,b in graph['edges'] if a in current and r==rel}
    return frozenset(current)

def infer(demos,labels,rename,test,max_len=4,budget=4096):
    if len(labels)>8 or len(rename)!=len(labels) or set(rename)!=set(labels) or len(set(rename.values()))!=len(labels):
        return {'result':None,'reason':'invalid-schema','survivors':0}
    if not demos or any(len(d['edges'])>512 for d in demos+[test]):
        return {'result':None,'reason':'budget','survivors':0}
    if sum(len(labels)**i for i in range(1,max_len+1))>budget:
        return {'result':None,'reason':'budget','survivors':0}
    survivors=[]
    for k in range(1,max_len+1):
        for seq in itertools.product(labels,repeat=k):
            if all(apply(d,seq)==frozenset(d['targets']) for d in demos):survivors.append(seq)
    results={apply(test,[rename[r] for r in seq]) for seq in survivors}
    if not survivors:return {'result':None,'reason':'no-consistent-hypothesis','survivors':0}
    if len(results)!=1:return {'result':None,'reason':'hypothesis-disagreement','survivors':len(survivors)}
    targets=next(iter(results))
    if len(targets)!=1:return {'result':None,'reason':'ambiguous-or-absent-target','survivors':len(survivors)}
    return {'result':next(iter(targets)),'reason':'consensus','survivors':len(survivors)}

def evaluate_existing(path):
    groups=json.loads(Path(path).read_text(encoding='utf-8')); report={}
    for group,items in groups.items():
        c=collections.Counter();t=time.perf_counter()
        for x in items:
            y=infer(x['demos'],list(x['rename']),x['rename'],x['test']); gold=x['test']['targets']; expected=gold[0] if len(gold)==1 else None
            c['correct']+=y['result']==expected;c['wrong']+=y['result']!=expected and y['result'] is not None;c['abstain_positive']+=y['result'] is None and expected is not None;c[y['reason']]+=1
        report[group]={'n':len(items),**c,'ms':(time.perf_counter()-t)*1000}
    return report

def graph(rng,sequence,labels,case,distractors=5,reuse=False):
    prefix='X'+str(rng.randrange(1<<30))+'-';start=prefix+'s';edges=[];cur=start
    for i,rel in enumerate(sequence):
        nxt=prefix+str(i);edges.append([cur,rel,nxt]);cur=nxt
    target=cur
    if case=='ambiguous':
        curr=start
        for i,rel in enumerate(sequence):
            nxt=prefix+'other'+str(i);edges.append([curr,rel,nxt]);curr=nxt
        targets=[target,curr]
    elif case=='absent': edges.pop();targets=[]
    else:targets=[target]
    # Genuine structurally reachable distractors, disconnected from correct goal.
    for j in range(distractors):
        cur=start
        for i in range(rng.randrange(1,5)):
            nxt=prefix+'d'+str(j)+'-'+str(i); rel=rng.choice(labels)
            if i==0 and rel==sequence[0] and len(sequence)==1: rel=next(r for r in labels if r!=rel)
            edges.append([cur,rel,nxt]);cur=nxt
    # Gold target is defined by graph semantics, even when distractors accidentally duplicate path.
    rng.shuffle(edges);g={'edges':edges,'start':start};g['targets']=sorted(apply(g,sequence));return g

def random_trials(seed,n):
    rng=random.Random(seed); out=collections.Counter();bad=[]; t=time.perf_counter()
    for i in range(n):
        labels=[f'r{i}-{j}' for j in range(rng.randrange(3,7))]; mapped=[f'new{i}-{j}' for j in range(len(labels))];rng.shuffle(mapped); rename=dict(zip(labels,mapped)); rule=[rng.choice(labels) for _ in range(rng.randrange(1,5))]
        demos=[graph(rng,rule,labels,'unique') for _ in range(rng.randrange(2,5))]
        # Randomize labeling independently; same symbolic relation mapping is explicit.
        test=graph(rng,[rename[r] for r in rule],mapped,['unique','ambiguous','absent'][i%3]); gold=test['targets'];y=infer(demos,labels,rename,test)
        expected=gold[0] if len(gold)==1 else None
        out['correct']+=y['result']==expected;out['wrong']+=y['result'] is not None and y['result']!=expected;out['abstain_positive']+=y['result'] is None and expected is not None;out['positive']+=expected is not None;out[y['reason']]+=1
        if y['result'] is not None and y['result']!=expected:bad.append(i)
    return {'seed':seed,'n':n,**out,'wrong_cases':bad,'ms':(time.perf_counter()-t)*1000}

def challenge():
    # Both r and s explain examples but disagree on novel graph; abstain rather than choose arbitrary.
    demo={'start':'a','edges':[['a','r','b'],['a','s','b']],'targets':['b']}
    test={'start':'q','edges':[['q','new_r','x'],['q','new_s','y']]}
    x=infer([demo,demo],['r','s'],{'r':'new_r','s':'new_s'},test)
    assert x['result'] is None and x['reason']=='hypothesis-disagreement'
    test['edges'][1][2]='x'; x2=infer([demo,demo],['r','s'],{'r':'new_r','s':'new_s'},test)
    assert x2['result']=='x' and x2['survivors']==2
    contradictory={'start':'a','edges':[['a','r','b'],['a','s','b']],'targets':['missing']}
    x3=infer([demo,contradictory],['r','s'],{'r':'new_r','s':'new_s'},test)
    assert x3['result'] is None and x3['reason']=='no-consistent-hypothesis'
    x4=infer([demo],['r','s'],{'r':'new_r','s':'new_s'},test,max_len=8,budget=10)
    assert x4['reason']=='budget'
    x5=infer([demo],['r','s'],{'r':'new_r','s':'new_r'},test);assert x5['reason']=='invalid-schema'
    return '5/5 guarded cases'

if __name__=='__main__':
    print(json.dumps({'existing':evaluate_existing(sys.argv[1]),'random': [random_trials(711,240),random_trials(923,240)],'challenge':challenge()},indent=2))