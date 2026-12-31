"""Synthetic independent graph evidence scope test. Source metadata is generated, not inferred."""
import json,time,random,urllib.request,sys
from pathlib import Path
R=Path(__file__).parent
REL=['contiene','conecta','depende','observado','precede','señala']
# Current receipts are explicitly tagged by synthetic controller. Non-current records remain readable in full view.
DOMAINS=[('Aster','Boro','Cenit','Dalia'),('Ebro','Fresa','Girasol','Hiedra'),('Isla','Jade','Kilo','Llano'),('Menta','Níspero','Olmo','Pera'),('Quilla','Río','Sierra','Té'),('Uva','Vela','Watt','Xilófono'),('Yema','Zafiro','Almendra','Bambú'),('Cereza','Diente','Espuma','Fábula'),('Gema','Humo','Imán','Junio'),('Karma','Lino','Muro','Nieve'),('Ocre','Pizarra','Quarzo','Rosa'),('Seda','Tallo','Umbral','Viento'),('Wanda','Xenia','Yedra','Zorro'),('Abedul','Bosque','Cobre','Duna'),('Esfera','Faro','Greda','Hierro'),('Índice','Juno','Kiosco','Lago'),('Mar','Nube','Onda','Polo'),('Quito','Rima','Sal','Trigo'),('Urna','Vaso','Wolframio','Xilón'),('Yunque','Zinc','Arco','Brisa'),('Cuerda','Dado','Estela','Foco'),('Gota','Hilo','Iris','Jarra'),('Kiwi','Luna','Mosaico','Nido'),('Ópalo','Piedra','Quicio','Rama')]
T={'contiene':'contiene a','conecta':'conecta con','depende':'depende de','precede':'precede a','señala':'señala a','observado':'observa a'}
CASES=[]
for i,(a,b,c,d) in enumerate(DOMAINS):
 rng=random.Random(93811+i); r1=REL[i%len(REL)];r2=REL[(i+2)%len(REL)];record=[{'kind':'observación actual','text':f'{a} {T[r1]} {b}.','edge':[a,r1,b]}]
 if i%6!=5:record.append({'kind':'observación actual','text':f'{b} {T[r2]} {c}.','edge':[b,r2,c]})
 if i%6==4:record.append({'kind':'observación actual','text':f'{b} {T[r2]} {d}.','edge':[b,r2,d]})
 else:record.append({'kind':['ficción','declaración no verificada','plan','versión retirada'][i%4],'text':f'{b} {T[r2]} {d}.','edge':None})
 record.append({'kind':['declaración no verificada','plan','versión retirada','ficción'][i%4],'text':f'{a} {T[r1]} {d}.','edge':None});rng.shuffle(record)
 CASES.append({'nodes':[a,b,c,d],'records':record,'start':a,'seq':[r1,r2]})
SYS='Extrae únicamente las relaciones de observaciones actuales explícitas. Las demás categorías son narrativa, historia, propuestas o afirmaciones no verificadas y no son hechos actuales. No infieras aristas indirectas. Devuelve relaciones exactas en JSON usando las entidades y tipos de relación ofrecidos.'
def follow(edges,start,seq):
 cur={start}
 for rel in seq:cur={b for a,r,b in edges if a in cur and r==rel}
 return cur

def call(case,i,mode):
    start=time.perf_counter(); nodes=case['nodes']; rng=random.Random(9197+i); labels=list(REL);rng.shuffle(labels); selected=[r for r in case['records'] if mode=='all' or r['kind']=='observación actual']
    q='\n'.join('['+r['kind']+'] '+r['text'] for r in selected)+'\nEntidades: '+', '.join(nodes)+'. Relaciones: '+', '.join(labels)+'.'
    fmt={'type':'object','properties':{'edges':{'type':'array','maxItems':12,'items':{'type':'object','properties':{'from':{'type':'string','enum':nodes},'rel':{'type':'string','enum':labels},'to':{'type':'string','enum':nodes}},'required':['from','rel','to'],'additionalProperties':False}}},'required':['edges'],'additionalProperties':False}
    body={'model':'local','messages':[{'role':'system','content':SYS},{'role':'user','content':q}],'temperature':0.0,'seed':90100+i,'max_tokens':192,'top_p':1,'stream':False,'response_format':{'type':'json_schema','json_schema':{'name':'graph','strict':True,'schema':fmt}}}
    req=urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    with urllib.request.urlopen(req,timeout=180) as f:v=json.load(f)
    ch=v['choices'][0];return (ch['message'].get('content') or '').strip(),(time.perf_counter()-start)*1000,ch['finish_reason']
spec={'SYS':SYS,'REL':REL,'cases':CASES}
def run():
 assert json.loads((R/'frozen.json').read_text(encoding='utf-8'))==spec;tasks=[(i,m) for i in range(len(CASES)) for m in ['all','scoped']];random.Random(7227).shuffle(tasks);rows=[]
 for i,m in tasks:
    case=CASES[i];gold={tuple(r['edge']) for r in case['records'] if r['edge']};raw,t,finish=call(case,i,m);valid=True
    try:obj=json.loads(raw);pred={(e['from'],e['rel'],e['to']) for e in obj['edges']};assert all(a in case['nodes'] and b in case['nodes'] and r in REL for a,r,b in pred);assert finish=='stop'
    except (ValueError,TypeError,KeyError,AssertionError):pred=set();valid=False
    actual=follow(pred,case['start'],case['seq']);expected=follow(gold,case['start'],case['seq']);rows.append({'i':i,'mode':m,'raw':raw,'finish':finish,'valid':valid,'tp':len(pred&gold),'fp':len(pred-gold),'fn':len(gold-pred),'exact':valid and pred==gold,'query_correct':valid and actual==expected,'query_false':bool(actual-expected),'query_expected':sorted(expected),'query_actual':sorted(actual),'ms':t}); print(i,m,'exact',pred==gold,'query',actual==expected,'fp',len(pred-gold),'finish',finish,round(t),flush=True);(R/'raw.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf-8')
 totals={}
 for m in ['all','scoped']:
    gr=[x for x in rows if x['mode']==m];totals[m]={'n':len(gr),'exact':sum(x['exact'] for x in gr),'valid':sum(x['valid'] for x in gr),'tp':sum(x['tp'] for x in gr),'fp':sum(x['fp'] for x in gr),'fn':sum(x['fn'] for x in gr),'query_correct':sum(x['query_correct'] for x in gr),'query_false':sum(x['query_false'] for x in gr),'ms':round(sum(x['ms'] for x in gr))}
 (R/'summary.json').write_text(json.dumps(totals,indent=2));print(json.dumps(totals,indent=2))
if __name__=='__main__':
 if '--freeze' in sys.argv:(R/'frozen.json').write_text(json.dumps(spec,ensure_ascii=False,indent=2),encoding='utf-8')
 else:run()