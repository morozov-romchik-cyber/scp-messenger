import os
os.environ['QT_QPA_PLATFORM']='offscreen'
from main import *
app=QApplication([])
app.setStyle('Fusion')
app.setStyleSheet(CSS)
with tempfile.TemporaryDirectory() as d:
    i18n.index=0
    w=App(Path(d))
    try:
        w.show()
        app.processEvents()
        w.grab().save('login.png')
        w.opened('test_pc','0'*64)
        w.receive('snapshot',({'saved':dict(rows=[],name='',unread=0),'abc':dict(name='test_mobile',unread=0,rows=[dict(mine=True,time=now(),body='Привет! Проверка чата с компьютера.',status='✓✓'),dict(mine=False,time=now(),body='Привет, всё работает!')])},{'abc'},{}))
        w.select('abc')
        app.processEvents()
        w.grab().save('chat.png')
        assert w.contacts.count()==2
    finally:
        w.worker.requestInterruption()
        w.worker.wait()
