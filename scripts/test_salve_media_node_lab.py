import base64, hashlib, json, pathlib, ssl, socket, http.client, threading, uuid, time, unittest, copy
from salve_media_node_lab import MediaApplication, MediaBackend, NodeServer, server_tls, private_read, validate_media
root=pathlib.Path(__file__).parent
fixtures=root.parent/'app'/'src'/'main'/'assets'/'node_media_lab'
def media(file,mime):
    b=file.read_bytes()
    return {'mime':mime,'data':base64.b64encode(b).decode(),'sha256':hashlib.sha256(b).hexdigest()}
def task(m=None,prompt='Responde hola'):
    t={'protocol':1,'id':str(uuid.uuid4()),'role':'OBSERVADOR','prompt':prompt,'max_tokens':100}
    if m is not None:t['media']=m
    return t
image=media(fixtures/'image03.png','image/png')
audio=media(fixtures/'audio01.wav','audio/wav')
class FakeBackend:
    model='fake'
    def ready(self):return True
    def generate(self,t):return 'OK'
class ContractTests(unittest.TestCase):
    def setUp(self):
        self.app=MediaApplication('t'*43,FakeBackend(),enabled={'image/png','image/jpeg','audio/wav'})
    def check(self,m): return self.app.validate(json.dumps(task(m)).encode())
    def test_legacy(self):self.assertNotIn('media',self.app.validate(json.dumps(task()).encode()))
    def test_png(self):self.assertEqual(self.check(image)['media']['mime'],'image/png')
    def test_wav(self):self.assertEqual(self.check(audio)['media']['mime'],'audio/wav')
    def test_disabled(self):
        with self.assertRaises(ValueError):validate_media(audio,{'image/png'})
    def test_bad_checksum(self):
        with self.assertRaises(ValueError):self.check({**image,'sha256':'0'*64})
    def test_wrong_mime(self):
        with self.assertRaises(ValueError):self.check({**image,'mime':'audio/wav'})
    def test_bad_b64(self):
        with self.assertRaises(ValueError):self.check({**image,'data':'???'})
    def test_remote_url(self):
        with self.assertRaises(ValueError):self.check({**image,'url':'https://example.com'})
    def test_oversize(self):
        with self.assertRaises(ValueError):self.check({**image,'data':'A'*270000})
    def test_wrong_token(self):
        status,_=self.app.handle('POST','/v1/generate','Bearer '+'x'*43,json.dumps(task(image)).encode());self.assertEqual(status,401)
    def test_duplicate(self):
        b=json.dumps(task(image)).encode()
        self.assertEqual(self.app.handle('POST','/v1/generate','Bearer '+'t'*43,b)[0],200)
        self.assertEqual(self.app.handle('POST','/v1/generate','Bearer '+'t'*43,b)[0],409)
    def test_unexpected_fields(self):
        t=task(image);t['url']='https://example.com'
        with self.assertRaises(ValueError):self.app.validate(json.dumps(t).encode())
if __name__=='__main__':unittest.main()
