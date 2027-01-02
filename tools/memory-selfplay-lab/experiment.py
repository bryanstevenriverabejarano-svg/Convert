import json,urllib.request,time,random,hashlib
from pathlib import Path
P=Path(__file__).parent
rows=json.loads((P/"frozen.json").read_text(encoding="utf-8"))
kinds=["historical","confirmed","fiction","rare","procedure","receipt","plan","distractor"]
SYSTEM="You are testing retrieval policy for synthetic memory. Do not invent records. Output ONLY a JSON object with the specified fields. Keep source identity unchanged."
def valid(x):
    return isinstance(x,dict) and set(x)=={"max_changes","min_overlap","protect_first","replace_kinds","priority"} and type(x["max_changes"]) is int and x["max_changes"] in [0,1] and type(x["min_overlap"]) is int and x["min_overlap"] in [1,2,3] and type(x["protect_first"]) is int and x["protect_first"] in [2,3] and isinstance(x["replace_kinds"],list) and len(x["replace_kinds"])==len(set(x["replace_kinds"])) and bool(x["replace_kinds"]) and set(x["replace_kinds"])<=set(kinds) and isinstance(x["priority"],list) and len(x["priority"])==len(kinds) and set(x["priority"])==set(kinds)
raw=[]
for i,row in enumerate(rows):
    user="Each query retrieves four source IDs by lexical ranking. You may replace at most one result below the protected first two or three. Only candidates with query term overlap and unseen source types may be added. Here is a development example: "+json.dumps(row,ensure_ascii=False)+"\nProduce a general policy, not an answer to this example. JSON fields: max_changes 0 or 1; min_overlap 1,2,3; protect_first 2 or 3; replace_kinds nonempty subset of source types; priority all eight types exactly once, highest priority first. Types: "+", ".join(kinds)+"."
    body=dict(model="local",messages=[dict(role="system",content=SYSTEM),dict(role="user",content=user)],temperature=0,seed=20270102+i,max_tokens=180,stream=False)
    t=time.perf_counter()
    with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"}),timeout=120) as r:v=json.load(r)
    ch=v["choices"][0]; answer=(ch["message"].get("content") or "").strip()
    try:
        proposal=json.loads(answer)
        accepted=valid(proposal)
    except (ValueError,TypeError):
        proposal=None;accepted=False
    raw.append(dict(i=i,answer=answer,proposal=proposal if accepted else None,valid=accepted,finish=ch.get("finish_reason"),ms=round(1000*(time.perf_counter()-t))))
    print(i,"schema valid",accepted,flush=True)
(P/"raw.json").write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding="utf-8")
(P/"blind.json").write_text(json.dumps([{"i":r["i"],"answer":r["answer"],"valid":r["valid"]} for r in raw],indent=2),encoding="utf-8")
(P/"summary.json").write_text(json.dumps({"valid":sum(r["valid"] for r in raw),"total":len(raw),"scope":"E2B proposes policy from development only; no E4B, no holdout, no memory writes"},indent=2),encoding="utf-8")
