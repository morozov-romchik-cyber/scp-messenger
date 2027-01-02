"""Run the Android inbox and queue SQL on a synthetic SQLite database."""
from pathlib import Path
import re
import sqlite3

root = Path(__file__).resolve().parents[1]
source = root / 'app/src/main/java/com/scp/messenger/LocalStore.kt'
kt = source.read_text(encoding="utf-8")
db = sqlite3.connect(':memory:')
for sql in re.findall(r'db.execSQL\("([^"]+)"\)', kt):
    if sql.startswith(('CREATE TABLE IF NOT EXISTS stories124(', 'CREATE TABLE messages ', 'CREATE TABLE IF NOT EXISTS timers(', 'CREATE TABLE IF NOT EXISTS seen_media(')):
        db.execute(sql)
for sql in re.findall(r'db.execSQL\("(CREATE INDEX IF NOT EXISTS (?:outbox700|inbox700)[^"]+)"\)', kt):
    db.execute(sql)

def query(method):
    segment = kt.split("fun " + method + "(",1)[1]
    return re.search(r'rawQuery\(("{1,3})(.*?)\1',segment,re.S).group(2)

def expect(value, wanted):
    if value != wanted:
        raise AssertionError((value,wanted))

rows = [
    ('a','one','text',0,'delivered'), ('b','one','file',0,'offered'),
    ('c','two','text',0,'delivered'), ('d','one','file',0,'delivered'),
    ('e','one','text',1,'delivered'), ('f','two','text',0,'read'),
    ('g','two','text',0,'hidden'), ('h','two','text',0,'revoked'),
    ('i','two','text',0,'delivered'), ('j','one','text',1,'pending'),
    ('k','two','control',0,'delivered'), ('l','one','file',0,'download_requested')
]
db.executemany("INSERT INTO messages(id,peer,kind,outgoing,state,body,created_at) VALUES(?,?,?,?,?,'',0)",rows)
db.execute("INSERT INTO seen_media VALUES('d')")
db.execute("INSERT INTO timers VALUES('i',1000)")
inbox=query('unread600')
expect(dict(db.execute(inbox, ('999',))),{'one':3,'two':2})
expect(dict(db.execute(inbox, ('1000',))),{'one':3,'two':1})
visible=query('markVisibleRead').replace('$slots','?,?,?,?,?')
expect(set(db.execute(visible,('one','a','b','c','d','e'))),{('a','text'),('b','file')})
db.execute("UPDATE messages SET state='read' WHERE id='a'")
db.execute("INSERT INTO seen_media VALUES('b')")
expect(dict(db.execute(inbox, ('1000',))),{'one':1,'two':1})
outbox=query('pendingPeers700')
expect(list(db.execute(outbox)),[('one',)])
db.execute("UPDATE messages SET state='delivered' WHERE id='j'")
expect(list(db.execute(outbox)),[])
print('SQLite inbox, seen files, expiration, isolation and outbox checks passed')

db.execute("INSERT INTO stories124 VALUES('c'),('l')")
expect(dict(db.execute(inbox, ('1000',))),{})
db.execute("UPDATE messages SET state='pending' WHERE id='j'")
db.execute("INSERT INTO stories124 VALUES('j')")
expect(list(db.execute(query('queuedCount'),('one',))),[])
expect(list(db.execute(outbox)),[('one',)])
