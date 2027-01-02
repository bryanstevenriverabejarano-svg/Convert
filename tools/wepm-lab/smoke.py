import json,pathlib,subprocess,time,os,sys
from PIL import Image
root=pathlib.Path.cwd()
out=root/'build'/'wepm-result'
model=root/'build'/'wepm-model'
script=root/'build'/'wepm'/'inference'/'infer_cpu.py'
base=[sys.executable,str(script),'--model',str(model),'--local-files-only','--threads','4','--gguf-variant','q4']
Image.new('RGB',(160,160),(255,0,0)).save(out/'red.png')
decision={'state':'La usuaria quiere recuperar una foto guardada localmente, sin enviar nada a la nube.','questions':{'q':{'type':'choice','instructions':'Elige la capacidad que satisface la solicitud respetando sus restricciones.','criteria':{'local':'Recuperar foto almacenada en el dispositivo.','upload':'Publicar foto en una red social.','cloud':'Subir foto a la nube.'}}}}
(out/'decision-input.json').write_text(json.dumps(decision,ensure_ascii=False),encoding='utf8')
cases=[
 ('chat',[ '--task','generate','--prompt','Responde en español en dos frases: ¿qué hace una biblioteca y cómo ayudarías a organizarla?','--max-new-tokens','96']),
 ('vision',['--task','generate','--image',str(out/'red.png'),'--prompt','¿De qué color es esta imagen? Responde solo el color en español.','--max-new-tokens','16']),
 ('decision',['--task','decision','--decision-json',str(out/'decision-input.json')]),
 ('embed-a',['--task','embed','--prompt','Una biblioteca con muchos libros','--embedding-dim','256']),
 ('embed-b',['--task','embed','--prompt','Estanterías de libros en una biblioteca','--embedding-dim','256']),
 ('embed-c',['--task','embed','--prompt','Motor de un automóvil de gasolina','--embedding-dim','256'])
]
results=[]
for name,opts in cases:
    dest=out/(name+'.json'); start=time.monotonic()
    with (out/(name+'.log')).open('wb') as log:
        try:
            p=subprocess.run(['/usr/bin/time','-v',*base,*opts,'--output',str(dest)],stdout=log,stderr=subprocess.STDOUT,timeout=240)
            code=p.returncode
        except subprocess.TimeoutExpired:code=124
    results.append(dict(case=name,returncode=code,wall_ms=round((time.monotonic()-start)*1000),output_exists=dest.exists()))
    (out/'smoke-summary.json').write_text(json.dumps(results,indent=2),encoding='utf8')
    print(results[-1],flush=True)
