from bridge import Call
from playwright.sync_api import sync_playwright
import time,queue
q=queue.Queue()
a=Call('b','test',lambda f,p:q.put(p),None,0)
with sync_playwright() as pw:
 br=pw.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream','--auto-select-desktop-capture-source=Entire screen','--autoplay-policy=no-user-gesture-required'])
 def page(c):
  x=br.new_page()
  x.on('pageerror',lambda e:print(e))
  x.goto(c.url)
  return x
 x=page(a)
 b=Call('a','test',lambda f,p:a.inbox.put(p),q.get(timeout=10),0)
 y=page(b)
 for i in range(35):
  while not q.empty():b.inbox.put(q.get())
  x.wait_for_timeout(300)
  if i==12:x.click('#cam')
  if i==17:x.click('#share')
 print(x.inner_text('header'),y.inner_text('header'),x.inner_text('#info'),y.inner_text('#info'),y.evaluate("[$('remote').videoWidth,$('display').videoWidth]"))
 assert y.evaluate("$('remote').videoWidth>0 && $('display').videoWidth>0")
 y.click('#full')
 y.wait_for_timeout(200)
 assert y.evaluate("!!document.fullscreenElement")
 y.click('#big')
 y.click('#end')
 x.wait_for_timeout(500)
 print(x.inner_text('header'))
 br.close()
a.close();b.close()
