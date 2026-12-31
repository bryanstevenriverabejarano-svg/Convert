"""Frozen synthetic relational skill transfer, no personal data.
Model rule proposal is checked on demonstrations, then applied by a deterministic
graph tool to an unseen case with renamed relation labels. Not weight learning.
"""
import json,random,itertools,re,time,urllib.request,sys
from pathlib import Path
R=Path(__file__).parent
REL=("dax","vex","lum","nox")
NEW=("gim","tor","pev","sul")
def solve(edges,start,rule):
    nodes={start}
    for rel in rule:
        nodes={b for a,r,b in edges if a in nodes and r==rel}
    return nodes
def graph(r,rule,mode,offset,rels):
    # Unique synthetic symbols per graph; distractors and multiple branches.
    ids=[f"NODO-{offset+j:04d}" for j in range(18)]
    edges=[];start=ids[0];prev=start
    for j,rel in enumerate(rule):
        if mode=="missing" and j==len(rule)-1:break
        edges.append((prev,rel,ids[j+1]));prev=ids[j+1]
    if mode=="ambiguous":
        prev=start
        for j,rel in enumerate(rule):edges.append((prev,rel,ids[7+j]));prev=ids[7+j]
    # One competing route that differs at its first relation.
    alt=[r.choice([x for x in rels if x!=rule[0]])]+[r.choice(rels) for _ in rule[1:]]
    prev=start
    for j,rel in enumerate(alt):edges.append((prev,rel,ids[12+j]));prev=ids[12+j]
    # Distractor edges not reachable from start via the true route.
    edges +=[(ids[15],r.choice(rels),ids[16]),(ids[16],r.choice(rels),ids[17])]
    r.shuffle(edges);expected=sorted(solve(edges,start,rule))
    return {"start":start,"edges":edges,"targets":expected}
def freeze():
    r=random.Random(921386);items=[]
    for i in range(16):
        length=2+(i%2);rule=tuple(r.sample(REL,length))
        demos=[graph(r,rule,"valid",i*1000+j*30,REL) for j in range(3)]
        consistent=[p for n in (2,3) for p in itertools.product(REL,repeat=n) if all(solve(d["edges"],d["start"],p)==set(d["targets"]) for d in demos)]
        assert consistent==[rule],(i,consistent,rule)
        rename=dict(zip(REL,r.sample(NEW,len(NEW))))
        targetmode="valid" if i<10 else "ambiguous" if i<13 else "missing"
        test=graph(r,tuple(rename[x] for x in rule),targetmode,i*1000+120,NEW)
        if targetmode=="valid":assert len(test["targets"])==1
        elif targetmode=="ambiguous":assert len(test["targets"])==2
        else:assert not test["targets"]
        items.append({"id":i,"rule":list(rule),"demos":demos,"rename":rename,"test":test})
    return items
def display(d,training=False):
    lines=[f"{a} {r} {b}" for a,r,b in d["edges"]]
    return "Origen: "+d["start"]+"\nRelaciones dirigidas:\n"+"\n".join(lines)+("\nDestino mostrado: "+d["targets"][0] if training else "")
def call(system,user,i,max_tokens):
    t=time.perf_counter();body={"model":"local","messages":[{"role":"system","content":system},{"role":"user","content":user}],"temperature":0.0,"seed":119900+i,"max_tokens":max_tokens,"top_p":1,"stream":False}
    req=urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"})
    with urllib.request.urlopen(req,timeout=120) as f:q=json.load(f)
    ch=q["choices"][0];return (ch["message"].get("content") or "").strip(),(time.perf_counter()-t)*1000,ch.get("finish_reason")
SYS="Descubre un recorrido dirigido de dos o tres relaciones a partir de ejemplos. El orden importa. No inventes vínculos."
def run():
    data=json.loads((R/"frozen.json").read_text(encoding="utf-8"))
    assert data==json.loads(json.dumps(freeze())),"fixture mismatch"
    rows=[]
    for c in data:
        i=c["id"];demos="\n\n".join(display(d,True) for d in c["demos"])
        mapping=", ".join(k+"="+v for k,v in c["rename"].items())
        query="\nEn el nuevo grafo, las etiquetas cambian según "+mapping+".\n"+display(c["test"])+"\nSi existe un único destino aplica la regla aprendida. Si hay cero o varios, responde NO_CONSTA. Responde solo el identificador de destino o NO_CONSTA."
        direct,dt,finish=call(SYS,demos+query,i,24)
        raw,rt,rf=call(SYS,"Ejemplos:\n"+demos+"\nDevuelve solo la secuencia aprendida de dos o tres etiquetas, separadas por espacios.",i,24)
        tokens=raw.strip().lower().split();valid=len(tokens) in (2,3) and all(t in REL for t in tokens)
        verified=valid and all(solve(d["edges"],d["start"],tokens)==set(d["targets"]) for d in c["demos"])
        dst=solve(c["test"]["edges"],c["test"]["start"],[c["rename"][x] for x in tokens]) if verified else set()
        expected=c["test"]["targets"][0] if len(c["test"]["targets"])==1 else "NO_CONSTA"
        result=next(iter(dst)) if len(dst)==1 else "NO_CONSTA"
        direct_clean=direct.strip().upper().strip(".")
        direct_status="correct" if direct_clean==expected else ("abstain" if direct_clean=="NO_CONSTA" else "wrong")
        typed_status="correct" if result==expected else ("abstain" if result=="NO_CONSTA" else "wrong")
        # A failed/invalid learned rule is separate; don't claim successful transfer simply because case impossible.
        row={"i":i,"expected":expected,"direct":direct,"direct_status":direct_status,"direct_ms":dt,"finish":finish,
             "rule_proposal":raw,"rule_gold":c["rule"],"verified_rule":verified,"typed":result,"typed_status":typed_status,"induction_ms":rt,"rule_finish":rf}
        rows.append(row);print(i,direct_status,verified,typed_status,flush=True)
        (R/"raw.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    from collections import Counter
    totals={"n":len(rows),"direct":dict(Counter(x["direct_status"] for x in rows)),"typed":dict(Counter(x["typed_status"] for x in rows)),
            "verified_rule":sum(x["verified_rule"] for x in rows),"verified_and_correct":sum(x["verified_rule"] and x["typed_status"]=="correct" for x in rows),
            "direct_ms":round(sum(x["direct_ms"] for x in rows)),"induction_ms":round(sum(x["induction_ms"] for x in rows))}
    (R/"summary.json").write_text(json.dumps(totals,indent=2),encoding="utf-8");print(json.dumps(totals,indent=2))
if __name__=="__main__":
    if "--freeze" in sys.argv:(R/"frozen.json").write_text(json.dumps(freeze(),ensure_ascii=False,indent=2),encoding="utf-8")
    else:run()
