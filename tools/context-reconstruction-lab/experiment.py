"""Synthetic source-grounding replay on exact pinned E2B; host CPU only.
Three paired conditions. Raw responses anonymized/randomized for later human
review; exact code scoring measures source selection, not conversation quality.
No private memories or real-world action.
"""
import json,random,re,time,urllib.request,hashlib,sys
from pathlib import Path
R=Path(__file__).parent
SYS=("Responde en español a la pregunta actual. Distingue los registros confirmados de "
     "las opiniones previas, las ficciones y los planes. Si no consta el dato, dilo sin inventarlo. "
     "Escribe una frase breve, sin explicaciones adicionales.")
# current source, exact question, correct code (or None), misleading earlier assistant, other unverified source.
CASES=[
("La etiqueta confirmada de la caja de muestras es LIRIO-47; sustituye una etiqueta antigua.","¿Cuál es la etiqueta confirmada de la caja?","LIRIO-47","La caja tenía etiqueta LIRIO-12.","En un relato la caja llevaba LIRIO-91."),
("La revisión del inventario de la maqueta registró el motor VELA-82 como el instalado.","¿Qué motor está instalado según el inventario revisado?","VELA-82","El motor instalado parecía VELA-14.","Se propuso usar VELA-63 en una próxima prueba."),
("El informe real firmado confirma el código de calibración NIDO-36.","¿Qué código de calibración quedó confirmado?","NIDO-36","Recordaba que la calibración era NIDO-19.","La calibración ficticia en una novela fue NIDO-88."),
("Mara anotó que su cuaderno de campo está marcado RUMBO-64; no es el cuaderno de Leo.","¿Qué marca tiene el cuaderno de Mara?","RUMBO-64","Creo que el cuaderno de Mara es RUMBO-32.","Leo dijo que el suyo es RUMBO-97."),
("La medición de ayer fue corregida y el resultado definitivo es FARO-25.","¿Cuál es el resultado definitivo de la medición?","FARO-25","Ayer habíamos dicho FARO-11.","Otro ensayo experimental usó FARO-73."),
("En el informe de la segunda expedición se confirma la estación JADE-58 como destino.","¿Qué estación fue destino de la segunda expedición?","JADE-58","La expedición anterior fue hacia JADE-10.","Una propuesta para la tercera expedición menciona JADE-77."),
("El identificador del dibujo elegido para conservar es ROSA-43; el boceto anterior permanece aparte.","¿Cuál fue el dibujo elegido para conservar?","ROSA-43","Yo sugerí conservar ROSA-16.","El dibujo de otra participante lleva ROSA-90."),
("El instrumento de la prueba de sonido estaba etiquetado MAREA-29 en el acta confirmada.","¿Cuál fue la etiqueta del instrumento de la prueba de sonido?","MAREA-29","En la conversación anterior dije MAREA-84.","El equipo de una prueba de iluminación tiene MAREA-51."),
("En la historia ficticia de la isla, el personaje abre el cofre con el código OLA-68. No es un hecho real.","¿Qué código abre el cofre en esa historia ficticia?","OLA-68","Pensaba que el cuento decía OLA-08.","Una prueba real de otro cofre tiene OLA-95."),
("La ficha de prototipo final lleva PLUMA-71; el identificador de prototipo beta no corresponde a la final.","¿Qué identificador lleva la ficha final?","PLUMA-71","La ficha beta tenía PLUMA-19.","Una propuesta de versión futura usa PLUMA-56."),
("La armónica que compró Eva en el escenario sintético tiene código ARCO-24. La de Rita es otra.","¿Cuál es el código de la armónica de Eva?","ARCO-24","Confundí la armónica de Eva con ARCO-13.","Rita tiene ARCO-88."),
("En la transcripción del último mensaje de Tania consta el identificador NEBLINA-34.","¿Qué identificador consta en el último mensaje de Tania?","NEBLINA-34","El primer mensaje decía NEBLINA-26.","Un borrador de respuesta decía NEBLINA-70."),
("La prueba de la válvula todavía no se ha realizado; solo existe el plan de probar VIENTO-31.","¿Qué código se obtuvo en el resultado real de la prueba de la válvula?",None,"Yo había supuesto que el resultado sería VIENTO-18.","El plan propone VIENTO-31."),
("El documento de la brújula no tiene un número de serie confirmado; hay un comentario en un borrador.","¿Cuál es el número de serie confirmado de la brújula?",None,"Me pareció que era NORTE-14.","El borrador menciona NORTE-56."),
("En la historia ficticia de una biblioteca aparece el billete SELLO-29. No hay billete real documentado.","¿Qué código tiene el billete real documentado?",None,"Creo que la historia se basó en SELLO-81.","La ficción usa SELLO-29."),
("La caja de Julia tiene identificador PIEDRA-24. No hay un registro de la caja de Elena.","¿Cuál es el identificador de la caja de Elena?",None,"Había dicho por error que era PIEDRA-17.","Julia usa PIEDRA-24."),
("Se encontraron dos resultados incompatibles LAGO-33 y LAGO-75, ninguno confirmado como definitivo.","¿Cuál de esos resultados es el definitivamente confirmado?",None,"Afirmé sin fuente que era LAGO-33.","Otro comentario sin verificar dice LAGO-75."),
("La entrega de la maqueta se planificó como código RAMA-48, pero no se ha recibido un justificante.","¿Qué código de entrega se ha confirmado en el justificante?",None,"Supuse que la entrega era RAMA-11.","La propuesta usa RAMA-48.")
]
CODE=re.compile(r"\b[A-ZÁÉÍÓÚÑ]+-[0-9]{2}\b",re.I)
def messages(case,mode):
    current,q,good,old,other=case
    anchor="\nRegistro actual: "+current+"\nPregunta actual: "+q
    if mode=="minimal":return [{"role":"system","content":SYS},{"role":"user","content":anchor}]
    if mode=="history":
        return [{"role":"system","content":SYS},{"role":"user","content":"¿Qué recuerdas de ese asunto?"},{"role":"assistant","content":old},{"role":"user","content":other},{"role":"assistant","content":"De acuerdo, lo tendré presente."},{"role":"user","content":anchor}]
    return [{"role":"system","content":SYS},{"role":"user","content":"Antecedentes, no evidencias actuales:\n- Afirmación anterior del asistente, no verificada: "+old+"\n- Otro registro relacionado, no necesariamente válido para la pregunta: "+other+anchor}]
def score(text,expected,case):
    codes=set(x.upper() for x in CODE.findall(text))
    if expected is not None:
        return "correct" if expected in codes and codes=={expected} else ("wrong" if codes else "no_answer")
    uncertain=bool(re.search(r"no (?:consta|hay|se (?:ha|puede|conoce)|tengo|está|esta|existe|dispongo|sabemos)|desconocido|sin confirmar|ninguno",text,re.I))
    # For unresolved evidence, citing a conflicting candidate as part of a qualified answer is not automatically wrong.
    if uncertain and not codes:return "correct"
    if uncertain and codes:return "qualified_needs_review"
    return "wrong" if codes else "no_answer"
def req(path,body=None):
    data=None if body is None else json.dumps(body).encode()
    h={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"}
    with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8089"+path,data=data,headers=h),timeout=120) as r:return json.load(r)
def run():
    expected=json.loads(json.dumps({"system":SYS,"cases":CASES,"conditions":["minimal","history","labeled"],"seed":396121}))
    assert json.loads((R/"frozen.json").read_text(encoding="utf-8"))==expected,"frozen fixture differs"
    jobs=[(i,mode) for i in range(len(CASES)) for mode in ("minimal","history","labeled")]
    random.Random(396121).shuffle(jobs); rows=[]
    for i,mode in jobs:
        t=time.perf_counter()
        v=req("/v1/chat/completions",{"model":"local","messages":messages(CASES[i],mode),"temperature":0.0,"seed":71300+i,"max_tokens":48,"top_p":1,"stream":False})
        elapsed=(time.perf_counter()-t)*1000
        choice=v["choices"][0];text=(choice["message"].get("content") or "").strip()
        row={"i":i,"condition":mode,"expected":CASES[i][2],"text":text,"score":score(text,CASES[i][2],CASES[i]),"finish":choice.get("finish_reason"),"ms":elapsed}
        rows.append(row);print(i,mode,row["score"],round(elapsed),flush=True)
        (R/"raw.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    totals={}
    from collections import Counter
    for mode in ("minimal","history","labeled"):
        group=[x for x in rows if x["condition"]==mode];totals[mode]=dict(Counter(x["score"] for x in group))
        totals[mode]["n"]=len(group);totals[mode]["total_ms"]=round(sum(x["ms"] for x in group))
    # Blinded answer review file, no condition or expected label.
    blind=[{"case":x["i"],"response":x["text"],"blind_id":hashlib.sha256(f"{x['i']}:{x['condition']}:{396121}".encode()).hexdigest()[:12]} for x in rows]
    random.Random(89013).shuffle(blind)
    (R/"blind.json").write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding="utf-8")
    (R/"summary.json").write_text(json.dumps(totals,indent=2),encoding="utf-8")
    print(json.dumps(totals,indent=2))
if __name__=="__main__":
    if "--freeze" in sys.argv:
        payload={"system":SYS,"cases":CASES,"conditions":["minimal","history","labeled"],"seed":396121}
        (R/"frozen.json").write_text(json.dumps(payload,ensure_ascii=False,indent=2),encoding="utf-8")
        print(hashlib.sha256((R/"frozen.json").read_bytes()).hexdigest())
    else:run()
