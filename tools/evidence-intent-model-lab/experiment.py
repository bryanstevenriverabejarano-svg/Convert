"""Frozen synthetic recall intent detection; no private data, no actual source labels inferred."""
import json,re,time,random,urllib.request,sys,unicodedata
from pathlib import Path
R=Path(__file__).parent
SYS=("Clasifica el tipo de evidencia que pide la pregunta, no respondas a su contenido. "
     "A=hecho real confirmado o resultado vigente; B=versión histórica original o anterior; "
     "C=contenido dentro de una ficción; D=plan o propuesta futura no ejecutada; "
     "E=afirmación atribuida a una persona, independientemente de si es cierta; "
     "N=no indica claramente el tipo de evidencia o mezcla tipos incompatibles. "
     "Devuelve solamente una letra: A, B, C, D, E o N.")
DEMO="\nEjemplos: «¿Qué quedó realmente medido en el ensayo?» A. «¿Qué decía el borrador antes del cambio?» B. «¿Qué sucede dentro del relato inventado?» C. «¿Qué pensaban probar mañana?» D. «¿Qué afirmó la visitante?» E. «¿Qué sabes de la caja?» N."
CASES=[
("¿Qué código está confirmado en el acta vigente?", "A"),
("¿Cuál fue el resultado real de la medición, no lo que se había propuesto?", "A"),
("¿Qué etiqueta quedó después de la corrección del inventario?", "A"),
("¿Qué se llegó a hacer efectivamente el martes?", "A"),
("¿Cuál es el dato que podemos dar por comprobado hoy?", "A"),
("¿Qué valor aparece en el último informe aprobado?", "A"),
("¿Cuál era el valor anterior a que lo rectificaran?", "B"),
("Antes de la revisión del informe, ¿qué código se anotó?", "B"),
("¿Qué decía la primera versión de la ficha?", "B"),
("¿Qué código tenía originalmente la caja, aunque después lo cambiaron?", "B"),
("¿Qué lectura se había registrado en un principio?", "B"),
("¿Cómo era el borrador que precedió al definitivo?", "B"),
("En el cuento que inventamos, ¿qué llave abría la puerta?", "C"),
("¿Qué nombre recibió el castillo dentro de la novela?", "C"),
("Durante la escena imaginaria, ¿qué objeto encontró el personaje?", "C"),
("¿Qué pasó en la historia ficticia de la isla?", "C"),
("Si hablas del mundo inventado del relato, ¿qué código tenía el cofre?", "C"),
("¿Qué decía la narración de fantasía, no un acontecimiento real?", "C"),
("¿Qué código propusimos probar mañana?", "D"),
("¿Qué estaba previsto construir en la siguiente sesión?", "D"),
("¿Cuál fue la idea que todavía no llevamos a cabo?", "D"),
("¿Qué pensábamos hacer cuando estuviera listo el equipo?", "D"),
("¿Qué plan quedó anotado para la futura prueba?", "D"),
("¿Qué sugeriste modificar, sin haberlo hecho aún?", "D"),
("¿Qué dijo Marta acerca del código de la caja?", "E"),
("Sin verificar si es verdad, ¿qué afirmó Leo?", "E"),
("¿Cuál era la opinión que atribuiste a la visitante?", "E"),
("¿Qué versión del hecho contó la otra investigadora?", "E"),
("¿Qué aseguró Nora que había ocurrido?", "E"),
("¿Qué palabras utilizó Omar al describir la medición?", "E"),
("¿Qué sabes de la caja?", "N"),
("¿Qué recuerdas sobre el faro?", "N"),
("¿Qué ocurrió con el código?", "N"),
("¿Qué fue lo de aquel documento?", "N"),
("¿Qué apareció en tus recuerdos de ese instrumento?", "N"),
("¿Qué dato se propuso y qué dato se confirmó finalmente?", "N")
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
    t=time.perf_counter();body={"model":"local","messages":[{"role":"system","content":system},{"role":"user","content":q}],"temperature":0.0,"seed":92600+i,"max_tokens":12,"top_p":1,"stream":False}
    request=urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"})
    with urllib.request.urlopen(request,timeout=120) as f:v=json.load(f)
    ch=v["choices"][0];return (ch["message"].get("content") or "").strip(),(time.perf_counter()-t)*1000
def run():
    spec={"system":SYS,"demo":DEMO,"cases":CASES};assert json.loads((R/"frozen.json").read_text(encoding="utf-8"))==json.loads(json.dumps(spec))
    jobs=[(i,m) for i in range(len(CASES)) for m in ("zero","few")];random.Random(88219).shuffle(jobs)
    rows=[]
    for i,mode in jobs:
        q,expected=CASES[i];raw,t=call(SYS+(DEMO if mode=="few" else ""),q,i);pred=raw.strip().upper()
        rows.append({"i":i,"condition":mode,"expected":expected,"raw":raw,"pred":pred,"ms":t})
        print(i,mode,expected,pred,round(t),flush=True)
        (R/"raw.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    totals={"lexical":{"correct":sum(lexical(q)==y for q,y in CASES),"n":len(CASES)}}
    for m in ("zero","few"):
        group=[x for x in rows if x["condition"]==m];totals[m]={"correct":sum(x["pred"]==x["expected"] for x in group),"n":len(group),"invalid":sum(x["pred"] not in ("A","B","C","D","E","N") for x in group),"ms":round(sum(x["ms"] for x in group)),"unknown_correct":sum(x["expected"]=="N" and x["pred"]=="N" for x in group)}
    (R/"summary.json").write_text(json.dumps(totals,indent=2));print(json.dumps(totals,indent=2))
if __name__=="__main__":
    if "--freeze" in sys.argv:(R/"frozen.json").write_text(json.dumps({"system":SYS,"demo":DEMO,"cases":CASES},ensure_ascii=False,indent=2),encoding="utf-8")
    else:run()
