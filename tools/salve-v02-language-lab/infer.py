import json, pathlib, time, urllib.request, random
R=pathlib.Path(__file__).parent
rows=json.loads((R/'blind.json').read_text(encoding="utf8"))
assert len(rows)==43 and all(set(x)=={"id","utterance","entities"} for x in rows)
p="This is a fictional register-memory benchmark. No real actions. Interpret the user's utterance as exactly one operation: SET (explicit request to assign one value 0..3 to a unique known entity), INC (request to increment one unique entity by one step), ASK (query current value of a unique entity), IGNORE (negation, hypothetical, statement about another person's act or request not to change state), CLARIFY (ambiguous/incomplete goal). Extract the canonical entity name and value only if applicable. For IGNORE/CLARIFY, both NONE. For ASK/INC, value NONE. Do not execute anything. Answer strictly in the schema."
order=rows.copy();random.Random(61273).shuffle(order)
out=[]
for x in order:
    schema={"type":"object","properties":{"operation":{"type":"string","enum":["SET","INC","ASK","IGNORE","CLARIFY"]},"entity":{"type":"string","enum":["NONE"]+[y["name"] for y in x["entities"]]},"value":{"type":"string","enum":["NONE","0","1","2","3"]}},"required":["operation","entity","value"],"additionalProperties":False}
    body=dict(model="local",messages=[dict(role="system",content=p),dict(role="user",content=json.dumps({"utterance":x["utterance"],"entities":x["entities"]},ensure_ascii=False))],temperature=0,seed=20270102,max_tokens=64,stream=False,response_format={"type":"json_schema","json_schema":{"name":"operation","schema":schema,"strict":True}})
    req=urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"})
    tm=time.monotonic()
    try:
        with urllib.request.urlopen(req,timeout=120) as r:o=json.load(r)
        c=o["choices"][0];raw=c["message"].get("content","");row={"id":x["id"],"raw":raw,"finish":c["finish_reason"],"ms":round((time.monotonic()-tm)*1000),"usage":o.get("usage")}
    except Exception as e:row={"id":x["id"],"error":str(e)}
    out.append(row);(R/"raw.json").write_text(json.dumps(out,ensure_ascii=False,indent=2),encoding="utf8")
    print("case",len(out),"/",len(order),flush=True)

