import subprocess,tempfile
from core import *

proc=subprocess.Popen(['node',str(Path(__file__).with_name('mock.mjs'))],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,encoding='utf8')
def relay(path,obj=None):
    proc.stdin.write(json.dumps([path,obj])+'\n')
    proc.stdin.flush()
    reply=json.loads(proc.stdout.readline())
    if reply['status']>=400:raise ValueError(reply['body']['error'])
    return reply['body']

with tempfile.TemporaryDirectory() as d:
    root=Path(d)
    pwd='test-pw-1234'
    a=Client(root,'pc_one',pwd,True,relay)
    b=Client(root,'pc_two',pwd,True,relay)
    a.connect()
    b.connect()
    a.add('pc_two')
    a.queue(b.fp,'Привет! 你好')
    a.tick()
    assert a.peers[b.fp]['rows'][0]['status']=='✓'
    b.tick()
    assert b.peers[a.fp]['rows'][0]['body']=='Привет! 你好'
    a.tick()
    assert a.peers[b.fp]['rows'][0]['status']=='✓✓'
    path=root/'image.bin'
    path.write_bytes(os.urandom(90000))
    a.queue(b.fp,path.name,path)
    a.tick()
    b.tick()
    row=b.peers[a.fp]['rows'][-1]
    b.download(a.fp,row['id'])
    b.tick()
    for _ in range(2):
        a.tick()
        b.tick()
    assert row['ready'] and decode(b.v.get('received/'+a.fp+row['id']))==path.read_bytes()
    token=uid()
    a.signal(b.fp,dict(event='offer',call=token,sdp='v=0'))
    b.tick()
    assert b.events.pop()[1]['call']==token
    a.pair('pc_two')
    note=dict(id=uid(),peer='f'*64,name='friend',mine=False,time=now(),body='test',chat=True)
    page=b.bridge('page',after=0,next=7,more=False,rows=[note])
    a.receive_rtc('0'*64,page)
    assert 'cursor' not in a.state
    b.send(a.fp,uid(),page)
    a.tick()
    a.receive_rtc(b.fp,page)
    key='m:'+note['peer']
    assert len(a.peers[key]['rows'])==1 and a.state['cursor']==7
    a.queue(key,'reply')
    assert list(a.out.values())[-1][1]['peer']==note['peer']
    a.state['caught']=True
    a.receive_rtc(b.fp,a.bridge('approved',peer=note['peer'],until=now()+600000))
    assert a.independent(key)
    a.queue(key,'direct')
    assert list(a.out.values())[-1][1]['event']=='fromPC113'
    a.receive_rtc(note['peer'],dict(kind='rtc',event='mirror113',owner=b.fp,op='text',msg=dict(id=uid(),time=now(),body='answer')))
    assert a.peers[key]['rows'][-1]['body']=='answer'
    m=dict(note,id=uid(),file=True,size=4)
    a.receive_rtc(b.fp,b.bridge('page',after=7,next=8,more=False,rows=[m]))
    a.download(key,m['id'])
    a.receive_rtc(b.fp,b.bridge('attachment',peer=note['peer'],id=m['id'],offset=0,bytes=encode(b'test')))
    assert decode(a.v.get('received/'+key+m['id']))==b'test'
    a.state['approvals'].clear()
    assert not a.independent(key)
    updated=b.bridge('page',changes=True,after=8,next=9,more=False,grants={note['peer']:253402214400000},rows=[dict(note,body="edited",revision=1)])
    a.receive_rtc(b.fp,updated)
    a.receive_rtc(b.fp,updated)
    assert a.row(key,note['id'],False)['body']=='edited' and a.independent(key)
    assert sum(r['id']==note['id'] for r in a.peers[key]['rows'])==1
    a.receive_rtc(b.fp,b.bridge('page',changes=True,after=9,next=10,more=False,grants={},rows=[dict(peer=note['peer'],id=note['id'],removed=True)]))
    assert not a.independent(key) and not a.row(key,note['id'],False)
    salt=os.urandom(32)
    aes=AESGCM(hashlib.pbkdf2_hmac('sha256',pwd.encode(),salt,600000,32))
    with path.open('wb') as f:
        f.write(b'\x00\x0aSCP-TEXT-1'+salt)
        for i,plain in enumerate([pack(dict(text='архив',time=now(),key='abc')),b'']):
            data=aes.encrypt(i.to_bytes(12,'big'),plain,b'SCP-TEXT-1')
            f.write(len(data).to_bytes(4,'big')+data)
    a.v.archive(path,pwd)
    a.v.db.close()
    b.v.db.close()
    a=Client(root,'pc_one',pwd,False,relay)
    assert a.saved[0]['body']=='архив' and len(a.peers[b.fp]['rows'])==2
    a.v.db.close()
    assert 'Привет'.encode() not in a.path.read_bytes()
    try:Client(root,'pc_one','bad')
    except ValueError as e:assert str(e)=='wrong'
    else:raise AssertionError
proc.stdin.close()
proc.wait()
print('PASS: registration, search, offline send, delivery, file transfer, archive and local login')
