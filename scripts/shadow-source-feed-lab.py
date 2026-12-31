"""SQLite source-side durable mutation receipt experiment; synthetic local database only."""
import sqlite3,tempfile,pathlib,uuid,hashlib,struct,json,time
temp=tempfile.TemporaryDirectory(prefix="salve-shadow-source-"); root=pathlib.Path(temp.name)
p=root/'synthetic_source_v3.sqlite'
assert not p.exists(), 'do not overwrite existing database'
c=sqlite3.connect(p,isolation_level=None); c.execute('PRAGMA journal_mode=WAL')
c.executescript('''
CREATE TABLE recuerdos(id INTEGER PRIMARY KEY AUTOINCREMENT, frase TEXT, emocion TEXT, intensidad INTEGER NOT NULL DEFAULT 0, etiquetas TEXT, binario TEXT, timestamp INTEGER NOT NULL DEFAULT 0);
CREATE TABLE shadow_source_meta(singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL, restore_complete INTEGER NOT NULL CHECK(restore_complete IN(0,1)));
CREATE TABLE shadow_source_changes(seq INTEGER PRIMARY KEY AUTOINCREMENT,id INTEGER NOT NULL, deleted INTEGER NOT NULL CHECK(deleted IN(0,1)));
CREATE INDEX shadow_source_latest ON shadow_source_changes(id,seq DESC);
CREATE TRIGGER shadow_insert AFTER INSERT ON recuerdos BEGIN INSERT INTO shadow_source_changes(id,deleted) VALUES(NEW.id,0); END;
CREATE TRIGGER shadow_delete AFTER DELETE ON recuerdos BEGIN INSERT INTO shadow_source_changes(id,deleted) VALUES(OLD.id,1); END;
CREATE TRIGGER shadow_update AFTER UPDATE ON recuerdos WHEN OLD.id IS NOT NEW.id OR OLD.frase IS NOT NEW.frase OR OLD.emocion IS NOT NEW.emocion OR OLD.intensidad IS NOT NEW.intensidad OR OLD.etiquetas IS NOT NEW.etiquetas OR OLD.binario IS NOT NEW.binario OR OLD.timestamp IS NOT NEW.timestamp BEGIN
 INSERT INTO shadow_source_changes(id,deleted) SELECT OLD.id,1 WHERE OLD.id IS NOT NEW.id;
 INSERT INTO shadow_source_changes(id,deleted) VALUES(NEW.id,0);
END;
''')
epoch=str(uuid.uuid4());c.execute('INSERT INTO shadow_source_meta VALUES(1,?,1)',(epoch,))
checks=[]
def check(name,b):
 assert b,name;checks.append(name);print('PASS',name,flush=True)
def watermark(db):return db.execute("SELECT epoch,restore_complete,coalesce((SELECT seq FROM sqlite_sequence WHERE name=?),0) FROM shadow_source_meta",("shadow_source_changes",)).fetchone()
def fingerprint(row):
 # Hash of length-prefixed type-tagged fields; synthetic only; real data would require keyed protected storage.
 h=hashlib.sha256()
 for v in row:
  b=json.dumps(v,ensure_ascii=False,separators=(',',':')).encode();h.update(struct.pack('>I',len(b)));h.update(b)
 return h.hexdigest()
def read_page(db,after,maxn=128):
 assert 1<=maxn<=128
 db.execute('BEGIN')
 try:
  epoch,complete,high=watermark(db)
  if not complete:return ('RESTORING',epoch,after,[])
  rows=db.execute('SELECT seq,id,deleted FROM shadow_source_changes WHERE seq>? ORDER BY seq LIMIT ?', (after,maxn)).fetchall()
  if not rows:return ('READY' if after==high else 'GAP',epoch,after,[])
  if [r[0] for r in rows]!=list(range(after+1,rows[-1][0]+1)):return ('GAP',epoch,after,[])
  # Only final mutation for an ID within this source snapshot is eligible. Later mutations remain queued.
  out=[]
  for seq,id,deleted in rows:
   last=db.execute('SELECT seq,deleted FROM shadow_source_changes WHERE id=? ORDER BY seq DESC LIMIT 1',(id,)).fetchone()
   if last[0]!=seq:
    out.append((seq,id,'superseded',None));continue
   row=db.execute('SELECT id,frase,emocion,intensidad,etiquetas,binario,timestamp FROM recuerdos WHERE id=?',(id,)).fetchone()
   if deleted:
    if row is not None:return ('INVALID',epoch,after,[])
    out.append((seq,id,'delete',None))
   else:
    if row is None:return ('INVALID',epoch,after,[])
    out.append((seq,id,'upsert',fingerprint(row)))
  return ('READY' if rows[-1][0]==high else 'MORE',epoch,rows[-1][0],out)
 finally:db.execute('COMMIT')
c.execute('INSERT INTO recuerdos(frase, timestamp) VALUES(?,?)',('synthetic A',100)); check('insert receipt same transaction',watermark(c)[2]==1)
old=read_page(c,0)[3][0]
c.execute('UPDATE recuerdos SET frase=? WHERE id=1',('synthetic B',));check('same timestamp edit changes revision and digest',read_page(c,1)[3][0][3]!=old[3])
c.execute('UPDATE recuerdos SET frase=frase WHERE id=1');check('no-op update does not reindex',watermark(c)[2]==2)
c.execute('BEGIN');c.execute('DELETE FROM recuerdos WHERE id=1');c.execute('ROLLBACK');check('rollback also rolls mutation receipt back',watermark(c)[2]==2 and c.execute('SELECT count(*) FROM recuerdos').fetchone()[0]==1)
c.execute('DELETE FROM recuerdos WHERE id=1');check('explicit delete coalesces old edits',read_page(c,0)[3]==[(1,1,'superseded',None),(2,1,'superseded',None),(3,1,'delete',None)])
check('partial page defers superseded receipt',read_page(c,0,1)[0]=='MORE' and read_page(c,0,1)[3]==[(1,1,'superseded',None)])
c.execute('INSERT INTO recuerdos(id,frase,timestamp) VALUES(1,?,?)',('synthetic C',100));check('id reuse gets new mutation not stale identity',read_page(c,0)[3][-1][:3]==(4,1,'upsert'))
c.execute('UPDATE shadow_source_meta SET restore_complete=0');check('cloud partial restore blocks snapshot, not inferred deletion',read_page(c,0)[0]=='RESTORING');c.execute('UPDATE shadow_source_meta SET restore_complete=1')
c.close();c=sqlite3.connect(p,isolation_level=None);check('reopen preserves source epoch and sequence',watermark(c)==(epoch,1,4))
start=time.perf_counter();c.execute('BEGIN');c.executemany('INSERT INTO recuerdos(frase,timestamp) VALUES(?,?)',((f'synthetic episode {n}',n) for n in range(60000)));c.execute('COMMIT');insert_ms=(time.perf_counter()-start)*1000
start=time.perf_counter();pos=0;count=0;max_page=0
while True:
 state,e,new,ops=read_page(c,pos);assert e==epoch and state in ('READY','MORE');count+=sum(op[2]=='upsert' for op in ops);max_page=max(max_page,len(ops));pos=new
 if state=='READY':break
scan_ms=(time.perf_counter()-start)*1000
check('60,001 source rows matched without storing text in change feed',count==60001 and c.execute('SELECT count(*) FROM recuerdos').fetchone()[0]==60001)
check('bounded pages and idle zero operations',max_page<=128 and read_page(c,pos)[3]==[])
# Concurrent writer: checkpoint cannot publish if highwater advanced after snapshot.
other=sqlite3.connect(p,isolation_level=None);other.execute('UPDATE recuerdos SET frase=? WHERE id=1',('synthetic D',));check('concurrent writer advances watermark',watermark(c)[2]==pos+1);other.close()
# Any missing sequence is fail-closed, not a silently incomplete feed.
c.execute('DELETE FROM shadow_source_changes WHERE seq=?',(pos+1,));check('missing newest receipt detected at actual checkpoint',read_page(c,pos)[0]=='GAP')
c.close();out={'checks':checks,'source_rows':60001,'insert_ms':round(insert_ms,2),'scan_ms':round(scan_ms,2),'max_page':max_page,'database_bytes':p.stat().st_size,'scope':'PC SQLite synthetic; not Room, not pCloud or production; append-only log requires safe checkpoint-based compaction'};print(json.dumps(out,indent=2),flush=True)



