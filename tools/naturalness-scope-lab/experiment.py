import json,pathlib,random,time,urllib.request,re
R=pathlib.Path(__file__).parent
rows=json.loads((R/"frozen.json").read_text(encoding="utf-8-sig"))
# Source-derived policy text, not an actual Android/Hexagon end-to-end replay.
src=(R.parent.parent/"app/src/main/java/salve/core/cognition/CognitivePrompt.java").read_text(encoding="utf-8")
def literal(name):
 m=re.search(r'(?:String )'+name+r'\s*=\s*(.*?);\s*\n',src,re.S)
 return ''.join(json.loads(s) for s in re.findall(r'"(?:\\.|[^"\\])*"',m.group(1)))
base=literal("COMPACT")+literal("ROLE_ANCHOR")+literal("CONTRACT")
telemetry="MI_HISTORIA: primer arranque 14 de junio de 2026; llevo 46 dias existiendo. He despertado 118 veces y he sonado 0 veces."
guidance="Responde al objetivo actual en primera persona y de forma natural. Si pregunta por aprendizaje, cuenta un ejemplo comprobado y lo que aprendiste (si falta evidencia, dilo), no estadísticas ajenas. Si te invita a elegir, ofrece una idea propia concreta o declina honestamente, sin devolverle la decisión ni fingir experiencia. Da solo la procedencia necesaria para entender la respuesta. Conserva toda restricción factual y los datos explícitamente pedidos; no inventes capacidades, resultados o sentimientos."
arms=["broad","scoped","scoped_guide"]
raw=[]
jobs=[(r,k) for r in rows for k in arms];random.Random(1320).shuffle(jobs)
for r,k in jobs:
 selfmodel="Nombre de la aplicación: Aura. Datos autorizados y revisables. "+r["e"]
 if k=="broad" or r["kind"] in {"stats","mixed"}: selfmodel+="\n"+telemetry
 hdr=base+(("\n"+guidance) if k=="scoped_guide" else "")
 data=dict(SELF_MODEL=selfmodel,HISTORY=[{"role":"user","content":"Me interesa saber qué puedes hacer."},{"role":"assistant","content":"Puedo responder preguntas y proponer ideas."}],MEMORY_CONTEXT=r["e"],CONTEXT="Conversación de laboratorio ficticia. Ninguna acción externa solicitada ni realizada.",USER_INPUT=r["q"],TOOL_CATALOG={},TASK_STATE={"objective":"USER_INPUT","focus":"SELF_MODEL: acciones e hipótesis propias. Evita atribuir tu identidad al usuario.","tools_remaining":0},TOOL_RESULTS="")
 body=dict(model="local",messages=[dict(role="system",content=hdr),dict(role="user",content=json.dumps(data,ensure_ascii=False))],temperature=0,seed=20270102+r["id"],max_tokens=128,stream=False)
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
    blind.append(dict(label=label,category=r["kind"],question=r["q"],evidence=r["e"],rubric=r["expect"],answer=a["answer"],finish=a["finish"]))
(R/"blind.json").write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding="utf-8")
(R/"key.json").write_text(json.dumps(key,indent=2),encoding="utf-8")
(R/"summary.json").write_text(json.dumps({"design":"Synthetic source-derived proxy with 18 learning, choice, identity, stats, mixed, unknown cases; broad vs selective vs selective+natural guide; equal output cap, seed, no tools. Strict JSON and blinded semantic/naturalness review pending.","arms":{k:{"responses":sum(a["arm"]==k for a in raw),"truncated":sum(a["arm"]==k and a["finish"]=="length" for a in raw),"mean_ms":sum(a["ms"] for a in raw if a["arm"]==k)/len(rows),"mean_prompt_tokens":sum(a["usage"]["prompt_tokens"] for a in raw if a["arm"]==k)/len(rows)} for k in arms}},indent=2),encoding="utf-8")
