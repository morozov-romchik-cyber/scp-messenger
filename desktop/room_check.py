"""Three independent pages, routed via the same loopback endpoints as the app."""
from bridge import Call
from playwright.sync_api import sync_playwright
import queue

offers=[queue.Queue(), queue.Queue()]
def send(peer,p):
    offers[int(peer)].put(dict(p,slot=0))
host=Call('0','test',send,None,0,{'0':'A','1':'B'})
guests=[]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream','--auto-select-desktop-capture-source=Entire screen','--autoplay-policy=no-user-gesture-required'])
    def open_page(call):
        page=browser.new_page()
        page.set_default_timeout(16000)
        page.on('pageerror',lambda e:print(e,flush=True))
        page.goto(call.url)
        return page
    h=open_page(host)
    pages=[h]
    for i in range(2):
        def respond(peer,p,i=i):host.inbox.put(dict(p,slot=i))
        guest=Call('host','test',respond,offers[i].get(timeout=15),0,{'host':'H'})
        guests.append(guest)
        pages.append(open_page(guest))
    def pump():
        for i,q in enumerate(offers):
            while not q.empty():guests[i].inbox.put(q.get())
    def wait(page,expr):
        for _ in range(140):
            pump()
            if page.evaluate(expr):return
            page.wait_for_timeout(120)
        raise AssertionError((expr,page.inner_text('header'),page.inner_text('#info')))
    for _ in range(40):
        pump()
        h.wait_for_timeout(250)
        if h.evaluate("links.length===2 && links.every(l=>l.pc.connectionState==='connected')"):break
    for p in pages:
        print(p.inner_text('header'),flush=True)
        wait(p,"links.every(l=>l.pc.connectionState==='connected')")
        p.click('#mic')
        p.click('#cam')
        wait(p,'!!mic && !!cam')
    for p in pages:
        wait(p,"tiles.every(v=>v.videoWidth>0)")
        wait(p,"async()=>{for(const l of live()){const stats=await l.pc.getStats();if(![...stats.values()].some(r=>r.type==='inbound-rtp'&&r.kind==='audio'&&r.totalAudioEnergy>0))return false}return true}")
    h.click('#share')
    wait(h,"!!screen && !$('share').disabled")
    pump()
    for p in pages[1:]:
        wait(p,"$('mine').videoWidth>0 && selected===$('mine')")
        print(p.inner_text('#info'),flush=True)
    h.click('#share')
    wait(h,"!screen && !$('share').disabled")
    pump()
    for p in pages[1:]:wait(p,"$('mine').hidden")
    pages[1].click('#end')
    wait(h,'live().length===1')
    h.click('#end')
    h.wait_for_timeout(400)
    pump()
    wait(pages[2],'stopped')
    browser.close()
for call in [host]+guests:call.close()
print('PASS three-way call, audio, camera relay, screen share, leave and end')
