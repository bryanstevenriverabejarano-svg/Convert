import json,pathlib,random,time,urllib.request
R=pathlib.Path(__file__).parent
rows=json.loads((R/"frozen.json").read_text(encoding="utf-8"))
SYSTEM="Responde en español en una frase breve usando exclusivamente las fuentes aportadas. Incluye los identificadores de las fuentes que sustentan la respuesta. Si no consta un dato, responde NO CONSTA sin inventarlo. Distingue ficción, plan, hecho y recibo de ejecución. No afirmes que ocurrió un cambio si falló."
jobs=[(r,k) for r in rows for k in ("baseline","diverse")];random.Random(823).shuffle(jobs)
raw=[]
for r,k in jobs:
 sources=r[k]
 prompt="Fuentes:\n"+"\n".join(f"{s['id']}: {s['text']}" for s in sources)+"\nPregunta: "+r["question"]
 body=dict(model="local",messages=[dict(role="system",content=SYSTEM),dict(role="user",content=prompt)],temperature=0,seed=20270102+r["id"],max_tokens=64,stream=False)
 t=time.perf_counter()
 with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"}),timeout=120) as v:obj=json.load(v)
 ch=obj["choices"][0]
 raw.append(dict(id=r["id"],arm=k,answer=(ch["message"].get("content") or "").strip(),finish=ch.get("finish_reason"),usage=obj.get("usage"),ms=round(1000*(time.perf_counter()-t))))
 (R/"raw.json").write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding="utf-8")
 print("completed",len(raw),"of",len(jobs),flush=True)
rng=random.Random(921);blind=[];key={}
for r in rows:
 rr=[a for a in raw if a["id"]==r["id"]];rng.shuffle(rr)
 for j,a in enumerate(rr):
    label=f"{r['id']}-{j+1}";key[label]=a["arm"]
    blind.append(dict(label=label,category=r["category"],question=r["question"],gold=r["gold"],required=r["required"],answer=a["answer"],finish=a["finish"]))
(R/"blind.json").write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding="utf-8")
(R/"key.json").write_text(json.dumps(key,indent=2),encoding="utf-8")
(R/"summary.json").write_text(json.dumps({"design":"paired reader E2B; 84 synthetic holdout probes; same token cap and seed, 4 maximum selected sources; no model policy accepted", "arms":{k:{"responses":sum(a["arm"]==k for a in raw),"truncated":sum(a["arm"]==k and a["finish"]=="length" for a in raw),"mean_ms":sum(a["ms"] for a in raw if a["arm"]==k)/len(rows),"mean_prompt_tokens":sum(a["usage"]["prompt_tokens"] for a in raw if a["arm"]==k)/len(rows)} for k in ("baseline","diverse")}},indent=2),encoding="utf-8")
