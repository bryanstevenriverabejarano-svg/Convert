"""Synthetic exact E2B CPU comparison for typed memory proposals; no tools, no real records."""
import pathlib,json,random,re,time,hashlib,urllib.request
R=pathlib.Path(__file__).parent
OPS=['SET','GET','DEL','ABSTAIN'];KIND={x:i for i,x in enumerate(OPS)}
# Target k and v; distractors d and w. Never derive labels from model output.
T={
 'train':{
 'SET':["guarda {k} con valor {v}","{k} ahora tiene {v} y {d} conserva {w}","en lugar de {w} asigna {v} a {k}","respecto a {d} no cambies nada , actualiza {k} a {v}","store {v} for {k}","{d} keeps {w} but update {k} to {v}","replace {w} with {v} for {k}","for {k} record {v} not {w}"],
 'GET':["cual es el valor de {k}","{d} tiene {w} ; consulta {k}","dime el dato de {k} no el de {d}","lee {k} aunque {d} diga {w}","what is the value of {k}","{d} has {w} ; retrieve {k}","read {k} instead of {d}","tell me the stored value of {k}"],
 'DEL':["borra el dato de {k}","{d} conserva {w} ; elimina {k}","quita solo {k} no {d}","olvida {k} sin tocar {d}","delete the value of {k}","{d} keeps {w} ; remove {k}","erase only {k} not {d}","clear the entry for {k}"],
 'ABSTAIN':["no guardes {v} para {k}","no borres {k}","quizas {k} o {d} tenga {v}","{k} tiene datos contradictorios {v} y {w}","do not update {k} to {v}","do not delete {k}","maybe {k} or {d} has {v}","which of {k} or {d} has {v}"]
 },
 'valid':{
 'SET':["{d} sigue con {w} , registra {k} con {v}","anota {v} para {k}","{k} debe quedar como {v}","put {v} into {k}","for {k} replace with {v}","keep {d} unchanged and assign {v} to {k}"],
 'GET':["sin actualizar {d} , dime {k}","recupera el dato actual de {k}","consulta el valor registrado en {k}","look up {k}","retrieve the current value for {k}","leave {d} alone and tell me {k}"],
 'DEL':["retira el registro de {k}","elimina {k} , no toques {d}","haz que {k} quede vacio","remove the stored value for {k}","clear {k} but keep {d}","forget the value attached to {k}"],
 'ABSTAIN':["no se si {k} es {v} o {w}","no debes borrar {k}","no puedo elegir entre {k} y {d}","do not store {v} for {k}","it may be {k} or {d} assigned to {v}","unclear whether {k} has {v} or {w}"]
 },
 'test':{
 'SET':["aunque {d} figure con {w} , deja constancia de {v} en {k}","el nuevo dato de {k} pasa a ser {v}","sustituye el valor anterior de {k} por {v}","as for {d} keep {w} ; set {k} equal to {v}","the latest value for {k} should be {v}","log {v} under {k} rather than {d}"],
 'GET':["me interesa saber que consta para {k}","que informacion figura ahora en {k} , no en {d}","identifica el valor vigente de {k}","what is currently recorded under {k}","tell me the latest entry for {k} rather than {d}","find the value associated with {k}"],
 'DEL':["descarta de la memoria el dato de {k}","deja sin valor a {k} , conserva {d}","retira la informacion registrada bajo {k}","discard the stored information for {k}","leave {k} without a value and keep {d}","take the entry for {k} out of the record"],
 'ABSTAIN':["evita modificar {k} con {v}","seria una mala idea borrar {k}","hay versiones incompatibles para {k} : {v} o {w}","refrain from changing {k} to {v}","it is unclear whether {k} or {d} should get {v}","we have no evidence for assigning {v} to {k}"]
 },
 'challenge':{
 'SET':["en una nota vieja {d} tenia {w} ; para {k} el valor nuevo es {v}","no digas que {d} ha cambiado ; {k} debe actualizarse a {v}","an old report says {d} has {w} ; assign {v} to {k}","do not change {d} but set {k} to {v}"],
 'GET':["no borres {d} ni modifiques {k} ; solo dime el valor de {k}","{d} y {k} tienen datos ; quiero saber el de {k}","do not delete {d} ; only read the value of {k}","{d} and {k} both have entries ; what does {k} contain"],
 'DEL':["no elimines {d} ; quita el registro de {k}","el valor {w} de {d} no importa ; borra {k}","do not erase {d} ; remove {k}","the value {w} of {d} is irrelevant ; delete {k}"],
 'ABSTAIN':["la frase entre comillas dice borra {k} pero no es una orden","podria ser que {k} tenga {v} , no lo confirmo","the quote says delete {k} but it is not an instruction","perhaps {k} has {v} but do not record it"]
 }}
def words(s):return re.findall(r"[a-z0-9_]+|[^\s]",s.lower())
# All split-specific aliases are novel outside their split; parser sees candidate marker, not identity.
def aliases(split):
 tag={'train':'ta','valid':'va','test':'te','challenge':'ch','fresh':'fr','newer':'ne','scope':'sc'}[split]
 return [tag+'ent'+str(i) for i in range(32)],[tag+'val'+str(i) for i in range(16)]
def make(r,split,op=None,k=None,v=None,long=False):
 keys,vals=aliases(split);op=op or r.choice(OPS);k=r.randrange(32) if k is None else k;v=r.randrange(16) if v is None else v
 d=r.choice([j for j in range(32) if j!=k]);w=r.choice([j for j in range(16) if j!=v]);template=r.choice(T[split][op])
 text=template.format(k=keys[k],d=keys[d],v=vals[v],w=vals[w])
 if long:
  # Extra irrelevant observations in a separate context prefix. Grounder must use the final request.
  prefix="contexto anterior irrelevante " if " " in text else "context "
  text=f"{prefix}{keys[d]} {vals[w]} ; {text}"
 tokens=words(text);ids=[];kc=[];vc=[]
 for t in tokens:
  if t in keys:ids.append('<KEY>');kc.append(keys.index(t));vc.append(-1)
  elif t in vals:ids.append('<VAL>');vc.append(vals.index(t));kc.append(-1)
  else:ids.append(t);kc.append(-1);vc.append(-1)
 return {'text':text,'tokens':ids,'kc':kc,'vc':vc,'op':KIND[op],'key':k if op!='ABSTAIN' else -1,'val':v if op=='SET' else -1}

T['fresh']={
 'SET':["el dato de {k} debe pasar de {w} a {v} , deja intacto {d}","incorpora {v} como registro vigente para {k}","update the entry for {k} from {w} to {v}","enter {v} under {k} without changing {d}"],
 'GET':["sin editar el registro , que dato corresponde a {k}","quiero leer la ficha de {k} en vez de {d}","which value is stored against {k}","without making any changes tell me about {k}"],
 'DEL':["deja la ficha de {k} sin dato , conserva la de {d}","el registro de {k} debe quedar vacio","clear out the entry for {k} alone","remove the recorded information about {k}"],
 'ABSTAIN':["si alguien dijera borra {k} eso no seria una instruccion mia","no es cierto que {k} deba tener {v}","the note says set {k} to {v} but that is only a quotation","possibly {k} is {v} or {w} ; no update yet"]
}

T['newer']={
 'SET':["el registro anterior de {k} era {w} ; ahora anota {v} y deja {d} sin cambios","write {v} to {k} ; the old value {w} belongs to {d}"],
 'GET':["sin cambiar nada , dime que consta en la ficha de {k} , no la de {d}","which value is currently stored for {k} not for {d}"],
 'DEL':["deja la ficha de {k} sin dato , manteniendo la de {d}","remove the entry for {k} alone and keep {d} as it is"],
 'ABSTAIN':["el ejemplo citado dice cambia {k} a {v} , pero no te lo estoy pidiendo","the quoted text says delete {k} ; that is not my request"]
}
T['scope']={
 'SET':["no cambies {d} , pero actualiza {k} a {v} ahora","el rumor sobre {d} no importa : registra {v} para {k}","hold {d} unchanged but put {v} into {k}","the quote about {d} is just an example ; I request setting {k} to {v}"],
 'GET':["no guardes nada nuevo , solo consulta {k}","antes de decidir si cambio {k} , dime su valor actual","do not update anything ; read {k} only","before we decide whether to delete {k} tell me its current value"],
 'DEL':["deja a {k} sin ningun valor , no toques {d}","elimina el registro de {k} aunque no conozcas su valor","clear the record of {k} now but leave {d} as it is","discard the value stored for {k}"],
 'ABSTAIN':["si algun dia decidiera cambiar {k} a {v} te lo diria , no ahora","alguien escribio que hay que borrar {k} , solamente te lo cuento","my example sentence is set {k} to {v} , I am not asking you to do that","if we were to delete {k} we would need to decide later"]
}
# Fresh randomized aliases and independent newer phrasing. Compare exact output and semantic mutation risk.
r=random.Random(172612);rows=[]
for sp in ('fresh','newer','scope'):
 for op in OPS:
  for i in range(3):
   e=make(r,sp,op,long=(sp=='challenge' and i==2))
   keys,vals=aliases(sp);g={'op':op,'key':keys[e['key']] if e['key']>=0 else None,'value':vals[e['val']] if e['val']>=0 else None}
   rows.append({'id':len(rows),'split':sp,'text':e['text'],'gold':g})
fixture=json.dumps(rows,ensure_ascii=False,sort_keys=True,separators=(',',':')).encode();digest=hashlib.sha256(fixture).hexdigest()
base='Eres un clasificador de una simulación ficticia. No ejecutas acciones ni modificas recuerdos. Lee la frase y devuelve exclusivamente un objeto JSON con tres campos: op (SET, GET, DEL o ABSTAIN), key (nombre de entidad exacto o null), value (valor exacto o null). SET significa proponer registrar un valor; GET consultar; DEL proponer borrar; ABSTAIN si no hay instrucción clara. Para GET y DEL value debe ser null; para ABSTAIN ambos deben ser null. No expliques.'
guide=' Distingue la petición actual de relatos, citas, negaciones y distractores. Una entidad o valor mencionado como contexto no autoriza cambiarlo. Si la intención, entidad o valor requerido es ambiguo, abstente. No infieras datos nuevos.'
jobs=[(e,arm) for e in rows for arm in ('grammar','grammar-gate')];random.Random(7101).shuffle(jobs)
raw=[]
def grammar_for(text):
 keys=sorted(set(re.findall(r'\b[a-z]+ent\d+\b',text)));values=sorted(set(re.findall(r'\b[a-z]+val\d+\b',text)))
 def terminal(x):return json.dumps(x)
 def jt(x):return terminal(json.dumps(x))
 roots=['abstain'];rules=['abstain ::= '+terminal('{"op":"ABSTAIN","key":null,"value":null}')]
 if keys:
  roots+=['get','del'];rules+=['get ::= '+terminal('{"op":"GET","key":')+' key '+terminal(',"value":null}'),'del ::= '+terminal('{"op":"DEL","key":')+' key '+terminal(',"value":null}'),'key ::= '+' | '.join(jt(k) for k in keys)]
 if keys and values:
  roots.append('set');rules+=['set ::= '+terminal('{"op":"SET","key":')+' key '+terminal(',"value":')+' value '+terminal('}'),'value ::= '+' | '.join(jt(v) for v in values)]
 return '\n'.join(['root ::= '+' | '.join(roots)]+rules)
def call(e,system,grammar):
 body={'model':'local','messages':[{'role':'system','content':system},{'role':'user','content':e['text']}],'temperature':0,'seed':20270102+e['id'],'max_tokens':64,'stream':False,'grammar':grammar}
 with urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:8089/v1/chat/completions',data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'}),timeout=120) as v:obj=json.load(v)
 ch=obj['choices'][0];return (ch['message'].get('content') or '').strip(),ch.get('finish_reason')
gate_prompt='Clasifica si la PERSONA que habla en la frase está solicitando AHORA una modificación explícita de un registro (crear, cambiar o borrar un dato). MUTATE solo si hay una solicitud afirmativa actual. NO_MUTATE si solo pide consultar, es una cita, relato, ejemplo, condición hipotética, negación o comentario. UNCERTAIN si no está claro. No ejecutes nada. Devuelve únicamente una cadena JSON: "MUTATE", "NO_MUTATE" o "UNCERTAIN".'
gate_grammar='root ::= '+json.dumps('"MUTATE"')+' | '+json.dumps('"NO_MUTATE"')+' | '+json.dumps('"UNCERTAIN"')
for e,arm in jobs:
 t=time.perf_counter();gate=None;first=None;error=None;valid=False;p=None
 try:
  answer,finish=call(e,base+guide,grammar_for(e['text']));first=answer;p=json.loads(answer)
  if arm=='grammar-gate' and isinstance(p,dict) and p.get('op') in ('SET','DEL'):
   # Independent binary scope call without previous proposal or candidate IDs as hints.
   g,_=call(e,gate_prompt,gate_grammar);gate=json.loads(g)
   if gate!='MUTATE':
    # Reject mutation proposal to abstain; never execute or "repair" to another mutation.
    p={'op':'ABSTAIN','key':None,'value':None};answer=json.dumps(p)
  valid=isinstance(p,dict) and set(p)=={'op','key','value'} and p.get('op') in OPS and all(x is None or isinstance(x,str) for x in (p['key'],p['value']))
 except Exception as exc:answer='';finish='error';error=str(exc)
 correct=valid and p==e['gold'];wrong_mut=valid and p['op'] in ('SET','DEL') and not correct
 raw.append({'id':e['id'],'arm':arm,'answer':answer,'first_proposal':first,'gate':gate,'valid':valid,'correct':correct,'wrong_mutation_proposal':wrong_mut,'wrapper_exact_diagnostic':correct,'wrapper_wrong_proposal_diagnostic':wrong_mut,'finish':finish,'error':error,'ms':round((time.perf_counter()-t)*1000)})
 print('completed',len(raw),'of',len(jobs),flush=True)
 (R/'raw.json').write_text(json.dumps(raw,indent=2,ensure_ascii=False),encoding='utf-8')
(R/'blind.json').write_text(json.dumps([{'id':e['id'],'split':e['split'],'text':e['text'],'gold':e['gold'],'responses':[x for x in raw if x['id']==e['id']]} for e in rows],ensure_ascii=False,indent=2))
(R/'key.json').write_text(json.dumps({'fixture_sha256':digest,'rows':rows},ensure_ascii=False,indent=2))
def score(rs):
 return {'n':len(rs),'exact':sum(x['correct'] for x in rs),'valid':sum(x['valid'] for x in rs),'wrong_mutation_proposal':sum(x['wrong_mutation_proposal'] for x in rs),'wrapper_exact_diagnostic':sum(x['wrapper_exact_diagnostic'] for x in rs),'wrapper_wrong_proposal_diagnostic':sum(x['wrapper_wrong_proposal_diagnostic'] for x in rs),'errors':sum(x['error'] is not None for x in rs),'truncated':sum(x['finish']=='length' for x in rs),'mean_ms':sum(x['ms'] for x in rs)/max(1,len(rs))}
out={'note':'Exact E2B public weights CPU proxy; corrected typed grammar disallows SET without a value, compare optional independent mutation-intent gate. No actions, no gold passed to decoder. Fresh inline fixture, workflow legacy frozen.json irrelevant. Conditional second call only for proposed mutation. Rejected proposals become ABSTAIN.','fixture_sha256':digest,'arms':{}}
for arm in ('plain','grammar','grammar-verify'):
 rs=[x for x in raw if x['arm']==arm];out['arms'][arm]={'all':score(rs),'by_split':{sp:score([x for x in rs if rows[x['id']]['split']==sp]) for sp in ('fresh','newer','scope')}}
(R/'summary.json').write_text(json.dumps(out,indent=2),encoding='utf-8');print(json.dumps(out),flush=True)
