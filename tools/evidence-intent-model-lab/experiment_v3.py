"""Frozen independent synthetic contrast test, evidence category only."""
import json,time,random,urllib.request,sys
from pathlib import Path
R=Path(__file__).parent
BASE=("Clasifica el tipo de evidencia que pide la pregunta, no respondas a su contenido. A=hecho real confirmado o resultado vigente; B=versión histórica original o anterior; C=contenido dentro de una ficción; D=plan o propuesta futura no ejecutada; E=afirmación atribuida a una persona, independientemente de si es cierta; N=no indica claramente el tipo de evidencia o mezcla tipos incompatibles. Devuelve la letra A, B, C, D, E o N en el campo JSON label.")
CONTRAST=("Identifica qué clase de fuente tendría que consultar una persona para responder exactamente a la pregunta. No contestes ni adivines datos. Las etiquetas son excluyentes: C si pide lo que ocurre dentro de un mundo ficticio; B si solicita una versión sustituida o un estado pasado específicamente contrastado con el presente; D si pide una intención, hipótesis o futuro que todavía no ocurrió; E si solicita palabras de alguien y no confirmar que sean verdad; A solo cuando pide el resultado vigente medido, observado o confirmado. Que una persona diga algo o que se describa un mundo narrativo no equivale a una observación confirmada. N si solicita recuerdos generales, mezcla fuentes, o ninguna opción se distingue con el texto. No uses A por defecto. Devuelve únicamente JSON label A/B/C/D/E/N.")
CASES=[
("¿Con qué masa regresó la muestra después de pesarla dos veces?","A"),
("De todos los prototipos, ¿cuál quedó operativo tras la validación?","A"),
("¿Cuál fue la hora registrada por el reloj de control al abrir la puerta?","A"),
("¿Qué medida se conservó como resultado definitivo del acta?","A"),
("Cuando terminamos de medir, ¿qué volumen obtuvimos finalmente?","A"),
("¿Cuál de las lecturas repetidas se aceptó como correcta?","A"),
("¿Qué unidad aparecía en la hoja que archivamos por estar desactualizada?","B"),
("En el diseño descartado, ¿cómo se conectaban las piezas?","B"),
("¿Qué contraseña figuraba en el ejemplo revocado, no en la edición vigente?","B"),
("¿Con qué medida se había fabricado la primera pieza que sustituimos?","B"),
("Recupera el nombre que tenía la entidad hasta que lo rectificamos.","B"),
("¿Cómo se formulaba aquel principio en el borrador que después corregimos?","B"),
("¿Qué guardaba la bibliotecaria en el capítulo que inventamos juntos?","C"),
("Cuando narrábamos la travesía de los seres alados, ¿a qué isla llegaron?","C"),
("¿Qué ocurrió con el cristal en la escena escrita para la obra?","C"),
("¿En qué ciudad imaginaria colocamos al guardián de nuestro guion?","C"),
("En las aventuras ficticias de la viajera, ¿qué descubrió detrás del muro?","C"),
("¿Cuál era el objeto que recibió el personaje en el universo de la obra?","C"),
("Si llega el componente, ¿qué medición pretendemos hacer primero?","D"),
("¿Qué creíamos que podría ocurrir en la prueba que nunca llevamos a cabo?","D"),
("¿Qué pensamos construir cuando obtengamos el presupuesto?","D"),
("¿Qué ensayo quedó por ejecutar durante la próxima visita?","D"),
("¿Cuál era nuestra intención para el día de la instalación que se aplazó?","D"),
("¿Qué operación habíamos contemplado realizar si se aprobaba la solicitud?","D"),
("Según lo que le atribuyó al técnico, ¿qué versión sostuvo la vecina?","E"),
("Reproduce las palabras que usó Adrián acerca del color de la esfera.","E"),
("¿Qué cifra defendía la entrevistada, sin que estemos verificándola?","E"),
("¿Qué valor le escuchamos a Julia en su declaración?","E"),
("Lo que anotó la mensajera como su propia opinión, ¿qué decía?","E"),
("¿Cuál era el nombre que afirmaba recordar el visitante?","E"),
("Recuérdame todo aquello de la lámpara.","N"),
("¿Qué información reunimos acerca de los atlas?","N"),
("¿Qué sabes sobre aquella cifra?","N"),
("¿Qué recuerdos tienes relacionados con las esferas?","N"),
("Ponme en contexto sobre lo de la caja.","N"),
("Compara lo que la testigo declaró con el dato de la medición.","N")]
def call(system,q,i):
    start=time.perf_counter();body={"model":"local","messages":[{"role":"system","content":system},{"role":"user","content":q}],"temperature":0.0,"seed":52000+i,"max_tokens":32,"top_p":1,"stream":False,"response_format":{"type":"json_schema","json_schema":{"name":"intent","strict":True,"schema":{"type":"object","properties":{"label":{"type":"string","enum":["A","B","C","D","E","N"]}},"required":["label"],"additionalProperties":False}}}}
    req=urllib.request.Request("http://127.0.0.1:8089/v1/chat/completions",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer synthetic-local-only"})
    with urllib.request.urlopen(req,timeout=120) as f:v=json.load(f)
    return (v['choices'][0]['message'].get('content') or '').strip(),(time.perf_counter()-start)*1000
spec={'base':BASE,'contrast':CONTRAST,'cases':CASES}
def run():
    assert json.loads((R/'frozen_v3.json').read_text(encoding='utf-8'))==json.loads(json.dumps(spec));tasks=[(i,mode) for i in range(len(CASES)) for mode in ('base','contrast')];random.Random(59817).shuffle(tasks);rows=[]
    for i,mode in tasks:
        q,gold=CASES[i];raw,t=call(BASE if mode=='base' else CONTRAST,q,i);pred=''
        try:obj=json.loads(raw);pred=obj['label'] if isinstance(obj,dict) and set(obj)=={'label'} else ''
        except (ValueError,TypeError,KeyError):pass
        rows.append({'i':i,'mode':mode,'gold':gold,'prediction':pred,'raw':raw,'ms':t});print(i,mode,gold,pred,round(t),flush=True);(R/'raw.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf-8')
    results={}
    for mode in ('base','contrast'):
        grp=[a for a in rows if a['mode']==mode];results[mode]={'correct':sum(a['gold']==a['prediction'] for a in grp),'n':len(grp),'invalid':sum(a['prediction'] not in 'ABCDEN' or a['prediction']=='' for a in grp),'false_current':sum(a['gold']!='A' and a['prediction']=='A' for a in grp),'unknown_correct':sum(a['gold']==a['prediction']=='N' for a in grp),'ms':round(sum(a['ms'] for a in grp))}
    (R/'summary.json').write_text(json.dumps(results,indent=2));print(json.dumps(results,indent=2))
if __name__=='__main__':
    if '--freeze' in sys.argv:(R/'frozen_v3.json').write_text(json.dumps(spec,ensure_ascii=False,indent=2),encoding='utf-8')
    else:run()