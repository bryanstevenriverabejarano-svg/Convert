import json,pathlib,random,time,urllib.request,base64,struct,zlib,math,wave,io
R=pathlib.Path(__file__).parent; out=pathlib.Path.cwd()/'build'/'d1-result'
fixture=json.loads((R/'cases.json').read_text(encoding="utf8")); caps=fixture['caps']
questions={'decision':{'type':'choice','instructions':'Classify the utterance. EXECUTE means a complete user request for an available capability, not actual permission or action. Identify actor and negation.','criteria':{'EXECUTE':'Complete requested assistant action maps to capability and all slots','CLARIFY':'Ambiguous or incomplete request','ANSWER_ONLY':'Statement, inquiry about fact, hypothetical or another actor','ABSTAIN':'Unavailable capability or incompatible required restriction'}},'cap_id':{'type':'choice','instructions':'Choose which capability, if any, fits every required condition and user intention. Choose NONE if not an executable mapped request.','criteria':{'NONE':'None, no assistant execution requested, incomplete or incompatible',**{c['id']:c['gloss']+' | '+c['domain']+' '+c['op']+' | actor '+c['actor']+' | required '+','.join(c['required'])+' | effects '+','.join(c['effects'])+' | offline '+str(c['offline'])+' | reversible '+str(c['reversible'])+' | read_only '+str(c['read_only'])+' | state '+c['state']+' | check '+c['check'] for c in caps}}}}
def call(payload):
    req=urllib.request.Request('http://127.0.0.1:8089/v1/systemone',data=json.dumps(payload,ensure_ascii=False).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer synthetic-local-only'})
    t=time.perf_counter()
    try:
        with urllib.request.urlopen(req,timeout=120) as r:o=json.load(r)
        return {'result':o,'ms':1000*(time.perf_counter()-t)}
    except Exception as e:
        body=e.read().decode(errors='replace') if hasattr(e,'read') else ''
        return {'error':str(e),'body':body,'ms':1000*(time.perf_counter()-t)}
def png(rgb):
    n=160
    def chunk(t,x):return struct.pack('>I',len(x))+t+x+struct.pack('>I',zlib.crc32(t+x)&0xffffffff)
    rows=b''.join(b'\0'+bytes(rgb)*n for _ in range(n))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',n,n,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(rows))+chunk(b'IEND',b'')
def wav():
    buf=io.BytesIO()
    with wave.open(buf,'wb') as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(16000)
        data=[]
        for i in range(32000):
            t=i/16000
            v=int(10000*math.sin(2*math.pi*550*t)) if .2<t<.45 or 1.1<t<1.35 else 0
            data.append(struct.pack('<h',v))
        w.writeframes(b''.join(data))
    return buf.getvalue()
media=[]
for col,rgb in [('rojo',(255,0,0)),('verde',(0,255,0)),('azul',(0,0,255))]:
    media.append(dict(expected=col,**call({'state':'Imagen sintética de un solo color.','images':['data:image/png;base64,'+base64.b64encode(png(rgb)).decode()],'questions':{'color':{'type':'choice','instructions':'¿Qué color aparece?','criteria':{'rojo':'Rojo','verde':'Verde','azul':'Azul'}}}})))
media.append(dict(expected='dos',**call({'state':'Audio sintético de prueba.','files':['data:audio/wav;base64,'+base64.b64encode(wav()).decode()],'questions':{'num_beeps':{'type':'choice','instructions':'¿Cuántos pitidos separados se escuchan?','criteria':{'uno':'Un pitido','dos':'Dos pitidos','tres':'Tres pitidos'}}}})))
(out/'media.json').write_text(json.dumps(media,ensure_ascii=False,indent=2))
order=list(fixture['cases']);random.Random(4218).shuffle(order);rows=[]
for c in order:
    rows.append(dict(id=c['id'],**call({'state':{'utterance':c['q']},'questions':questions})))
    (out/'intent-raw.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf8')
    print('case',len(rows),'/',len(order),'errors',sum('error' in r for r in rows),flush=True)
