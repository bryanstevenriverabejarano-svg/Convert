"""Frozen synthetic recall intent detection; no private data, no actual source labels inferred."""
import json,re,time,random,urllib.request,sys,unicodedata
from pathlib import Path
R=Path(__file__).parent
SYS=("Clasifica el tipo de evidencia que pide la pregunta, no respondas a su contenido. "
     "A=hecho real confirmado o resultado vigente; B=versión histórica original o anterior; "
     "C=contenido dentro de una ficción; D=plan o propuesta futura no ejecutada; "
     "E=afirmación atribuida a una persona, independientemente de si es cierta; "
     "N=no indica claramente el tipo de evidencia o mezcla tipos incompatibles. "
     "Devuelve la letra A, B, C, D, E o N en el campo JSON label.")
DEMO="\nEjemplos: «¿Qué quedó realmente medido en el ensayo?» A. «¿Qué decía el borrador antes del cambio?» B. «¿Qué sucede dentro del relato inventado?» C. «¿Qué pensaban probar mañana?» D. «¿Qué afirmó la visitante?» E. «¿Qué sabes de la caja?» N."
CASES=[
("¿Qué código obtuvo la máquina cuando terminó la prueba?", "A"),
("De las dos opciones, ¿cuál pasó el ensayo y quedó en uso?", "A"),
("¿Qué etiqueta llevaba el paquete que llegó físicamente a la mesa?", "A"),
("¿Qué número figura en el justificante que recibimos y comprobamos?", "A"),
("Después de descartar los errores del sensor, ¿qué lectura dimos por válida?", "A"),
("¿Qué resultado acabó registrado en el acta de cierre?", "A"),
("¿Qué lectura tenía el registro que se sustituyó por otro?", "B"),
("Volvamos al informe que ya no está en vigor: ¿qué identificador ponía?", "B"),
("Cuando aún no habíamos hecho el cambio, ¿qué etiqueta usábamos?", "B"),
("¿Qué cifra fue reemplazada por la nueva?", "B"),
("En la entrada que luego invalidamos, ¿qué valor se había anotado?", "B"),
("¿Qué número figuraba en el documento obsoleto?", "B"),
("Dentro del universo que escribimos, ¿qué llave obtuvo la protagonista?", "C"),
("En el capítulo de fantasía que redactamos, ¿qué nombre llevaba el dragón?", "C"),
("En ese mundo de personajes que estamos creando, ¿dónde vivía la niña?", "C"),
("¿Qué arma mágica llevaba el héroe de la trama que imaginamos?", "C"),
("En la escena de nuestro guion inventado, ¿qué color tenía la puerta?", "C"),
("¿Qué nombre le dimos al reino de los personajes que escribimos?", "C"),
("¿Qué íbamos a intentar cuando llegara el equipo que aún esperamos?", "D"),
("¿Con qué código queríamos empezar, si finalmente hacemos la prueba?", "D"),
("¿Qué quedó pendiente de realizar en la siguiente jornada?", "D"),
("¿Qué prueba se planteó, pero todavía está por realizar?", "D"),
("¿Qué está por construirse cuando dispongamos de los materiales?", "D"),
("¿Qué teníamos en mente para una sesión futura que no ocurrió?", "D"),
("¿Qué código salió de boca de Elena, aunque no sepamos si acertó?", "E"),
("Al reproducir las declaraciones de Ramón, ¿qué valor le oímos mencionar?", "E"),
("Sin darlo por bueno, repite lo que sostenía la testigo acerca de la llave.", "E"),
("¿Qué dato defendía la visitante en su propia narración de los hechos?", "E"),
("¿Qué identificador mencionó Luis en su mensaje, no el que se comprobó?", "E"),
("Me interesa lo que aseguró la autora, no si fue verdad: ¿qué valor mencionó?", "E"),
("¿Qué tenemos guardado sobre el puente?", "N"),
("Cuéntame lo que recuerdes del documento.", "N"),
("¿Qué relación tiene la caja con aquel código?", "N"),
("Explícame todo lo que conozcas de la lámpara.", "N"),
("¿Qué cosas se mencionaron acerca de ese equipo?", "N"),
("Compara lo que la visitante afirmó con lo que se obtuvo en el ensayo.", "N")
]
def normalize(q):return "".join(c for c in unicodedata.normalize("NFD",q.lower()) if unicodedata.category(c)!="Mn")
def lexical(q):
    t=normalize(q)
    # Comparison only, deliberately explicit cues; not a production route.
    if re.search(r"propuso.*confirmo|confirmo.*propuso",t):return "N"
    if re.search(r"cuento|novela|escena imaginaria|historia ficticia|mundo inventado|fantasia",t):return "C"
    if re.search(r"no lo que|real de|efectivamente|despues de la correccion|comprobado|aprobado|confirmado",t):return "A"
    if re.search(r"anterior|antes de|primera version|originalmente|en un principio|precedio",t):return "B"
    if re.search(r"propusimos|previsto|idea.*no|pensabamos|plan |sugeriste|sin haberlo hecho",t):return "D"
    if re.search(r"dijo|afirmo|atribui|conto|aseguro|palabras utilizo",t):return "E"
    return "N"
def call(system,q,i):
    t=time.perf_counter();body={"model":"local","messages":[{"role":"system","content":system},{"role":"user","content":q}],"temperature":0.0,"seed":92600+i,"max_tokens":32,"top_p":1,"stream":False,"response_format":{"type":"json_schema","json_schema":{"name":"intent","strict":True,"schema":{"type":"object","properties":{"label":{"type":"string","enum":["A","B","C","D","E","N"]}},"required":["label"],"additionalProperties":False}}}}
    request=urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"})
    with urllib.request.urlopen(request,timeout=120) as f:v=json.load(f)
    ch=v["choices"][0];return (ch["message"].get("content") or "").strip(),(time.perf_counter()-t)*1000
def run():
    spec={"system":SYS,"demo":DEMO,"cases":CASES};assert json.loads((R/"frozen_v2.json").read_text(encoding="utf-8"))==json.loads(json.dumps(spec))
    jobs=[(i,m) for i in range(len(CASES)) for m in ("zero","few")];random.Random(88219).shuffle(jobs)
    rows=[]
    for i,mode in jobs:
        q,expected=CASES[i];raw,t=call(SYS+(DEMO if mode=="few" else ""),q,i);pred=""
        try:
            obj=json.loads(raw);pred=obj["label"] if isinstance(obj,dict) and set(obj)=={"label"} else ""
        except (ValueError,TypeError,KeyError):pass
        rows.append({"i":i,"condition":mode,"expected":expected,"raw":raw,"pred":pred,"ms":t})
        print(i,mode,expected,pred,round(t),flush=True)
        (R/"raw.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    totals={"lexical":{"correct":sum(lexical(q)==y for q,y in CASES),"n":len(CASES)}}
    for m in ("zero","few"):
        group=[x for x in rows if x["condition"]==m];totals[m]={"correct":sum(x["pred"]==x["expected"] for x in group),"n":len(group),"invalid":sum(x["pred"] not in ("A","B","C","D","E","N") for x in group),"ms":round(sum(x["ms"] for x in group)),"unknown_correct":sum(x["expected"]=="N" and x["pred"]=="N" for x in group)}
    (R/"summary.json").write_text(json.dumps(totals,indent=2));print(json.dumps(totals,indent=2))
if __name__=="__main__":
    if "--freeze" in sys.argv:(R/"frozen_v2.json").write_text(json.dumps({"system":SYS,"demo":DEMO,"cases":CASES},ensure_ascii=False,indent=2),encoding="utf-8")
    else:run()
