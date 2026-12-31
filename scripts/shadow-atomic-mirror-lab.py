"""Atomic source mirror + checkpoint across a simulated migration/restart matrix; fabricated DBs only."""
import sqlite3,tempfile,pathlib,uuid,hashlib,time,json,subprocess,sys,os,re
D='''CREATE TABLE recuerdos(id INTEGER PRIMARY KEY AUTOINCREMENT,frase TEXT,emocion TEXT,intensidad INTEGER,tags TEXT,binario TEXT,timestamp INTEGER);'''
F='''CREATE TABLE IF NOT EXISTS src_meta(singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL,ready INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS feed(seq INTEGER PRIMARY KEY AUTOINCREMENT,id INTEGER NOT NULL,deleted INTEGER NOT NULL CHECK(deleted IN(0,1)));
CREATE INDEX IF NOT EXISTS feed_last ON feed(id,seq DESC);
CREATE TRIGGER IF NOT EXISTS feed_add AFTER INSERT ON recuerdos BEGIN INSERT INTO feed(id,deleted) VALUES(NEW.id,0);END;
CREATE TRIGGER IF NOT EXISTS feed_del AFTER DELETE ON recuerdos BEGIN INSERT INTO feed(id,deleted) VALUES(OLD.id,1);END;
CREATE TRIGGER IF NOT EXISTS feed_edit AFTER UPDATE ON recuerdos WHEN OLD.id IS NOT NEW.id OR OLD.frase IS NOT NEW.frase OR OLD.emocion IS NOT NEW.emocion OR OLD.intensidad IS NOT NEW.intensidad OR OLD.tags IS NOT NEW.tags OR OLD.binario IS NOT NEW.binario OR OLD.timestamp IS NOT NEW.timestamp BEGIN INSERT INTO feed(id,deleted) SELECT OLD.id,1 WHERE OLD.id IS NOT NEW.id; INSERT INTO feed(id,deleted) VALUES(NEW.id,0);END;'''
M='''CREATE TABLE checkpoint(singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL,seq INTEGER NOT NULL);
CREATE TABLE mirror(id INTEGER PRIMARY KEY, rev INTEGER NOT NULL,kind TEXT NOT NULL,fingerprint TEXT);'''
def connect(path):
 c=sqlite3.connect(path,isolation_level=None,timeout=10);c.execute('PRAGMA journal_mode=WAL');return c
def migrate(c):
 # executescript has implicit commit; put explicit BEGIN/COMMIT INSIDE one script to ensure initial receipts + triggers atomic.
 epoch=str(uuid.uuid4()); c.executescript('BEGIN IMMEDIATE;'+F+f"INSERT INTO src_meta VALUES(1,'{epoch}',1); INSERT INTO feed(id,deleted) SELECT id,0 FROM recuerdos ORDER BY id; COMMIT;");return epoch
def watermark(c):return c.execute("SELECT epoch,ready,coalesce((SELECT seq FROM sqlite_sequence WHERE name='feed'),0) FROM src_meta").fetchone()
def fp(row):return hashlib.sha256(json.dumps(row,ensure_ascii=False,separators=(',',':')).encode()).hexdigest()
def read_page(c,after,limit=128):
 c.execute('BEGIN');
 try:
  epoch,ready,high=watermark(c)
  if not ready:return None
  rows=c.execute('SELECT seq,id,deleted FROM feed WHERE seq>? ORDER BY seq LIMIT ?',(after,limit)).fetchall()
  if not rows:return (epoch,after,after,[]) if after==high else None
  if [r[0] for r in rows]!=list(range(after+1,rows[-1][0]+1)):return None
  out=[]
  for seq,id,deleted in rows:
   last=c.execute('SELECT seq,deleted FROM feed WHERE id=? ORDER BY seq DESC LIMIT 1',(id,)).fetchone()
   if seq!=last[0]:out.append((seq,id,'superseded',None));continue
   row=c.execute('SELECT * FROM recuerdos WHERE id=?',(id,)).fetchone()
   if (row is None)!=bool(deleted):return None
   out.append((seq,id,'delete' if deleted else 'upsert',None if deleted else fp(row)))
  return epoch,after,rows[-1][0],out
 finally:c.execute('COMMIT')
def checkpoint(c):return c.execute('SELECT epoch,seq FROM checkpoint').fetchone()
def apply(c,batch,crash=None):
 if batch is None:return False
 epoch,start,end,ops=batch
 c.execute('BEGIN IMMEDIATE')
 if checkpoint(c)!=(epoch,start) or [op[0] for op in ops]!=list(range(start+1,end+1)):
  c.execute('ROLLBACK');return False
 for seq,id,kind,d in ops:
  if id<=0 or kind not in ('superseded','upsert','delete') or (kind=='upsert' and (not isinstance(d,str) or not re.fullmatch('[0-9a-f]{64}',d))) or (kind!='upsert' and d is not None):c.execute('ROLLBACK');return False
  if kind=='superseded':continue
  previous=c.execute('SELECT rev FROM mirror WHERE id=?',(id,)).fetchone()
  if previous and seq<=previous[0]:c.execute('ROLLBACK');return False
  c.execute('INSERT INTO mirror VALUES(?,?,?,?) ON CONFLICT(id) DO UPDATE SET rev=excluded.rev,kind=excluded.kind,fingerprint=excluded.fingerprint',(id,seq,kind,d))
 if crash=='before':os._exit(21)
 c.execute('UPDATE checkpoint SET seq=? WHERE singleton=1',(end,));c.execute('COMMIT')
 if crash=='after':os._exit(22)
 return True
def ready(source,mirror):
 epoch,restored,high=watermark(source);return bool(restored and checkpoint(mirror)==(epoch,high))
def exact(source,mirror):
 if not ready(source,mirror):return False
 orig={r[0]:fp(r) for r in source.execute('SELECT * FROM recuerdos')};copy={id:d for id,d in mirror.execute("SELECT id,fingerprint FROM mirror WHERE kind='upsert'")};return orig==copy
if len(sys.argv)>1 and sys.argv[1]=='child':
 c=connect(sys.argv[2]);batch=json.loads(pathlib.Path(sys.argv[3]).read_text());apply(c,batch,sys.argv[4]);sys.exit(1)
checks=[]
def check(name,b):assert b,name;checks.append(name);print('PASS',name,flush=True)
with tempfile.TemporaryDirectory(prefix='salve-atomic-mirror-') as tmp:
 root=pathlib.Path(tmp);s=connect(root/'source.sqlite');s.executescript(D);s.execute('BEGIN');s.executemany('INSERT INTO recuerdos(frase,emocion,intensidad,tags,binario,timestamp) VALUES(?,?,?,?,?,?)',((f'synthetic episode {n}',None,0,'[]',None,n) for n in range(60001)));s.execute('COMMIT')
 start=time.perf_counter();epoch=migrate(s);migration_ms=(time.perf_counter()-start)*1000
 check('initial migration covers pre-existing 60,001 synthetic rows',watermark(s)==(epoch,1,60001))
 m=connect(root/'mirror.sqlite');m.executescript(M);m.execute('INSERT INTO checkpoint VALUES(1,?,0)',(epoch,));
 first=read_page(s,0);before=root/'batch.json';before.write_text(json.dumps(first));m.close();cp=subprocess.run([sys.executable,__file__,'child',str(root/'mirror.sqlite'),str(before),'before'],capture_output=True,timeout=20);m=connect(root/'mirror.sqlite');check('process crash before checkpoint commits rolls back mirror mutations',cp.returncode==21 and checkpoint(m)==(epoch,0) and m.execute('SELECT count(*) FROM mirror').fetchone()[0]==0)
 m.close();cp=subprocess.run([sys.executable,__file__,'child',str(root/'mirror.sqlite'),str(before),'after'],capture_output=True,timeout=20);m=connect(root/'mirror.sqlite');check('process crash after atomic commit preserves rows and checkpoint',cp.returncode==22 and checkpoint(m)==(epoch,128) and m.execute('SELECT count(*) FROM mirror').fetchone()[0]==128)
 check('old replay after restart cannot overwrite checkpoint',not apply(m,first))
 check('incomplete mirror cannot release candidates',not ready(s,m))
 bad=(epoch,128,129,[(129,1,'upsert','bad')]);check('malformed receipt leaves checkpoint and indexed rows unchanged',not apply(m,bad) and checkpoint(m)==(epoch,128) and m.execute('SELECT count(*) FROM mirror').fetchone()[0]==128)
 # Change old ID while migration is being mirrored; replication still sees new receipt.
 s.execute('UPDATE recuerdos SET frase=? WHERE id=2',('synthetic correction',));s.execute('DELETE FROM recuerdos WHERE id=3');s.execute('INSERT INTO recuerdos(id,frase,intensidad,timestamp) VALUES(3,?,0,3)',('new synthetic source ID reused',))
 start=time.perf_counter();pages=0
 while not ready(s,m):
  batch=read_page(s,checkpoint(m)[1]);assert batch is not None and apply(m,batch);pages+=1
 scan_ms=(time.perf_counter()-start)*1000
 check('complete mirror fingerprints exactly match all live sources after edits/deletes/reinsert',exact(s,m))
 check('updated same old ID keeps latest durable revision',m.execute('SELECT rev FROM mirror WHERE id=2').fetchone()[0]==60002)
 check('reused ID points to new source version',m.execute('SELECT rev,kind FROM mirror WHERE id=3').fetchone()==(60004,'upsert'))
 old=checkpoint(m);s.execute('DELETE FROM recuerdos WHERE id=2');batch=read_page(s,old[1]);check('concurrent source change invalidates previous release',not ready(s,m));assert apply(m,batch)
 check('deletion receipt persists as tombstone',m.execute('SELECT kind FROM mirror WHERE id=2').fetchone()[0]=='delete' and exact(s,m))
 check('late old batch cannot resurrect source',not apply(m,batch) and m.execute('SELECT kind FROM mirror WHERE id=2').fetchone()[0]=='delete')
 s.execute('UPDATE src_meta SET ready=0');check('partial restore not publishable',not ready(s,m) and read_page(s,checkpoint(m)[1]) is None);s.execute('UPDATE src_meta SET ready=1')
 s.execute('UPDATE src_meta SET epoch=?',('new-database',));check('different epoch blocks publication and old checkpoint',not ready(s,m));s.close();m.close()
 report={'scope':'synthetic PC SQLite; no real Room/pCloud, Android or vector store integration','checks':checks,'migration_ms':round(migration_ms,2),'mirror_scan_ms':round(scan_ms,2),'pages_after_restart':pages,'page_max':128,'source_bytes':(root/'source.sqlite').stat().st_size,'mirror_bytes':(root/'mirror.sqlite').stat().st_size}
print(json.dumps(report,indent=2),flush=True)
