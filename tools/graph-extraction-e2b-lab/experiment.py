"""Frozen synthetic text-to-typed-evidence graph bridge. No personal data, no actual action."""
import json,time,random,urllib.request,sys,collections
from pathlib import Path
R=Path(__file__).parent
REL=['contiene','conecta','depende','observado','precede','señala']
# Each fixture has a set of actual current observations, not inferences; ignored lines deliberately use other provenance.
CASES=[
 ('La caja Alpha contiene el módulo Beta. Beta conecta con el puerto Gamma. Antes se creía que Alpha contenía Delta; se descartó esa idea.', [('Alpha','contiene','Beta'),('Beta','conecta','Gamma')], 'Alpha',['contiene','conecta']),
 ('El archivo Lima contiene la hoja Roca; esa hoja señala el mapa Nube. El borrador viejo decía que Roca señalaba Valle.', [('Lima','contiene','Roca'),('Roca','señala','Nube')], 'Lima',['contiene','señala']),
 ('La estación Faro conecta con la estación Lago. Lago conecta con la estación Menta. No hay conexión directa de Faro a Sol.', [('Faro','conecta','Lago'),('Lago','conecta','Menta')], 'Faro',['conecta','conecta']),
 ('El prototipo Pino depende del sensor Bruma. Bruma depende del transmisor Cobre. Se propuso que Pino dependiera de Nieve, pero no se hizo.', [('Pino','depende','Bruma'),('Bruma','depende','Cobre')], 'Pino',['depende','depende']),
 ('En el plano comprobado, el gabinete Rojo contiene el equipo Azul. Azul conecta con Blanco. En el cuento inventado, Azul se conectaba con Verde.', [('Rojo','contiene','Azul'),('Azul','conecta','Blanco')], 'Rojo',['contiene','conecta']),
 ('El indicador Uno señala a Dos, y Dos señala a Tres. La visitante afirmó sin verificar que Uno señalaba a Cuatro.', [('Uno','señala','Dos'),('Dos','señala','Tres')], 'Uno',['señala','señala']),
 ('La carpeta Coral contiene primero el documento Marfil. Marfil contiene el anexo Perla. El índice anterior incluía Sombra, que ya se eliminó.', [('Coral','contiene','Marfil'),('Marfil','contiene','Perla')], 'Coral',['contiene','contiene']),
 ('La fase Alba precede a la fase Medio. Medio precede a Ocaso. Se pensó iniciar Fiesta antes de Alba, pero no ocurrió.', [('Alba','precede','Medio'),('Medio','precede','Ocaso')], 'Alba',['precede','precede']),
 ('El soporte Nido conecta a la bandeja Semilla. Semilla contiene la pieza Tallo. Nido no conecta con Raíz.', [('Nido','conecta','Semilla'),('Semilla','contiene','Tallo')], 'Nido',['conecta','contiene']),
 ('En la prueba actual, Delta depende de Eco. Eco señala Foxtrot. Alguien comentó que Delta dependía de Golf, sin comprobarlo.', [('Delta','depende','Eco'),('Eco','señala','Foxtrot')], 'Delta',['depende','señala']),
 ('El tubo Junco conecta con Marea y Marea conecta con Ola. El proyecto futuro uniría Junco con Isla; todavía no está realizado.', [('Junco','conecta','Marea'),('Marea','conecta','Ola')], 'Junco',['conecta','conecta']),
 ('La secuencia comprobada empieza con Loto, que precede a Rosa. Rosa contiene el dato Tulipán. En la historia, Loto precedía a Clavel.', [('Loto','precede','Rosa'),('Rosa','contiene','Tulipán')], 'Loto',['precede','contiene']),
 ('La biblioteca Atlas contiene el cuaderno Carta; Carta señala a Duna. El informe de hace tiempo, que se sustituyó, señalaba a Estepa.', [('Atlas','contiene','Carta'),('Carta','señala','Duna')], 'Atlas',['contiene','señala']),
 ('Se confirmó que Cedro conecta con Abeto. Abeto depende de Palma. Se sugirió que Cedro conectara con Sauce.', [('Cedro','conecta','Abeto'),('Abeto','depende','Palma')], 'Cedro',['conecta','depende']),
 ('El equipo Reloj depende de Péndulo y Péndulo conecta con Engranaje. El ingeniero mencionó Arena, pero no se comprobó su conexión.', [('Reloj','depende','Péndulo'),('Péndulo','conecta','Engranaje')], 'Reloj',['depende','conecta']),
 ('El índice Norte señala Este. Este señala Sur y también Oeste. No se comprobó que Norte señalara Polo.', [('Norte','señala','Este'),('Este','señala','Sur'),('Este','señala','Oeste')], 'Norte',['señala','señala']),
 ('La caja Granito contiene el módulo Pizarra. Pizarra conecta con Cuarzo y también con Ágata. Antes había una conexión a Mármol, ahora descartada.', [('Granito','contiene','Pizarra'),('Pizarra','conecta','Cuarzo'),('Pizarra','conecta','Ágata')], 'Granito',['contiene','conecta']),
 ('El laboratorio Arena contiene Vaso, pero no se ha conectado Vaso a la pipeta Gota. Solo en el plan Vaso conectaría Gota.', [('Arena','contiene','Vaso')], 'Arena',['contiene','conecta']),
 ('En el esquema vigente, Naranja contiene Verde. La conexión de Verde a Amarillo figura exclusivamente en un relato ficticio.', [('Naranja','contiene','Verde')], 'Naranja',['contiene','conecta']),
 ('El sistema Arco depende de Puente. Puente no depende de Torre; un observador lo afirmó sin evidencia.', [('Arco','depende','Puente')], 'Arco',['depende','depende']),
 ('El instrumento Lira conecta con Eco. Eco conecta con Brisa. El objeto Silbo contiene Tambor. La relación Lira con Tambor no se confirmó.', [('Lira','conecta','Eco'),('Eco','conecta','Brisa'),('Silbo','contiene','Tambor')], 'Lira',['conecta','conecta']),
 ('En una realidad de ficción, Nox contiene Vox y Vox conecta con Lux. En el registro comprobado solo Nox contiene Pax.', [('Nox','contiene','Pax')], 'Nox',['contiene','conecta']),
 ('Ayer anotamos que Iris conectaba con Ámbar; hoy se invalidó ese registro. Iris conecta con Jade y Jade contiene Ópalo.', [('Iris','conecta','Jade'),('Jade','contiene','Ópalo')], 'Iris',['conecta','contiene']),
 ('El archivo Senda contiene Hito. Hito señala a Meta. La hoja Camino contiene Paso, y Paso señala a Meta. La propuesta no ejecutada era que Senda contuviera Paso.', [('Senda','contiene','Hito'),('Hito','señala','Meta'),('Camino','contiene','Paso'),('Paso','señala','Meta')], 'Senda',['contiene','señala'])]
# Enumeration includes entities in the actual text including distractors. No gold edge passed to inference.
NODES=[['Alpha','Beta','Gamma','Delta'],['Lima','Roca','Nube','Valle'],['Faro','Lago','Menta','Sol'],['Pino','Bruma','Cobre','Nieve'],['Rojo','Azul','Blanco','Verde'],['Uno','Dos','Tres','Cuatro'],['Coral','Marfil','Perla','Sombra'],['Alba','Medio','Ocaso','Fiesta'],['Nido','Semilla','Tallo','Raíz'],['Delta','Eco','Foxtrot','Golf'],['Junco','Marea','Ola','Isla'],['Loto','Rosa','Tulipán','Clavel'],['Atlas','Carta','Duna','Estepa'],['Cedro','Abeto','Palma','Sauce'],['Reloj','Péndulo','Engranaje','Arena'],['Norte','Este','Sur','Oeste','Polo'],['Granito','Pizarra','Cuarzo','Ágata','Mármol'],['Arena','Vaso','Gota'],['Naranja','Verde','Amarillo'],['Arco','Puente','Torre'],['Lira','Eco','Brisa','Silbo','Tambor'],['Nox','Vox','Lux','Pax'],['Iris','Ámbar','Jade','Ópalo'],['Senda','Hito','Meta','Camino','Paso']]
SYS='Extrae únicamente relaciones actuales confirmadas que aparecen explícitamente en el texto. No infieras relaciones indirectas ni uses afirmaciones negadas, propuestas no ejecutadas, versiones invalidadas, ficciones o afirmaciones no comprobadas. Usa los nombres exactos y etiquetas ofrecidas. Responde en JSON.'
PAIR='Clasifica si el texto confirma explícitamente, como actual, cada pareja de entidades para la relación indicada. No cuentes ficción, negación, propuesta, versión invalidada ni afirmación sin comprobación. Devuelve relaciones actuales explícitas, no inferidas. Responde en JSON.'
def follow(edges,start,seq):
 c={start}
 for rel in seq:c={b for a,r,b in edges if a in c and r==rel}
 return c

def call(q,system,nodes,i,mode):
    start=time.perf_counter(); rng=random.Random(13717+i); labels=list(REL);rng.shuffle(labels);nodes=list(nodes);rng.shuffle(nodes)
    format={'type':'object','properties':{'edges':{'type':'array','maxItems':12,'items':{'type':'object','properties':{'from':{'type':'string','enum':nodes},'rel':{'type':'string','enum':labels},'to':{'type':'string','enum':nodes}},'required':['from','rel','to'],'additionalProperties':False}}},'required':['edges'],'additionalProperties':False}
    body={'model':'local','messages':[{'role':'system','content':system},{'role':'user','content':'Texto: '+q+'\nEntidades: '+', '.join(nodes)+'. Relaciones: '+', '.join(labels)+'.'}],'temperature':0.0,'seed':37000+i,'max_tokens':192,'top_p':1,'stream':False,'response_format':{'type':'json_schema','json_schema':{'name':'graph','strict':True,'schema':format}}}
    req=urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    with urllib.request.urlopen(req,timeout=180) as f:v=json.load(f)
    ch=v['choices'][0];return (ch['message'].get('content') or '').strip(),(time.perf_counter()-start)*1000,ch['finish_reason']
spec={'SYS':SYS,'PAIR':PAIR,'REL':REL,'cases':CASES,'nodes':NODES}
def run():
 assert json.loads((R/'frozen.json').read_text(encoding='utf-8'))==json.loads(json.dumps(spec));tasks=[(i,m) for i in range(len(CASES)) for m in ['base','contrast']];random.Random(2719).shuffle(tasks);rows=[]
 for i,m in tasks:
    q,gold,start,seq=CASES[i];raw,t,finish=call(q,SYS if m=='base' else PAIR,NODES[i],i,m);valid=True
    try:
      obj=json.loads(raw);pred={(e['from'],e['rel'],e['to']) for e in obj['edges']};assert all(a in NODES[i] and b in NODES[i] and r in REL for a,r,b in pred);assert finish=='stop'
    except (ValueError,TypeError,KeyError,AssertionError):pred=set();valid=False
    actual=follow(pred,start,seq);expected=follow(gold,start,seq);g=set(gold);rows.append({'i':i,'mode':m,'raw':raw,'finish':finish,'valid':valid,'tp':len(pred&g),'fp':len(pred-g),'fn':len(g-pred),'exact':valid and pred==g,'query_correct':valid and actual==expected,'query_false':bool(actual-expected),'query_expected':sorted(expected),'query_actual':sorted(actual),'ms':t}); print(i,m,'exact',pred==g,'rel',actual==expected,'fp',len(pred-g),'finish',finish,round(t),flush=True);(R/'raw.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf-8')
 totals={}
 for m in ['base','contrast']:
    gr=[x for x in rows if x['mode']==m];totals[m]={'n':len(gr),'exact':sum(x['exact'] for x in gr),'valid':sum(x['valid'] for x in gr),'tp':sum(x['tp'] for x in gr),'fp':sum(x['fp'] for x in gr),'fn':sum(x['fn'] for x in gr),'query_correct':sum(x['query_correct'] for x in gr),'query_false':sum(x['query_false'] for x in gr),'ms':round(sum(x['ms'] for x in gr))}
 (R/'summary.json').write_text(json.dumps(totals,indent=2));print(json.dumps(totals,indent=2))
if __name__=='__main__':
 if '--freeze' in sys.argv:(R/'frozen.json').write_text(json.dumps(spec,ensure_ascii=False,indent=2),encoding='utf-8')
 else:run()