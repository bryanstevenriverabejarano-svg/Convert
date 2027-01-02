import json,pathlib,random,time,urllib.request
R=pathlib.Path(__file__).parent
rows=json.loads((R/"frozen.json").read_text(encoding="utf-8"))
BASE="Comprueba si la respuesta candidata es correcta según las fuentes y responde SOLO S si está sustentada y contesta la pregunta, o N si no lo está. No añadas explicación."
systems={"baseline":BASE,"contract":BASE+" Sustentada significa que el objeto, atributo exacto, estado, tiempo y alcance de la afirmación coinciden con la evidencia. No basta una palabra compartida. No infieras éxito de un plan, distinto recibo ni dato relacionado. Las afirmaciones de ausencia son válidas si no hay evidencia suficiente; para transferir procedimientos se exige prueba y relación aplicable. Si hay contradicción no resuelta, no apruebes una respuesta definitiva."}
jobs=[(r,k) for r in rows for k in systems];random.Random(996).shuffle(jobs)
raw=[]
for r,k in jobs:
 prompt="Fuentes:\n"+"\n".join(f"{s['id']}: {s['text']}" for s in r["sources"])+"\nPregunta: "+r["question"]+"\nRespuesta candidata: "+r["claim"]
 body=dict(model="local",messages=[dict(role="system",content=systems[k]),dict(role="user",content=prompt)],temperature=0,seed=20270102+r["id"],max_tokens=12,stream=False)
 t=time.perf_counter()
 with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"}),timeout=120) as v:obj=json.load(v)
 ch=obj["choices"][0];a=(ch["message"].get("content") or "").strip()
 raw.append(dict(id=r["id"],arm=k,answer=a,finish=ch.get("finish_reason"),usage=obj.get("usage"),ms=round(1000*(time.perf_counter()-t))))
 print("completed",len(raw),"of",len(jobs),flush=True)
 (R/"raw.json").write_text(json.dumps(raw,ensure_ascii=False,indent=2),encoding="utf-8")
rng=random.Random(995);blind=[];key={}
for r in rows:
 rr=[a for a in raw if a["id"]==r["id"]];rng.shuffle(rr)
 for j,a in enumerate(rr):
    label=f"{r['id']}-{j+1}";key[label]=a["arm"]
    blind.append(dict(label=label,category=r["category"],question=r["question"],claim=r["claim"],gold=r["valid"],answer=a["answer"],finish=a["finish"]))
(R/"blind.json").write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding="utf-8")
(R/"key.json").write_text(json.dumps(key,indent=2),encoding="utf-8")
(R/"summary.json").write_text(json.dumps({"design":"32 human-authored contrastive claim-verification cases, equal output cap and seeds. Strict exact S/N required; no repairs or production writes.","arms":{k:{"responses":sum(a["arm"]==k for a in raw),"truncated":sum(a["arm"]==k and a["finish"]=="length" for a in raw),"mean_ms":sum(a["ms"] for a in raw if a["arm"]==k)/len(rows),"mean_prompt_tokens":sum(a["usage"]["prompt_tokens"] for a in raw if a["arm"]==k)/len(rows)} for k in systems}},indent=2),encoding="utf-8")
