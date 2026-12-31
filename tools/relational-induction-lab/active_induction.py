import math,random,collections,itertools,json,time,statistics
from induction import apply

def init_demo(labels,depth,rng):
    start='s'; edges=[];cur=start
    for i in range(depth):
        nxt='n'+str(i)
        for r in labels:edges.append([cur,r,nxt])
        cur=nxt
    rng.shuffle(edges);return {'start':start,'edges':edges,'targets':[cur]}

def random_graph(labels,depth,rng,density):
    # layered DAG, independently generated; includes empty and ambiguous transitions.
    edges=[];prev=['s']; layers=[]
    for i in range(depth):
        cur=[f'L{i}-{j}' for j in range(rng.randint(2,5))];layers.append(cur)
        for a,b,r in itertools.product(prev,cur,labels):
            if rng.random()<density:edges.append([a,r,b])
        prev=cur
    rng.shuffle(edges);return {'start':'s','edges':edges}

def split_score(preds):
    counts=collections.Counter(preds);n=len(preds)
    return -sum(c/n*math.log2(c/n) for c in counts.values())

def consensus(hyp,graph):
    results={apply(graph,h) for h in hyp}
    return next(iter(results)) if len(results)==1 else None

def evaluate(seed,n=180,budget=3):
    rng=random.Random(seed);metrics={m:collections.Counter() for m in ['random','active']};elapsed={m:[] for m in metrics}
    for i in range(n):
        labels=[f'r{j}' for j in range(3+i%3)];depth=1+i%3;gold=tuple(rng.choice(labels) for _ in range(depth));initial=init_demo(labels,depth,rng);hyp=[h for k in range(1,4) for h in itertools.product(labels,repeat=k) if apply(initial,h)==frozenset(initial['targets'])]
        density=[.14,.28,.48][(i//3)%3]
        pool=[random_graph(labels,depth,rng,density) for _ in range(14)];held=[random_graph(labels,depth,rng,density) for _ in range(6)];
        # Freeze order once so both policies see same graphs and same actual oracle.
        rand_order=list(range(len(pool)));rng.shuffle(rand_order)
        # Memoize all predictions computed from input graphs, not oracle answers.
        pred=[{h: apply(g,h) for h in hyp} for g in pool]
        for mode,m in metrics.items():
            t=time.perf_counter();remaining=list(hyp);used=set()
            for k in range(budget):
                if len(remaining)==1:break
                if mode=='active':choice=max((j for j in range(len(pool)) if j not in used),key=lambda j:(split_score([pred[j][h] for h in remaining]),-j))
                else:choice=next(j for j in rand_order if j not in used)
                if mode=='active' and split_score([pred[choice][h] for h in remaining])<=0:break
                used.add(choice);answer=apply(pool[choice],gold);remaining=[h for h in remaining if pred[choice][h]==answer]
                assert gold in remaining
            m['queries']+=len(used);m['unique_rule']+=len(remaining)==1;m['survivors']+=len(remaining)
            for g in held:
                expected=apply(g,gold);actual=consensus(remaining,g)
                if actual is None:m['unresolved']+=1
                elif actual==expected:m['correct']+=1
                else:m['wrong']+=1
            elapsed[mode].append((time.perf_counter()-t)*1000)
    return {'seed':seed,'n':n,'heldout_predictions':n*6,'query_budget':budget,**{mode:{**m,'median_ms':statistics.median(elapsed[mode])} for mode,m in metrics.items()}}
if __name__=='__main__':print(json.dumps([evaluate(6191),evaluate(8274),evaluate(4991)],indent=2))