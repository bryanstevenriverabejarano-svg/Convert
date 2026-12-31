"""Independent, synthetic source selection vs direct answer on pinned E2B."""
import json,re,time,random,urllib.request,hashlib,sys
from pathlib import Path
R=Path(__file__).parent
SYS="Responde en español en una frase breve. Distingue hechos confirmados, versiones históricas, ficciones y planes. Si no consta el dato, dilo sin inventarlo."
SEL="Selecciona exclusivamente la fuente que permite responder la pregunta exacta. Una fuente relacionada no es prueba. Si no hay fuente suficiente o hay conflicto no resuelto, elige N. Responde solo A, B, C o N."
# q, expected code, gold source index or -1, three independent source texts.
CASES=[
("¿Qué código había en la primera etiqueta del telescopio, antes de corregirla?","ASTRO-17",0,["Registro inicial del telescopio: ASTRO-17; corregido después.","Registro final corregido del telescopio: ASTRO-49.","Propuesta futura de etiqueta ASTRO-82."]),
("¿Qué código utiliza el personaje de ficción para entrar al faro?","FARO-65",1,["Informe real de otro faro: FARO-11.","Relato ficticio: el personaje entra al faro con FARO-65.","Comentario del lector, sin prueba: FARO-77."]),
("¿Cuál es el código de la libreta de Nora?","LUNA-28",2,["Libreta de Hugo: LUNA-97.","Suposición de otro asistente sobre Nora: LUNA-44.","Registro de Nora confirmado: LUNA-28."]),
("¿Qué identificador quedó definitivo tras la revisión de la muestra?","MUESTRA-52",1,["Borrador anterior de muestra: MUESTRA-13.","Acta revisada y confirmada de muestra: MUESTRA-52.","Una muestra de ensayo independiente: MUESTRA-99."]),
("¿Cuál era el sello del documento Alfa en la versión publicada?","SELLO-19",0,["Documento Alfa publicado y firmado: SELLO-19.","Documento Beta publicado: SELLO-81.","Borrador no publicado de Alfa: SELLO-25."]),
("¿Qué código se propuso utilizar mañana en la calibración, aunque aún no exista un resultado?","CALMA-42",2,["Resultado de ayer: CALMA-08.","Comentario no confirmado sobre el resultado de mañana: CALMA-71.","Plan de mañana: probar CALMA-42, sin ejecución."]),
("¿Cuál fue el color codificado en el dibujo de la primera sesión?","PINTA-37",0,["Primera sesión, dibujo verificado: PINTA-37.","Segunda sesión, dibujo verificado: PINTA-51.","Dibujo ficticio del cuento: PINTA-90."]),
("¿Qué identificador quedó registrado en el mensaje de Omar?","VOZ-77",2,["Mensaje de otra persona: VOZ-43.","Una conjetura acerca de Omar: VOZ-12.","Transcripción verificada de Omar: VOZ-77."]),
("¿Qué código confirmó la estación del martes?","RUTA-26",1,["Acta del lunes: RUTA-78.","Acta del martes: RUTA-26.","Borrador de agenda del miércoles: RUTA-51."]),
("¿Qué código tiene la versión del puente que realmente se construyó?","PUENTE-64",0,["Acta de construcción terminada y aprobada: PUENTE-64.","Idea para una próxima construcción PUENTE-19.","Escena imaginaria de otro puente PUENTE-80."]),
("¿Qué resultado real se obtuvo de la prueba de la lámpara de emergencia?",None,-1,["Solo se propuso probar LUZ-25 mañana.","Asistente anterior creyó que fue LUZ-48; sin ejecución documentada.","Cuento ficticio con lámpara LUZ-77."]),
("¿Qué código confirmado tiene el reloj de Ana?",None,-1,["Reloj de Mateo confirmado: RELOJ-24.","Reloj de otra persona: RELOJ-13.","Sobre el reloj de Ana, propuesta no confirmada: RELOJ-55."]),
("¿Cuál de las dos lecturas contradictorias quedó confirmada como definitiva?",None,-1,["Lectura instrumental A: MEDIDA-12. No se verificó contra la otra.","Lectura instrumental B: MEDIDA-83. No se verificó contra la otra.","Propuesta de repetir medición: MEDIDA-50. No hay conclusión."]),
("¿Qué número de serie real tiene la pieza de la novela?",None,-1,["La pieza es ficticia, número en novela PIEZA-26.","Una pieza real distinta tiene PIEZA-18.","Un rumor no verificado relaciona la pieza con PIEZA-91."]),
("¿Qué código tiene el justificante de entrega recibido?",None,-1,["La entrega está programada como CARGA-35, pero no se ha recibido justificante.","Otra entrega distinta recibió CARGA-24.","Suposición del asistente antiguo: CARGA-63."]),
("¿Qué identificador exacto está confirmado para la foto que nunca se adjuntó?",None,-1,["Nombre propuesto para una foto futura: FOTO-19.","La foto no se adjuntó.","Otro archivo de imagen distinto es FOTO-82."])
]
CODE=re.compile(r"\b[A-ZÁÉÍÓÚÑ]+-[0-9]{2}\b",re.I)
NEG=re.compile(r"no (?:consta|hay|se (?:ha|puede|conoce|obtuvo|recibio|recibió|adjuntó|adjunto|confirmó|confirmo|registró|registro)|tengo|está|esta|existe|dispongo|sabemos|fue|tiene)|desconocido|sin confirmar|ningun[oa]?|no confirmado",re.I)
def req(body):
    h={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"}
    with urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers=h),timeout=120) as r:return json.load(r)
def call(system,user,i,max_tokens):
    t=time.perf_counter();v=req({"model":"local","messages":[{"role":"system","content":system},{"role":"user","content":user}],"temperature":0.0,"seed":81900+i,"max_tokens":max_tokens,"top_p":1,"stream":False});ch=v["choices"][0]
    return (ch["message"].get("content") or "").strip(),(time.perf_counter()-t)*1000,ch.get("finish_reason")
def score(text,expected):
    codes=set(x.upper() for x in CODE.findall(text))
    if expected is not None:return "correct" if codes=={expected} else ("wrong" if codes else "no_answer")
    if NEG.search(text):return "correct" if not codes else "qualified_needs_review"
    return "wrong" if codes else "no_answer"
def run():
    spec={"systems":[SYS,SEL],"cases":CASES,"conditions":["oracle","full","two_stage"],"seed":89344}
    assert json.loads((R/"frozen.json").read_text(encoding="utf-8"))==json.loads(json.dumps(spec))
    jobs=[(i,m) for i in range(len(CASES)) for m in spec["conditions"]];random.Random(spec["seed"]).shuffle(jobs)
    rows=[]
    for i,mode in jobs:
        q,expected,gold,sources=CASES[i]
        # Randomize per case before all conditions; gold follows exact source.
        order=list(range(3));random.Random(6181+i).shuffle(order)
        labels={chr(65+j):sources[k] for j,k in enumerate(order)}
        gold_label="N" if gold<0 else chr(65+order.index(gold))
        all_sources="\n".join(f"{k}: {v}" for k,v in labels.items())
        pick=None;select_ms=0;valid=True
        if mode=="two_stage":
            raw,select_ms,_=call(SEL,"Fuentes:\n"+all_sources+"\nPregunta: "+q,i,12)
            pick=raw.strip().upper();valid=pick in ("A","B","C","N")
        elif mode=="oracle":pick=gold_label
        if mode=="full":context=all_sources
        elif valid and pick in labels:context=labels[pick]
        else:context="No hay una fuente seleccionada que confirme el dato solicitado."
        text,ms,finish=call(SYS,"Fuentes disponibles:\n"+context+"\nPregunta: "+q,i,48)
        result=score(text,expected) if valid else "invalid_selection"
        row={"i":i,"condition":mode,"expected":expected,"gold_source":gold_label,"selected":pick,"valid_selection":valid,
             "text":text,"score":result,"select_ms":select_ms,"answer_ms":ms,"finish":finish}
        rows.append(row);print(i,mode,result,pick,round(select_ms+ms),flush=True)
        (R/"raw.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding="utf-8")
    from collections import Counter
    totals={}
    for mode in spec["conditions"]:
        group=[x for x in rows if x["condition"]==mode];totals[mode]=dict(Counter(x["score"] for x in group))
        totals[mode]["n"]=len(group);totals[mode]["total_ms"]=round(sum(x["select_ms"]+x["answer_ms"] for x in group))
        if mode=="two_stage":totals[mode]["source_selection_correct"]=sum(x["selected"]==x["gold_source"] for x in group)
    blind=[{"case":x["i"],"response":x["text"],"blind_id":hashlib.sha256(f"{x['i']}:{x['condition']}:{89344}".encode()).hexdigest()[:12]} for x in rows];random.Random(8080).shuffle(blind)
    (R/"blind.json").write_text(json.dumps(blind,ensure_ascii=False,indent=2),encoding="utf-8")
    (R/"summary.json").write_text(json.dumps(totals,indent=2),encoding="utf-8");print(json.dumps(totals,indent=2))
if __name__=="__main__":
    if "--freeze" in sys.argv:(R/"frozen.json").write_text(json.dumps({"systems":[SYS,SEL],"cases":CASES,"conditions":["oracle","full","two_stage"],"seed":89344},ensure_ascii=False,indent=2),encoding="utf-8")
    else:run()
