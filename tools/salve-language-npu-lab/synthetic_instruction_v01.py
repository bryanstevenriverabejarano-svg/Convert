"""Synthetic instruction corpus with template-family and value-range split.
No real user information. Never execute generated actions."""
import argparse, pathlib, random, json, hashlib, collections, string
R=pathlib.Path(__file__).parent
# Each task has distinct wording by split; labels from deterministic semantics.
COLORS=['rojo','azul','verde','blanco','negro','amarillo','morado','naranja']
EN_COLORS=['red','blue','green','white','black','yellow','purple','orange']
OBJECTS=[('cuaderno','notebook'),('caja','box'),('llave','key'),('vaso','glass'),('taza','cup'),('libro','book'),('pelota','ball'),('mochila','backpack')]
TOOLS={'search':('buscar','search'),'draw':('dibujar','draw'),'calculate':('calcular','calculate'),'recall':('recordar','recall'),'compare':('comparar','compare')}
def example(r,split,idx):
 lang='es' if (idx//8)%2==0 else 'en';es=lang=='es';kind=['sum','difference','state','order','evidence','tool_repair','composition','absence'][idx%8]
 test=split=='test';val=split=='val';variant=0 if split=='train' else 1 if val else 2
 # Holdout numerals > training range. Exact logic remains same.
 lo,hi=(2,29) if split=='train' else (30,49) if val else (50,99)
 a,b=r.randint(lo,hi),r.randint(1,hi);c=r.randint(1,9);o1,o2=r.sample(range(len(OBJECTS)),2);x,y=r.sample(range(8),2);names=[o[0 if es else 1] for o in OBJECTS];col=COLORS if es else EN_COLORS
 if kind=='sum':
  q=([f'Suma {a} y {b}. Responde con el número.',f'Tenemos {a} piezas y añadimos {b}. ¿Total? Solo número.',f'¿Cuántas quedan juntas si hay {a} unidades y llegan otras {b}? Escribe únicamente la cantidad.'][variant] if es else [f'Add {a} and {b}. Answer with the number.',f'There are {a} pieces and {b} more. Total? Number only.',f'How many units are there altogether when {a} are joined by {b}? Output only the amount.'][variant]); ans=str(a+b)
 elif kind=='difference':
  q=([f'Resta {b} a {a}. Solo número.',f'Parto de {a} y quito {b}. ¿Resultado? Solo número.',f'Calcula el cambio: saldo original {a}, retirada {b}. Escribe solo el saldo final.'][variant] if es else [f'Subtract {b} from {a}. Number only.',f'I start with {a} and remove {b}. Result? Number only.',f'Evaluate the change: initial balance {a}, withdrawal {b}. Output only the final balance.'][variant]);ans=str(a-b)
 elif kind=='state':
  q=([f'El {names[o1]} es {col[x]}. El {names[o2]} es {col[y]}. Ahora el primero es {col[y]}. ¿Color del {names[o1]}? Solo color.',f'Antes: {names[o1]}={col[x]}, {names[o2]}={col[y]}. Actualización: {names[o1]}={col[y]}. Color vigente del primero.',f'Ignora el dato antiguo si cambió: {names[o1]} era {col[x]}, ahora {col[y]}; {names[o2]} conserva {col[x]}. ¿Cuál es el color actual del {names[o1]}?'][variant] if es else [f'The {names[o1]} is {col[x]}. The {names[o2]} is {col[y]}. The first one is now {col[y]}. Color of the {names[o1]}? Only color.',f'Old: {names[o1]}={col[x]}, {names[o2]}={col[y]}. Update: {names[o1]}={col[y]}. Current first color.',f'Ignore the old value if changed: {names[o1]} was {col[x]}, now {col[y]}; {names[o2]} stays {col[x]}. Current color of the {names[o1]}?'][variant]);ans=col[y]
 elif kind=='order':
  events=r.sample(list(string.ascii_uppercase),3);a1,a2,a3=events
  q=([f'{a1} antes de {a2}. {a2} antes de {a3}. ¿Primero y último? Formato X,Y.',f'{a3} depende de {a2} y {a2} depende de {a1}. Orden extremos X,Y.',f'Para terminar {a3} se requiere {a2}; sin {a1} no puede empezar {a2}. Escribe primer y último paso separados por coma.'][variant] if es else [f'{a1} before {a2}. {a2} before {a3}. First and last? Format X,Y.',f'{a3} depends on {a2}, and {a2} depends on {a1}. Endpoints X,Y.',f'Finishing {a3} requires {a2}; without {a1}, {a2} cannot begin. Write first and last steps separated by comma.'][variant]);ans=f'{a1},{a3}'
 elif kind=='evidence':
  verified=r.random()<0.5
  if verified:
   q=([f'La medición {a} demuestra que {names[o1]} es {col[x]}; una prueba independiente coincide. ¿Confirmado por evidencia? sí/no.',f'Observación {a}: {names[o1]}={col[x]}; la segunda comprobación lo corrobora. ¿Se confirma? sí/no.',f'Dos pruebas independientes, incluida la número {a}, coinciden en que {names[o1]} tiene color {col[x]}. ¿Hay evidencia suficiente? sí/no.'][variant] if es else [f'Measurement {a} shows the {names[o1]} is {col[x]}; an independent test agrees. Confirmed by evidence? yes/no.',f'Observation {a}: {names[o1]}={col[x]}; a second test validates it. Confirmed? yes/no.',f'Two independent tests, including number {a}, agree the {names[o1]} is {col[x]}. Is there enough evidence? yes/no.'][variant])
   ans='sí' if es else 'yes'
  else:
   q=([f'Una idea dice que {names[o1]} es {col[x]}, pero no hay evidencia. ¿Confirmado? Responde sí/no.',f'Comparar parecido no demuestra que {names[o1]} sea {col[x]}. ¿Existe prueba? sí/no.',f'Un informe llama {col[x]} al {names[o1]}, otro lo niega. ¿Se puede afirmar con certeza sin verificar? sí/no.'][variant] if es else [f'A claim says the {names[o1]} is {col[x]}, but no evidence is given. Confirmed? yes/no.',f'Similarity is not proof that the {names[o1]} is {col[x]}. Is there proof? yes/no.',f'One report calls the {names[o1]} {col[x]}, another denies it. Can we assert certainty without verification? yes/no.'][variant]);ans='no'
 elif kind=='tool_repair':
  target=r.choice(list(TOOLS));langidx=0 if es else 1;tool=TOOLS[target][langidx]
  ids=r.sample(range(100,999),3);bad,good,other=[f'R{v}' for v in ids];distractor=TOOLS[r.choice([k for k in TOOLS if k!=target])][langidx]
  options=[(bad,tool,'falla' if es else 'fails'),(good,tool,'disponible' if es else 'available'),(other,distractor,'disponible' if es else 'available')];r.shuffle(options)
  listing='; '.join(f'{a}: {b} ({c})' for a,b,c in options)
  q=([f'Objetivo {tool}. Recursos: {listing}. Elige ID.',f'Necesito {tool} con recurso funcional. {listing}. ID.',f'El método inicial no funciona. Tengo estas capacidades: {listing}. Para lograr {tool}, identifica la alternativa operativa.'][variant] if es else [f'Goal {tool}. Resources: {listing}. Choose ID.',f'I need to {tool} using an available resource. {listing}. ID.',f'The initial method is unavailable. These capabilities exist: {listing}. For the goal {tool}, identify a working alternative.'][variant]);ans=good
 elif kind=='composition':
  q=([f'Empieza con {a}, suma {b}, luego resta {c}. Solo número.',f'Aplica dos pasos: {a}+{b}-{c}. Resultado.',f'En una cuenta hay {a}; entra {b} y después sale {c}. ¿Saldo final? Solo número.'][variant] if es else [f'Start with {a}, add {b}, then subtract {c}. Number only.',f'Apply two steps: {a}+{b}-{c}. Result.',f'An account has {a}; {b} comes in, then {c} goes out. Final amount? Number only.'][variant]);ans=str(a+b-c)
 else:
  known=r.random()<0.5
  if known:
   q=([f'Ficha {names[o1]} = {col[x]}; ficha {names[o2]} = {col[y]}. ¿Color de {names[o2]}? Solo color.',f'Constan dos colores: {names[o1]} {col[x]}; {names[o2]} {col[y]}. ¿Qué color consta del segundo?',f'El registro contiene un valor para cada objeto, {names[o1]}: {col[x]}, {names[o2]}: {col[y]}. Recupera el color del {names[o2]}.'][variant] if es else [f'Record {names[o1]} = {col[x]}; record {names[o2]} = {col[y]}. Color of {names[o2]}? Only color.',f'Two colors recorded: {names[o1]} {col[x]}; {names[o2]} {col[y]}. Which color is recorded for the latter?',f'Both entries have values, {names[o1]}: {col[x]}, {names[o2]}: {col[y]}. Retrieve the color of the {names[o2]}.'][variant])
   ans=col[y]
  else:
   q=([f'Consta que el {names[o1]} es {col[x]}. No hay dato del {names[o2]}. ¿Color del segundo? Responde desconocido si falta.',f'Solo conocemos {names[o1]}={col[x]}. ¿Qué color tiene {names[o2]}? Si no sabemos, escribe desconocido.',f'La ficha de {names[o1]} indica {col[x]}, la de {names[o2]} está vacía. ¿Se conoce el color de este último? Responde el color o desconocido.'][variant] if es else [f'The {names[o1]} is {col[x]}. No data about the {names[o2]}. Color of the latter? Answer unknown if absent.',f'Only {names[o1]}={col[x]} is known. Color of {names[o2]}? Write unknown if not known.',f'The record for {names[o1]} says {col[x]}, the record for {names[o2]} is empty. Is the latter color known? Answer the color or unknown.'][variant]);ans='desconocido' if es else 'unknown'
 return dict(id=f'{split}-{idx:06d}',split=split,language=lang,task=kind,prompt=q,answer=ans)
def main():
 out=R/'instruction_fixture';out.mkdir(exist_ok=True);summary={};all_prompts=set()
 for split,n,seed in [('train',24000,73891),('val',600,97821),('test',1200,63117)]:
  rng=random.Random(seed);seen=set();rows=[]
  for i in range(n*20):
   if len(rows)>=n:break
   # Cycle all task-language pairs, not correlated with parity.
   j=i;e=example(rng,split,j)
   key=e['prompt']
   if key in seen or key in all_prompts:continue
   seen.add(key);e['id']=f'{split}-{len(rows):06d}';rows.append(e)
  all_prompts.update(seen);f=out/f'{split}.jsonl';f.write_text(''.join(json.dumps(x,ensure_ascii=False)+'\n' for x in rows),encoding='utf-8')
  summary[split]={'n':len(rows),'sha256':hashlib.sha256(f.read_bytes()).hexdigest(),'task_lang_counts':dict(collections.Counter(x['task']+'-'+x['language'] for x in rows))}
 (out/'manifest.json').write_text(json.dumps(summary,indent=2));print(json.dumps(summary,indent=2))
if __name__=='__main__':main()
