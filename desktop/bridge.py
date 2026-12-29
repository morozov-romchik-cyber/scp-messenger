"""Ephemeral loopback endpoint for a single call. No account keys enter the browser."""
import secrets,queue,threading,webbrowser,json,time
from pathlib import Path
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer

class Call:
    def __init__(self,peer,token,send,offer,lang,group=None):
        self.members=list(group or {peer:peer})
        self.peer,self.token=peer,token
        self.inbox=queue.Queue(128)
        self.last=time.monotonic()
        self.closed=False
        self.ice=[]
        self.started=False
        if offer:self.inbox.put(offer)
        route='/'+secrets.token_urlsafe(32)+'/'
        page=Path(__file__).with_name('call.html').read_bytes()
        if group:
            script=Path(__file__).with_name('room.js').read_bytes()
            page=page.split(b'<script>')[0]+b'<script>'+script+b'</script>'
        call=self
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*args):pass
            def reply(self,data,typ='application/json'):
                self.send_response(200)
                self.send_header('Content-Type',typ+'; charset=utf-8')
                self.send_header('Cache-Control','no-store')
                self.send_header('Referrer-Policy','no-referrer')
                self.send_header('Content-Security-Policy',"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; media-src blob:; frame-ancestors 'none'")
                self.end_headers()
                self.wfile.write(data)
            def do_GET(self):
                if self.headers.get('Host')!=host or self.path!=route:return self.send_error(404)
                self.reply(page,'text/html')
            def do_POST(self):
                if self.headers.get('Host')!=host or self.headers.get('Origin')!='http://'+host or self.path!=route or call.closed:return self.send_error(403)
                try:
                    size=int(self.headers['Content-Length'])
                    if not 0<size<80000:raise ValueError()
                    b=json.loads(self.rfile.read(size))
                    call.last=time.monotonic()
                    if b.get('closed'):
                        call.closed=True
                        if group:
                            for slot,dest in enumerate(call.members):
                                if slot in b.get('leave',[]):send(dest,dict(event='end',call=token,sdp=''))
                    if b.get('event'):
                        if group:
                            slot=b.get('slot')
                            if type(slot)!=int or slot not in range(len(call.members)):raise ValueError()
                            dest=call.members[slot]
                            event=b['event']
                            if event not in ('groupOffer','answer','ice','screen995','end'):raise ValueError()
                            send(dest,dict(event=event,call=token,sdp=b.get('sdp','')))
                        else:send(peer,dict(event=b['event'],call=token,sdp=b.get('sdp','')))
                        if not group and b['event']=='end':call.closed=True
                    events=[]
                    if b.get('poll'):
                        while not call.inbox.empty():events.append(call.inbox.get_nowait())
                    self.reply(json.dumps(dict(events=events,answer=bool(offer),ice=call.ice,lang=lang,members=list(group.values()) if group else [])).encode())
                except (ValueError,TypeError,AttributeError):self.send_error(400)
        self.server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
        host='127.0.0.1:'+str(self.server.server_port)
        self.url='http://'+host+route
        threading.Thread(target=lambda:self.server.serve_forever(.1),daemon=True).start()
    def close(self):
        self.closed=True
        self.server.shutdown()
        self.server.server_close()
