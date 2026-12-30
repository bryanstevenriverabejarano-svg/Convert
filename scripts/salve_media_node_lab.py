"""Opt-in synthetic-only prototype. No change to stable Android APK or node."""
from __future__ import annotations
import base64, binascii, hashlib, io, json, pathlib, sys, wave
from PIL import Image
ROOT=pathlib.Path(__file__).parent

from salve_compute_node import ComputeApplication, LocalBackend, NodeServer, NodeError, server_tls, private_read, MAX_BODY, MAX_TEXT
MAX_MEDIA=196000
MEDIA_KINDS={'image/png','image/jpeg','audio/wav'}
def validate_media(media, enabled):
    if not isinstance(media,dict) or set(media)!={'mime','data','sha256'}: raise ValueError('media fields')
    mime=media['mime']
    if not isinstance(mime,str) or mime not in enabled or mime not in MEDIA_KINDS: raise ValueError('media not enabled')
    if not isinstance(media['data'],str) or len(media['data'])>4*((MAX_MEDIA+2)//3): raise ValueError('media length')
    try: raw=base64.b64decode(media['data'],validate=True)
    except (ValueError,binascii.Error): raise ValueError('invalid base64')
    if not raw or len(raw)>MAX_MEDIA or not isinstance(media['sha256'],str) or hashlib.sha256(raw).hexdigest()!=media['sha256']: raise ValueError('invalid checksum')
    if mime.startswith('image/'):
        try:
            with Image.open(io.BytesIO(raw)) as im:
                if im.format!={'image/png':'PNG','image/jpeg':'JPEG'}[mime] or not (1<=im.width<=1024 and 1<=im.height<=1024) or getattr(im,'is_animated',False): raise ValueError('image shape')
                im.verify()
        except Exception as e: raise ValueError('invalid image') from e
    else:
        try:
            with wave.open(io.BytesIO(raw),'rb') as w:
                if w.getnchannels()!=1 or w.getsampwidth()!=2 or w.getframerate()!=16000 or w.getcomptype()!='NONE' or not 1<=w.getnframes()<=96000: raise ValueError('audio shape')
                if len(w.readframes(w.getnframes()))!=w.getnframes()*2:raise ValueError('truncated audio')
        except Exception as e: raise ValueError('invalid wav') from e
    return media
class MediaApplication(ComputeApplication):
    def __init__(self,*args,enabled=(),**kwargs):
        self.enabled=frozenset(enabled)
        if not self.enabled<=MEDIA_KINDS: raise ValueError('invalid media mode')
        super().__init__(*args,**kwargs)
    def validate(self,body):
        if len(body)>MAX_BODY:raise ValueError('body length')
        task=json.loads(body)
        if not isinstance(task,dict):raise ValueError('task type')
        if 'media' not in task:return super().validate(body)
        media=task.pop('media')
        task=super().validate(json.dumps(task).encode())
        task['media']=validate_media(media,self.enabled)
        return task
    def handle(self,method,path,authorization,body=b'',known_location=None):
        status,res=super().handle(method,path,authorization,body,known_location)
        if status==200 and path=='/v1/health' and method=='GET':
            res['media_mimes']=sorted(self.enabled) if res['ready'] else []
            res['max_media_bytes']=MAX_MEDIA
        return status,res
class MediaBackend(LocalBackend):
    def generate(self,task):
        if 'media' not in task:return super().generate(task)
        media=task['media']; mime=media['mime']
        if mime.startswith('image/'):
            item={'type':'image_url','image_url':{'url':'data:'+mime+';base64,'+media['data']}}
        else:item={'type':'input_audio','input_audio':{'data':media['data'],'format':'wav'}}
        response=self.request('POST','/v1/chat/completions',{
            'model':self.model,'stream':False,'max_tokens':min(180,task['max_tokens']),
            'temperature':0,'messages':[{'role':'user','content':[{'type':'text','text':task['prompt']},item]}]})
        try:
            choice=response['choices'][0]
            text=choice['message']['content']
            if choice.get('finish_reason')!='stop' or not isinstance(text,str) or not text.strip() or len(text)>MAX_TEXT:raise NodeError('invalid media result')
            return text
        except (KeyError,TypeError,IndexError) as e:raise NodeError('invalid media result') from e
def main():
    import argparse
    parser=argparse.ArgumentParser(description="Local experimental Salve media node; not a production replacement.")
    parser.add_argument("--backend",required=True)
    parser.add_argument("--model",required=True)
    parser.add_argument("--port",type=int,default=18444)
    parser.add_argument("--tls-cert",required=True)
    parser.add_argument("--tls-key",required=True)
    parser.add_argument("--client-ca",required=True)
    parser.add_argument("--token-file",required=True)
    parser.add_argument("--enable-media",action="store_true",required=True)
    args=parser.parse_args()
    token=private_read(args.token_file).decode().strip()
    app=MediaApplication(token,MediaBackend(args.backend,args.model,timeout=40),
        enabled={"image/png","image/jpeg","audio/wav"},hourly_limit=30)
    tls=server_tls(args.tls_cert,args.tls_key,args.client_ca)
    # This experiment intentionally listens only on the host loopback.
    with NodeServer(("127.0.0.1",args.port),app,tls=tls) as srv:srv.serve_forever()
if __name__=="__main__":main()
