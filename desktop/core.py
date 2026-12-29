"""Desktop implementation of the Android directory and relay protocols."""
import base64, hashlib, json, os, re, sqlite3, time, urllib.request, urllib.error, uuid
from pathlib import Path
from cryptography.hazmat.primitives import hashes, serialization as ser
from cryptography.hazmat.primitives.asymmetric import ec, rsa, padding
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ORIGIN = 'https://scp-messenger-directory.morozov-romchik.workers.dev'
BLOCK = 88000
MAX_FILE = 32*1024*1024
OAEP = padding.OAEP(padding.MGF1(hashes.SHA1()),hashes.SHA256(),None)
def now(): return int(time.time()*1000)
def uid(): return str(uuid.uuid4())
def encode(b): return base64.b64encode(b).decode()
def decode(s): return base64.b64decode(s,validate=True)
def digest(b): return hashlib.sha256(b).hexdigest()
def pack(obj): return json.dumps(obj,ensure_ascii=False,separators=(',',':')).encode()
def public(k): return k.public_key().public_bytes(ser.Encoding.DER,ser.PublicFormat.SubjectPublicKeyInfo)
def private(k): return encode(k.private_bytes(ser.Encoding.DER,ser.PrivateFormat.PKCS8,ser.NoEncryption()))
def require(ok,why='invalid'):
    if not ok: raise ValueError(why)
def username(s):
    s=s.strip().removeprefix('@').lower()
    require(re.fullmatch('[a-z0-9_]{3,32}',s),'name')
    return s
def request(path,obj=None):
    req=urllib.request.Request(ORIGIN+path, None if obj is None else pack(obj),{'Content-Type':'application/json','User-Agent':'SCP-Desktop/0.4'})
    try:
        with urllib.request.urlopen(req,timeout=10) as r:
            return json.loads(r.read(262145))
    except urllib.error.HTTPError as e:
        try: reason=json.loads(e.read(4096))['error']
        except Exception: reason='network'
        raise ValueError(reason) from None

def canonical(b):
    return ('scp-relay-v1\n'+'\n'.join(str(b[k]) for k in ('action','sender','recipient','id','data','nonce','issuedAt'))).encode()
def verify(b,key,fp):
    raw=decode(key)
    require(digest(raw)==fp==b['sender'])
    k=ser.load_der_public_key(raw)
    require(isinstance(k,ec.EllipticCurvePublicKey) and k.key_size==256)
    k.verify(decode(b['signature']),canonical(b),ec.ECDSA(hashes.SHA256()))
def aad(src,dst,mid):return f'scp-envelope-v1\n{src}\n{dst}\n{mid}'.encode()
def encrypt(pub,src,dst,mid,payload):
    key,iv=os.urandom(32),os.urandom(12)
    return encode(pub.encrypt(key,OAEP)+iv+AESGCM(key).encrypt(iv,pack(payload),aad(src,dst,mid)))
def decrypt(key,item,dst):
    src,mid=item['sender'],item['id']
    require(item['recipient']==dst and str(uuid.UUID(mid))==mid)
    proof=json.loads(item['signature'])
    verify(dict(action='send',sender=src,recipient=dst,id=mid,data=item['data'],
                nonce=proof['nonce'],issuedAt=proof['issuedAt'],signature=proof['signature']),item['key'],src)
    data=decode(item['data'])
    aes=AESGCM(key.decrypt(data[:256],OAEP))
    return json.loads(aes.decrypt(data[256:268],data[268:],aad(src,dst,mid)))

class Vault:
    def __init__(self,path,password,create=False):
        if create:
            require(len(password)>=10,'password')
            path.touch(exist_ok=False,mode=0o600)
        else: require(path.is_file(),'missing')
        self.db=sqlite3.connect(path)
        if create:
            self.db.execute('CREATE TABLE vault(k TEXT PRIMARY KEY, v BLOB NOT NULL)')
            self.db.execute("INSERT INTO vault VALUES('salt',?)",(os.urandom(32),))
        salt=self.db.execute("SELECT v FROM vault WHERE k='salt'").fetchone()[0]
        self.aes=AESGCM(hashlib.scrypt(password.encode(),salt=salt,n=32768,r=8,p=1,maxmem=67108864,dklen=32))
    def put(self,k,v):
        iv=os.urandom(12)
        self.db.execute('INSERT OR REPLACE INTO vault VALUES(?,?)',(k,iv+self.aes.encrypt(iv,pack(v),k.encode())))
    def get(self,k):
        b=self.db.execute('SELECT v FROM vault WHERE k=?',(k,)).fetchone()[0]
        return json.loads(self.aes.decrypt(b[:12],b[12:],k.encode()))
    def archive(self,path,password):
        with open(path,'rb') as f,self.db:
            require(f.read(12)==b'\x00\x0aSCP-TEXT-1')
            aes=AESGCM(hashlib.pbkdf2_hmac('sha256',password.encode(),f.read(32),600000,32))
            for n in range(500001):
                length=int.from_bytes(f.read(4),'big')
                require(16<=length<=524304)
                data=aes.decrypt(n.to_bytes(12,'big'),f.read(length),b'SCP-TEXT-1')
                if not data:
                    require(not f.read(1))
                    return n
                row=json.loads(data)
                ident=digest(pack([row.get('owner259'),row['key']]))
                self.put('archive/'+ident,dict(body=str(row['text']),time=int(row['time']),mine=False))
            raise ValueError('invalid')
    def saved(self):
        return [self.get(k) for k, in self.db.execute("SELECT k FROM vault WHERE k LIKE 'archive/%' ORDER BY rowid DESC LIMIT 500")][::-1]

class Client:
    def __init__(self,root,name,password,create=False,api=request):
        self.api=api
        self.name=username(name)
        self.path=root/(self.name+'.sqlite')
        self.keys={}
        self.online=set()
        self.ready=False
        self.downloads={}
        if create:
            require(not self.path.exists(),'exists')
            require(self.name not in ('admin','sysadmin','helper','moderator'),'reserved_username')
            sign=ec.generate_private_key(ec.SECP256R1())
            box=rsa.generate_private_key(65537,2048)
            self.v=Vault(self.path,password,True)
            self.state=dict(sign=private(sign),box=private(box),peers={},out={},claimed=False,sid=uuid.uuid4().hex)
            self.save()
        else:
            self.v=Vault(self.path,password)
            try:self.state=self.v.get('state')
            except Exception:
                self.v.db.close()
                raise ValueError('wrong') from None
        self.sign,self.box=(ser.load_der_private_key(decode(self.state[k]),None) for k in ('sign','box'))
        self.fp=digest(public(self.sign))
        self.peers=self.state['peers']
        self.out=self.state['out']
        self.events=[]
        self.profile={}
        self.profile_due=0
        self.stats=None
        self.results=[]
        self.linked=False
        self.auto_files=True
        self.scan_due=0
        self.last_phone=0
        self.probe_id=uid()
        self.was_online=False
        self.routes={}
        self.existing=set()
        for fp,r in self.peers.items():
            if fp.startswith('m:'):
                self.existing.update((fp,m['id']) for m in r['rows'])
        if self.state.get('phone') and not self.state.get('v3'):
            self.state.update(v3=True,cursor=0,caught=False)
        if self.state.get('phone') and not self.state.get('v4'):
            self.state.update(v4=True,cursor=0,caught=False)
        self.next_page=0
        self.saved=self.v.saved()
    def save(self):
        with self.v.db:self.v.put('state',self.state)
    def signature(self,data):return encode(self.sign.sign(data,ec.ECDSA(hashes.SHA256())))
    def relay(self,action,recipient='',id='',data=''):
        b=dict(action=action,sender=self.fp,recipient=recipient,id=id,data=data,nonce=uid(),issuedAt=now())
        b['signature']=self.signature(canonical(b))
        return self.api('/v1/relay',b)
    def connect(self):
        if not self.state['claimed']:
            stamp=now()
            claim=dict(username=self.name,key=encode(public(self.sign)),issuedAt=stamp,
                signature=self.signature(f'scp-directory-claim-v1\n{self.name}\n{stamp}'.encode()))
            r=self.api('/v1/claim',claim)
            require(r['fingerprint']==self.fp and r['username']==self.name)
            self.state['claimed']=True
            self.save()
        self.relay('key',data=encode(public(self.box)))
        self.ready=True
    def add(self,name,expected=None):
        name=username(name)
        r=self.api('/v1/lookup?username='+name)
        fp=digest(decode(r['key']))
        require(r['username']==name and r['fingerprint']==fp and fp!=self.fp,'contact')
        require(not expected or expected==fp)
        require(not any(p['name']==name and f!=fp for f,p in self.peers.items()),'changed')
        self.peers.setdefault(fp,dict(name=name,rows=[],unread=0))
        self.save()
        try:self.relay('invite',fp)
        except Exception:pass
        return fp
    def send(self,fp,mid,payload):
        if fp not in self.keys:
            r=self.relay('get',fp)
            proof=r['proof']
            require(proof['action']=='key')
            verify(proof,r['key'],fp)
            k=ser.load_der_public_key(decode(proof['data']))
            require(isinstance(k,rsa.RSAPublicKey) and k.key_size==2048)
            self.keys[fp]=k
        self.relay('send',fp,mid,encrypt(self.keys[fp],self.fp,fp,mid,payload))
    def pair(self,name):
        phone=self.add(name)
        require(self.state.get('phone',phone)==phone,'changed')
        self.state.update(phone=phone,v3=True,v4=True)
        self.probe_id=uid()
        self.profile_due=0
        self.next_page=0
        self.save()
    def bridge(self,op,**kw):
        return dict(kind='rtc',event='desktop112',time=now(),op=op,**kw)
    def independent(self,fp):
        return fp.startswith('m:') and self.state.get('approvals',{}).get(fp[2:],0)>now()
    def card(self,fp):
        m=self.relay('staff',fp,data='member')
        return dict(role=m.get('role','user'),level=m.get('clearance',1),badge=m.get('badge',''),premium=m.get('premiumEnd',0)>now())
    def admin(self):
        require(self.profile.get('role') in ('sysadmin','admin','moderator'),'denied')
        if self.linked:
            self.send(self.state['phone'],uid(),self.bridge('stats113'))
        else:self.stats=self.relay('staff',self.fp,data='stats')
    def mirror(self,op,msg):
        return dict(kind='rtc',event='fromPC113',owner=self.state['phone'],op=op,msg=msg,time=now())
    def signal(self,fp,p):
        require(fp in self.peers and p.get('event') in ('offer','groupOffer','answer','ice','end','screen995'))
        p.update(kind='rtc',time=now(),video=True,share995=True,direct=False)
        if fp.startswith('m:'):
            if p['event']=='offer':self.routes[p['call']]=self.independent(fp)
            if self.routes.get(p['call']):return self.send(fp[2:],uid(),self.mirror('signal',p))
            p=self.bridge('signal',peer=fp[2:],msg=p)
            fp=self.state['phone']
        self.send(fp,uid(),p)
    def receive_rtc(self,fp,p):
        if p.get('event')=='mirror113':
            k='m:'+fp
            if not self.independent(k) or k not in self.peers or p.get('owner')!=self.state.get('phone'):return
            msg=p['msg']
            if p['op']=='signal':return self.receive_rtc(k,msg)
            if p['op']=='received':
                row=self.row(k,msg['id'],True)
                if row:row['status']='✓✓'
            if p['op']=='text' and (k,msg['id']) not in self.existing:
                self.peers[k]['rows'].append(dict(mine=False,id=msg['id'],body=msg['body'],time=msg['time']))
                self.existing.add((k,msg['id']))
                self.peers[k]['unread']+=1
            self.save()
            return
        if abs(now()-p.get('time',0))>60000:return
        if p.get('event')=='desktop112':
            if fp!=self.state.get('phone'):return
            self.last_phone=now()
            if p.get('op')=='console114':
                self.results.append((p['cmd'],p.get('result')))
            elif p.get('op')=='revise114':
                self.next_page=0
                if not p.get('ok'):self.results.append(('revise',None))
            elif p.get('op')=='approved':
                if p['until']==0:self.state.setdefault('approvals',{}).pop(p['peer'],None);self.save()
                elif p['until']==253402214400000 or now()<p['until']<=now()+86500000:
                    self.state.setdefault('approvals',{})[p['peer']]=p['until']
                    self.save()
            elif p.get('op')=='stats113':self.stats=p.get('stats',{})
            elif p.get('op')=='attachment':
                key=('m:'+p['peer'],p['id'])
                if key not in self.downloads:return
                buf,last=self.downloads[key]
                if len(buf)!=p['offset']:return
                row=next(x for x in self.peers[key[0]]['rows'] if x['id']==key[1])
                chunk=decode(p.get('bytes',''))
                if not chunk or len(chunk)!=min(BLOCK,row['size']-len(buf)):
                    row['retry']=now()+300000
                    del self.downloads[key]
                else:
                    buf.extend(chunk)
                    if len(buf)==row['size']:
                        self.v.put('received/'+key[0]+key[1],encode(buf))
                        row['ready']=True
                        del self.downloads[key]
                        self.save()
                    else:self.downloads[key]=(buf,0)
            elif p.get('op')=='page' and p['after']==self.state.get('cursor',0):
                self.probe_id=uid()
                if p.get('changes'):
                    self.state['approvals']=p.get('grants',{})
                    self.state['changes']=True
                elif self.state.get('changes'):return
                for row in p['rows']:
                    key='m:'+row['peer']
                    if row.get('removed'):
                        self.erase(key,row['id'])
                        continue
                    name='☎ '+str(row['name'])[:64]
                    r=self.peers.setdefault(key,dict(name=name,unread=0,rows=[]))
                    r.update(chat=row['chat'],name=name)
                    fileinfo={k:row[k] for k in ('file','size','caption','body','type','revision') if k in row}
                    if (key,row['id']) in self.existing:
                        old=self.row(key,row['id'],row['mine'])
                        if old and row.get('revision',0)>=old.get('revision',0):old.update(fileinfo)
                        continue
                    self.existing.add((key,row['id']))
                    r['rows'].append(dict(fileinfo,id=row['id'],mine=row['mine'],time=row['time']))
                    if not row['mine'] and self.state.get('caught'):r['unread']+=1
                self.state['cursor']=p['next']
                self.next_page=0 if p['more'] else now()+8000
                if not p['more'] and not self.state.get('caught'):
                    self.state['caught']=True
                    self.profile_due=0
                self.save()
            elif p.get('op')=='sent':
                for k in self.peers:
                    if k.startswith('m:') and (k,p['id']) in self.existing:
                        row=self.row(k,p['id'],True)
                        if row and row.get('status')=='◷':row['status']='✓'
                        break
                self.save()
                self.next_page=0
            elif p.get('op')=='signal':
                self.receive_rtc('m:'+p['peer'],p['msg'])
            return
        if fp in self.peers and p.get('event') in ('offer','groupOffer','answer','ice','screen995','end','busy','decline') and isinstance(p.get('sdp',''),str):
            self.events.append((fp,p))
    def queue(self,fp,body,path=None):
        require(bool(body.strip()) and len(body.encode())<=16384,'length')
        mid=uid()
        if fp.startswith('m:'):
            require(not path and self.peers[fp].get('chat'))
            if self.independent(fp):
                self.out[mid]=[fp[2:],self.mirror('text',dict(body=body))]
                self.peers[fp]['rows'].append(dict(id=mid,body=body,time=now(),mine=True,status='◷'))
                self.existing.add((fp,mid))
            else:
                self.out[mid]=[self.state['phone'],self.bridge('text',peer=fp[2:],body=body)]
                self.peers[fp]['rows'].append(dict(id=mid,body=body,time=now(),mine=True,status='◷'))
                self.existing.add((fp,mid))
            self.save()
            return
        if fp=='saved':
            row=dict(body=body,time=now(),mine=True)
            with self.v.db:self.v.put('archive/'+mid,row)
            self.saved.append(row)
            return
        packet=dict(kind='text',body=body,time=now(),username=self.name)
        row=dict(id=mid,body=body,mine=True,time=packet['time'],status='◷')
        if path:
            require(0<Path(path).stat().st_size<=MAX_FILE,'size')
            data=Path(path).read_bytes()
            packet.update(kind='offer',size=len(data),hash=encode(hashlib.sha256(data).digest()),caption='')
            self.v.put('file/'+mid,encode(data))
            row.update(file=True,size=len(data))
        self.out[mid]=[fp,packet]
        self.peers[fp]['rows'].append(row)
        self.save()
    def row(self,fp,mid,mine):
        return next((r for r in reversed(self.peers[fp]['rows']) if r['id']==mid and r['mine']==mine),None)
    def erase(self,fp,mid):
        if fp not in self.peers:return
        peer=self.peers[fp]
        peer['rows']=[r for r in peer['rows'] if r['id']!=mid]
        self.downloads.pop((fp,mid),None)
        self.existing.discard((fp,mid))
        self.v.db.execute('DELETE FROM vault WHERE k=?',('received/'+fp+mid,))
    def console(self,cmd,target=''):
        if self.linked:
            require(now()-self.last_phone<40000,'network')
            self.send(self.state['phone'],uid(),self.bridge('console114',cmd=cmd,target=target))
        else:self.results.append((cmd,self.relay('staff',target or self.fp,data=cmd)))
    def revise(self,fp,mid,action,text):
        row=self.row(fp,mid,True) or self.row(fp,mid,False)
        require(row and not row.get('file') and (row['mine'] or action=='hide'))
        require(action in ('edit','hide','delete') and (action!='edit' or (text.strip() and len(text.encode())<=16384)))
        if fp.startswith('m:'):
            require(now()-self.last_phone<40000,'network')
            self.send(self.state['phone'],uid(),self.bridge('revise114',id=mid,action=action,text=text,peer=fp[2:]))
            self.next_page=0
            return
        if action!='hide':
            rev=row.get('revision',0)+1
            if mid in self.out:
                if action=='delete':self.out.pop(mid)
                else:self.out[mid][1].update(body=text,revision=rev)
            else:
                control=dict(op=action,target=mid,edit=text,revision=rev,emoji='')
                self.out[uid()]=[fp,dict(kind='control',time=now(),body=json.dumps(control,ensure_ascii=False))]
            if action=='edit':row.update(body=text,revision=rev)
        if action!='edit':self.erase(fp,mid)
        self.save()
    def download(self,fp,mid):
        r=self.row(fp,mid,False) or (fp.startswith('m:') and self.row(fp,mid,True))
        require(r and r.get('file') and 0<r['size']<=MAX_FILE,'size')
        self.downloads[(fp,mid)]=(bytearray(),0)
    def consume(self,item):
        p=decrypt(self.box,item,self.fp)
        fp,mid,kind=item['sender'],item['id'],p['kind']
        if kind=='rtc' and p.get('event')=='mirror113':return self.receive_rtc(fp,p)
        if fp not in self.peers:
            require(kind in ('text','offer','voice'))
            self.add(item['username'],fp)
        peer=self.peers[fp]
        if kind=='rtc':return self.receive_rtc(fp,p)
        if kind=='control':
            c=json.loads(p['body'])
            row=self.row(fp,c['target'],False)
            if row and c['op']=='delete':self.erase(fp,c['target'])
            elif row and c['op']=='edit' and c['revision']>row.get('revision',0):
                row.update(revision=c['revision'])
                row['caption' if row.get('file') else 'body']=str(c['edit'])
            self.out[uid()]=[fp,dict(kind='receipt',target=mid)]
        elif kind=='receipt':
            row=self.row(fp,p['target'],True)
            if row:row['status']='✓✓'
        elif kind=='pull':
            target=p['target']
            row=self.row(fp,target,True)
            off=int(p['offset'])
            require(row and row.get('file') and 0<=off<row['size'] and off%BLOCK==0)
            data=decode(self.v.get('file/'+target))[off:off+BLOCK]
            self.send(fp,uid(),dict(kind='part',target=target,offset=off,bytes=base64.urlsafe_b64encode(data).decode()))
        elif kind in ('part','missing'):
            key=(fp,p['target'])
            if key in self.downloads:
                row=self.row(*key,False)
                buf,_=self.downloads[key]
                if kind=='missing':
                    del self.downloads[key]
                    row['error']=True
                elif len(buf)==p['offset']:
                    chunk=base64.urlsafe_b64decode(p['bytes'])
                    require(len(chunk)==min(BLOCK,row['size']-len(buf)))
                    buf.extend(chunk)
                    self.downloads[key]=(buf,0)
                    if len(buf)==row['size']:
                        del self.downloads[key]
                        if encode(hashlib.sha256(buf).digest())==row['hash']:
                            self.v.put('received/'+fp+row['id'],encode(buf))
                            row.update(ready=True,error=False)
                        else:row['error']=True
        elif kind in ('text','offer','voice'):
            if not self.row(fp,mid,False):
                body=str(p['body'])
                require(len(body.encode())<=16384)
                row=dict(id=mid,body=body,time=int(p['time']),mine=False,revision=int(p.get('revision',0)))
                if kind=='offer':
                    row.update(file=True,size=int(p['size']),hash=p['hash'],caption=p.get('caption',''))
                elif kind=='voice':
                    data=base64.urlsafe_b64decode(p['audio'])
                    self.v.put('received/'+fp+mid,encode(data))
                    row.update(file=True,ready=True,size=len(data))
                note=re.match(r'^\[scp6:([hst]):(\d{1,14})\]',row.get('caption',body))
                if note:
                    row.update(expiry=int(note[2]),hidden=note[1]=='h')
                    if kind=='text':row['body']=body[note.end():]
                    else:row['caption']=row['caption'][note.end():]
                peer['rows'].append(row)
                peer['unread']+=1
            self.out[uid()]=[fp,dict(kind='receipt',target=mid)]
        self.save()
    def tick(self):
        if not self.ready:self.connect()
        for i in range(5):
            result=self.relay('poll',data=('lite:' if i else 'privacy00:')+self.state['sid']+('' if i else ':U0NQIERlc2t0b3A'))
            if not i:self.online=set(result.get('online',[]))
            item=result.get('item')
            if not item:break
            try:self.consume(item)
            except Exception:
                self.v.db.rollback()
                self.relay('defer',item['sender'],item['id'])
                break
            self.relay('ack',item['sender'],item['id'])
        phone=self.state.get('phone')
        available=now()-self.last_phone<35000
        if phone and phone in self.online and not self.was_online:
            self.probe_id=uid()
            self.next_page=0
        self.was_online=phone in self.online
        pending=[(mid,v) for mid,v in self.out.items() if v[1].get('event')!='desktop112' or available]
        for mid,(fp,p) in pending[:5]:
            if p.get('event')=='desktop112':p['time']=now()
            try:self.send(fp,mid,p)
            except ValueError as exc:
                if str(exc) in ('key_unavailable','blocked','removed','recipient_unavailable'):
                    self.out[mid]=self.out.pop(mid)
                    continue
                raise
            self.out.pop(mid)
            if p.get('event')=='fromPC113':
                row=self.row('m:'+fp,mid,True)
                self.out[uid()]=[self.state['phone'],self.bridge('copy',peer=fp,id=mid,body=p['msg']['body'])]
            else:row=self.row(fp,mid,True)
            if row and row.get('status')!='✓✓':row['status']='✓'
            self.save()
        if available and self.auto_files and not self.downloads and now()>self.scan_due:
            self.scan_due=now()+5000
            for f,peer in self.peers.items():
                if not f.startswith('m:'):continue
                entry=next((m for m in reversed(peer['rows']) if m.get('file') and not m.get('ready') and m.get('retry',0)<now() and 0<m['size']<=MAX_FILE),None)
                if entry:
                    self.download(f,entry['id'])
                    break
        for key,(buf,last) in list(self.downloads.items())[:2]:
            if now()-last>15000:
                if key[0].startswith('m:'):
                    if not available:continue
                    self.send(self.state['phone'],uid(),self.bridge('attachment',peer=key[0][2:],id=key[1],offset=len(buf)))
                else:self.send(key[0],uid(),dict(kind='pull',target=key[1],offset=len(buf)))
                self.downloads[key]=(buf,now())

        if self.state.get('phone') and now()>=self.next_page:
            self.next_page=now()+16000
            if now()-getattr(self,'probe_at',0)>1800000:
                self.probe_id=uid()
                self.probe_at=now()
            if now()-self.last_phone>60000 and self.last_phone:
                self.probe_id=uid()
                self.last_phone=0
            self.send(phone,self.probe_id,self.bridge('page',after=self.state.get('cursor',0),changes=True))

        if now()>self.profile_due:
            self.profile_due=now()+120000
            try:
                self.linked=bool(self.state.get('phone') and self.state.get('caught'))
                self.profile=self.card(self.state['phone'] if self.linked else self.fp)
                self.profile['name']=self.peers[self.state['phone']]['name'] if self.linked else self.name
            except Exception:self.profile={}
