import sys,time,webbrowser
from bridge import Call
import subprocess
WIN=sys.platform=='win32'
if WIN:from native import CallWindow,startup,Updates
from core import uid
import os,copy,queue,tempfile,traceback
from pathlib import Path
from datetime import datetime
import i18n
from i18n import t
from core import Client,decode,now,username
from PySide6.QtWidgets import *
from PySide6.QtGui import QIcon,QPainter,QColor,QPixmap,QPen,QFont,QShortcut,QKeySequence
from PySide6.QtCore import Qt,QSize,QThread,Signal,QStandardPaths,QLockFile,QTimer,QSettings

CSS="""
QWidget{background:#0d1014;color:#edf3f7;font-size:14px}
QLabel{background:transparent}
#panel,#sidebar{background:#151a20;border:1px solid #29313a;border-radius:16px}
#side{background:#14191f;border-right:1px solid #283139}
#heading{font-size:23px;font-weight:700}
#code{color:#8ee4d0;font-weight:600;letter-spacing:2px;font-size:12px}
#note{color:#a7b5c3;font-size:13px}
#error{color:#ffac98}
QLineEdit,QComboBox{background:#0b0e12;border:1px solid #35404b;border-radius:9px;padding:11px;selection-background-color:#37635d}
QLineEdit:focus,QComboBox:focus{border-color:#84decb}
QPushButton{background:#242d37;border:1px solid #33404d;border-radius:9px;padding:10px 14px;font-weight:600}
QPushButton:hover{background:#31404d}
QPushButton:pressed{background:#47616b}
QPushButton:disabled{color:#82919c}
#accent{background:#9bead6;color:#0b2623;border:none}
#accent:hover{background:#bafeea}
QListWidget{background:transparent;border:0;outline:0;font-size:15px}
QListWidget::item{border-radius:8px;padding:13px 10px;margin-bottom:3px}
QListWidget::item:hover{background:#202932}
QListWidget::item:selected{background:#213c3d;color:#a6f1e0}
QScrollArea{border:0}
QScrollBar:vertical{background:transparent;width:8px}
QScrollBar::handle:vertical{background:#3a4651;min-height:24px;border-radius:4px}
QScrollBar::add-line:vertical,QScrollBar::sub-line:vertical{height:0}
#incoming,#mine{background:#1b222c;border-radius:13px}
#mine{background:#1b3d3b}
#body{font-size:15px}
"""
def label(text='',style=''):
    w=QLabel()
    w.setTextFormat(Qt.PlainText)
    w.setText(text)
    w.setObjectName(style)
    return w

def button(text,slot,style=''):
    b=QPushButton(text)
    b.setObjectName(style)
    b.clicked.connect(lambda:slot())
    b.setCursor(Qt.PointingHandCursor)
    return b

def field(hint,secret=False):
    w=QLineEdit()
    w.setPlaceholderText(hint)
    if secret:w.setEchoMode(QLineEdit.Password)
    return w

def layout(parent=None,h=False,pad=0):
    v=(QHBoxLayout if h else QVBoxLayout)(parent)
    v.setContentsMargins(pad,pad,pad,pad)
    v.setSpacing(10)
    return v

def logo(size):
    pic=QPixmap(128,128)
    pic.fill(Qt.transparent)
    p=QPainter(pic)
    p.setRenderHint(QPainter.Antialiasing)
    p.setPen(Qt.NoPen)
    p.setBrush(QColor('#1b3534'))
    p.drawRoundedRect(0,0,128,128,30,30)
    p.setBrush(Qt.NoBrush)
    p.setPen(QPen(QColor('#a1efdb'),5))
    p.translate(64,64)
    p.drawEllipse(-33,-33,66,66)
    for i in range(3):
        p.drawArc(-48,-48,96,96,43*16,94*16)
        p.drawLine(0,-48,0,-12)
        for x in [-9,9]:p.drawLine(x,-22,0,-12)
        p.rotate(120)
    p.end()
    return pic.scaled(size,size,Qt.KeepAspectRatio,Qt.SmoothTransformation)

errors={'not_found':'contact','username_taken':'taken','reserved_username':'taken','exists':'taken','blocked':'denied','removed':'denied','ended_session':'denied','size':'file','password':'pass'}
class Worker(QThread):
    event=Signal(str,object)
    def __init__(self,root):
        super().__init__()
        self.root=root
        self.commands=queue.Queue()
    def submit(self,*args):self.commands.put(args)
    def run(self):
        client=None
        auto=QSettings().value('auto',True,type=bool)
        fast=False
        poll=0
        while not self.isInterruptionRequested():
            try: op,*args=self.commands.get(timeout=.25)
            except queue.Empty:
                if not client or now()<poll:continue
                op='sync'
            try:
                if op=='login':
                    name,pwd,create=args
                    client=Client(self.root,name,pwd,create)
                    if create:
                        try:client.connect()
                        except ValueError as exc:
                            if str(exc) in ('username_taken','reserved_username') and not client.state['claimed']:
                                client.v.db.close()
                                client.path.unlink()
                            raise
                    self.event.emit('opened',(client.name,client.fp))
                elif op=='logout':
                    if client:client.v.db.close()
                    client=None
                    self.event.emit('closed',None)
                    continue
                elif not client:continue
                elif op=='sync':
                    client.auto_files=auto
                    client.tick()
                    self.event.emit('profile',(client.profile.copy(),client.state.get('approvals',{}).copy()))
                    if client.stats is not None:
                        self.event.emit('stats',client.stats)
                        client.stats=None
                    self.event.emit('status','online')
                    while client.events:self.event.emit('rtc',client.events.pop(0))
                elif op=='revise':
                    client.revise(*args)
                    poll=0
                elif op=='console':
                    client.console(*args)
                    poll=0
                elif op=='auto':auto=args[0]
                elif op=='panel':
                    client.admin()
                    poll=0
                elif op=='quiet':fast=False
                elif op=='pair':
                    client.pair(*args)
                    poll=0
                elif op=='ice':
                    fast=True
                    fp,token=args
                    try:ice=client.relay('staff',client.state['phone'] if fp.startswith('m:') else fp,data='rtcconfig').get('iceServers',[])
                    except Exception:ice=[]
                    self.event.emit('ice',(token,ice))
                elif op=='signal':
                    client.signal(*args)
                    poll=0
                elif op=='add':
                    target=client.add(args[0])
                    self.event.emit('select',target)
                elif op=='read':
                    if args[0] in client.peers:
                        client.peers[args[0]]['unread']=0
                        client.save()
                elif op=='send':
                    client.queue(*args)
                    self.event.emit('sent',args[:2])
                elif op=='archive':
                    client.v.archive(*args)
                    client.saved=client.v.saved()
                    self.event.emit('select','saved')
                elif op=='download':client.download(*args)
                elif op=='save':
                    fp,mid,path=args
                    data=decode(client.v.get('received/'+fp+mid))
                    Path(path).write_bytes(data)
                if op=='sync':poll=now()+(450 if fast or client.downloads or (client.state.get("phone") and not client.next_page) else 2300)
                elif op in ('login','send','download'):poll=0
                while client.results:self.event.emit("response",client.results.pop(0))
                peers={f:dict(name=r['name'],unread=r['unread'],rows=r['rows'],chat=r.get('chat',True)) for f,r in client.peers.items()}
                peers['saved']=dict(name='',unread=0,rows=client.saved)
                self.event.emit('snapshot',copy.deepcopy((peers,client.online,{k:len(v[0]) for k,v in client.downloads.items()})))
            except Exception as e:
                reason=errors.get(str(e),str(e) if str(e) in i18n.table else ('network' if isinstance(e,OSError) else 'invalid'))
                if op=='login':
                    if client:client.v.db.close()
                    client=None
                    self.event.emit('failed',reason)
                elif op=='sync':
                    poll=now()+4500
                    self.event.emit('status',reason)
                else:self.event.emit('error',reason)
        if client:client.v.db.close()

class Weather(QWidget):
    def __init__(self,parent):
        super().__init__(parent)
        self.setAttribute(Qt.WA_TransparentForMouseEvents)
        self.setAttribute(Qt.WA_NoSystemBackground)
        self.setStyleSheet('background:transparent')
        self.timer=QTimer(self)
        self.timer.timeout.connect(self.tick)
        self.change(QSettings().value('weather','off'))
    def change(self,kind):
        self.kind=kind
        QSettings().setValue('weather',kind)
        if kind in ('snow','rain'):self.timer.start(50)
        else:
            self.timer.stop()
            self.hide()
    def tick(self):
        if self.parent().isMinimized() or not self.parent().isVisible():return
        self.setGeometry(self.parent().rect())
        self.show()
        self.raise_()
        self.update()
    def paintEvent(self,event):
        rain=self.kind=='rain'
        painter=QPainter(self)
        try:
            z=time.monotonic()
            for i in range(60):
                x=int((i*379+z*(90 if rain else 9))%max(1,self.width()))
                y=int((i*277+z*(475 if rain else 40)*(1+i%4*.2))%max(1,self.height()))
                painter.setPen(QPen(QColor(208,233,255,72),1 if rain else 1+i%3))
                if rain:painter.drawLine(x,y,x+3,y+14)
                else:painter.drawPoint(x,y)
        finally:painter.end()

def avatar(name):
    pix=QPixmap(36,36)
    pix.fill(Qt.transparent)
    p=QPainter(pix)
    try:
        p.setRenderHint(QPainter.Antialiasing)
        hue=sum(map(ord,name))*59%360
        p.setBrush(QColor.fromHsv(hue,115,83))
        p.setPen(QPen(QColor.fromHsv(hue,95,201),2))
        p.drawEllipse(2,2,32,32)
        p.setPen(Qt.white)
        p.setFont(QFont('Segoe UI',10,QFont.Bold))
        p.drawText(pix.rect(),Qt.AlignCenter,name.lstrip('☎ @')[:2].upper())
    finally:p.end()
    return QIcon(pix)

class App(QMainWindow):
    def __init__(self,root):
        super().__init__()
        self.root=root
        self.setWindowTitle('SCP Messenger   /   Desktop 0.5')
        self.setWindowIcon(QIcon(logo(128)))
        self.resize(1060,730)
        self.setMinimumSize(850,640)
        self.setAcceptDrops(True)
        self.worker=Worker(root)
        self.worker.event.connect(self.receive)
        self.worker.start()
        self.command=self.worker.submit
        self.tray=QSystemTrayIcon(self.windowIcon(),self)
        if QSystemTrayIcon.isSystemTrayAvailable():self.tray.show()
        self.tray.messageClicked.connect(self.raise_window)
        self.quitting=False
        self.popup=None
        self.approvals={}
        self.weather=Weather(self)
        self.menu=QMenu(self)
        look=self.menu.addMenu(t('look'))
        for style in ('off','rain','snow'):
            look.addAction(t(style),lambda checked=False,k=style:self.weather.change(k))
        self.menu.addAction(t('open'),self.raise_window)
        if WIN:
            self.updater=Updates(self)
            self.updater.ready.connect(self.update_ready)
            self.updater.error.connect(lambda:QMessageBox.warning(self,'SCP',t('network')))
            self.menu.addAction(t('update'),lambda:self.updater.check(True))
            if getattr(sys,'frozen',False):
                a=self.menu.addAction(t('start'))
                a.setCheckable(True)
                a.setChecked(startup())
                a.toggled.connect(startup)
                if '--smoke' not in sys.argv:QTimer.singleShot(5000,lambda:self.updater.check())
        self.menu.addAction(t('quit'),self.exit_app)
        self.tray.setContextMenu(self.menu)
        self.tray.activated.connect(lambda reason:self.raise_window() if reason==QSystemTrayIcon.Trigger else None)
        self.timer=QTimer(self)
        self.timer.timeout.connect(self.refresh)
        self.call=None
        self.timer.timeout.connect(self.clean_call)
        self.timer.start(1000)
        self.login()
    def update_ready(self,path):
        if not path:return QMessageBox.information(self,'SCP',t('current'))
        if QMessageBox.question(self,'SCP',t('install'))==QMessageBox.Yes:
            subprocess.Popen([path])
            self.exit_app()
    def exit_app(self):
        self.quitting=True
        self.close()
    def raise_window(self):
        self.showNormal()
        self.raise_()
        self.activateWindow()
    def login(self):
        if self.popup:self.popup.close()
        if self.call:self.call.close();self.call=None
        self.approvals={}
        self.active=False
        self.data={}
        self.pending=None
        profiles=sorted(p.stem for p in self.root.glob('*.sqlite'))
        page=QWidget()
        self.setCentralWidget(page)
        outer=layout(page)
        panel=QFrame()
        panel.setObjectName('panel')
        panel.setFixedWidth(426)
        outer.addWidget(panel,0,Qt.AlignCenter)
        v=layout(panel,pad=26)
        line=layout(h=True)
        mark=label()
        mark.setPixmap(logo(50))
        line.addWidget(mark)
        line.addWidget(label('SCP  /  DESKTOP','code'))
        line.addStretch()
        lang=QComboBox()
        lang.addItems(i18n.languages)
        lang.setCurrentIndex(i18n.index)
        def language(n):
            i18n.index=n
            QSettings().setValue('language',n)
            self.login()
        lang.currentIndexChanged.connect(language)
        line.addWidget(lang)
        v.addLayout(line)
        title=label('SCP Messenger','heading')
        v.addWidget(title)
        info=label(t('info'),'note')
        info.setWordWrap(True)
        v.addWidget(info)
        names=QComboBox()
        names.addItems(profiles)
        v.addWidget(names)
        device=QCheckBox(t('device'))
        v.addWidget(device)
        name=field(t('name'))
        def mode():
            name.setVisible(self.creating and not device.isChecked())
            info.setText(t('alias' if device.isChecked() else 'info'))
        device.toggled.connect(mode)
        pwd=field(t('pass'),True)
        repeat=field(t('repeat'),True)
        for w in [name,pwd,repeat]:v.addWidget(w)
        self.error=label('','error')
        self.error.setWordWrap(True)
        v.addWidget(self.error)
        def change():
            self.creating=not self.creating
            for w in [name,repeat,info]:w.setVisible(self.creating)
            device.setVisible(self.creating)
            mode()
            names.setVisible(not self.creating)
            self.submit.setText(t('new' if self.creating else 'login'))
            self.toggle.setText(t('login' if self.creating else 'new'))
            self.toggle.setVisible(bool(profiles))
            self.error.clear()
            pwd.clear()
            repeat.clear()
            (name if self.creating else pwd).setFocus()
        def submit():
            if not self.submit.isEnabled():return
            if self.creating and pwd.text()!=repeat.text():return self.error.setText(t('wrong'))
            self.submit.setEnabled(False)
            self.toggle.setEnabled(False)
            self.language.setEnabled(False)
            self.error.setText(t('busy'))
            self.auto_pair=self.creating and device.isChecked()
            new_name='pc_'+uid().replace('-','')[:16] if self.auto_pair else name.text()
            self.command('login',new_name if self.creating else names.currentText(),pwd.text(),self.creating)
        self.language=lang
        self.submit=button('',submit,'accent')
        self.toggle=button('',change)
        v.addWidget(self.submit)
        v.addWidget(self.toggle)
        self.creating=bool(profiles)
        change()
        pwd.returnPressed.connect(submit)
        repeat.returnPressed.connect(submit)
    def opened(self,name,fp):
        self.active=True
        self.me=name
        self.fp=fp
        self.limit=250
        self.peer='saved'
        self.last=None
        self.lastlist=None
        self.online=set()
        self.transfers={}
        self.drafts={}
        self.data={}
        page=QWidget()
        self.setCentralWidget(page)
        outer=layout(page,True)
        outer.setSpacing(0)
        left=QFrame()
        left.setObjectName('side')
        left.setFixedWidth(290)
        outer.addWidget(left)
        v=layout(left,pad=16)
        top=layout(h=True)
        mark=label()
        mark.setPixmap(logo(42))
        top.addWidget(mark)
        top.addWidget(label('SCP  /  MESSENGER','code'),1)
        v.addLayout(top)
        v.addSpacing(15)
        v.addWidget(label(t('chats'),'heading'))
        line=layout(h=True)
        self.search=field(t('search'))
        self.search.returnPressed.connect(self.add)
        line.addWidget(self.search,1)
        line.addWidget(button('+',self.add,'accent'))
        v.addLayout(line)
        self.contacts=QListWidget()
        self.contacts.setIconSize(QSize(36,36))
        self.contacts.itemClicked.connect(lambda w:self.select(w.data(Qt.UserRole)))
        self.contacts.itemActivated.connect(lambda w:self.select(w.data(Qt.UserRole)))
        v.addWidget(self.contacts,1)
        row=layout(h=True)
        row.addWidget(button(t('link'),self.pair))
        row.addWidget(button(t('room'),self.room))
        v.addLayout(row)
        tools=layout(h=True)
        tools.addWidget(button(t('feeds'),lambda:self.command('console','feeds')))
        tools.addWidget(button('↑ .scp',self.archive))
        v.addLayout(tools)
        self.state=label(t('busy'),'note')
        v.addWidget(self.state)
        self.userbtn=button('@'+name,lambda:self.fingerprint(fp))
        v.addWidget(self.userbtn)
        self.panel=button(t('panel'),self.admin_menu)
        self.panel.hide()
        v.addWidget(self.panel)
        auto=QCheckBox(t('auto'))
        auto.setChecked(QSettings().value('auto',True,type=bool))
        auto.toggled.connect(lambda enabled:(QSettings().setValue('auto',enabled),self.command('auto',enabled)))
        v.addWidget(auto)
        v.addWidget(button(t('logout'),lambda:self.command('logout')))
        right=layout(pad=18)
        outer.addLayout(right,1)
        self.title=label(t('saved'),'heading')
        self.sub=label(t('local'),'note')
        hdr=layout(h=True)
        names=layout()
        names.addWidget(self.title)
        names.addWidget(self.sub)
        hdr.addLayout(names,1)
        self.find=field(t('find'))
        self.find.setMaximumWidth(195)
        self.find.textChanged.connect(self.refresh)
        hdr.addWidget(self.find)
        self.keybtn=button('ID',lambda:self.fingerprint(self.peer))
        hdr.addWidget(self.keybtn)
        self.callbtn=button(t('call'),lambda:self.start_call(self.peer))
        hdr.addWidget(self.callbtn)
        right.addLayout(hdr)
        self.scroll=QScrollArea()
        self.scroll.setWidgetResizable(True)
        right.addWidget(self.scroll,1)
        compose=layout(h=True)
        self.attach=button('＋',self.file)
        self.attach.setToolTip(t('file'))
        compose.addWidget(self.attach)
        self.input=field(t('write'))
        self.input.returnPressed.connect(self.send)
        compose.addWidget(self.input,1)
        compose.addWidget(button(t('send'),self.send,'accent'))
        right.addLayout(compose)
        QShortcut(QKeySequence.Find,page,activated=self.find.setFocus)
        QShortcut(QKeySequence('Ctrl+N'),page,activated=self.search.setFocus)
        self.input.setFocus()
        QShortcut(QKeySequence('Ctrl+O'),page,activated=lambda:self.file() if self.attach.isVisible() else None)
        QShortcut(QKeySequence('Ctrl+Shift+C'),page,activated=lambda:self.start_call(self.peer) if self.callbtn.isVisible() else None)
        if getattr(self,'auto_pair',False):
            self.auto_pair=False
            QTimer.singleShot(100,self.pair)
    def actions(self,fp,r,at):
        menu=QMenu(self)
        menu.addAction(t('copy'),lambda:QApplication.clipboard().setText(r['body']))
        if fp!='saved' and not r.get('file') and r.get('type','text')=='text' and 'id' in r and r.get('status')!='◷':
            def revise(op):
                text=''
                if op=='edit':
                    text,ok=QInputDialog.getMultiLineText(self,'SCP',t(op),r['body'])
                    if not ok or not text.strip():return
                elif QMessageBox.question(self,'SCP',t(op)+'?',QMessageBox.Yes|QMessageBox.No,QMessageBox.No)!=QMessageBox.Yes:return
                self.command('revise',fp,r['id'],op,text)
            for op in (['edit','delete','hide'] if r['mine'] else ['hide']):
                if fp=='m:local-favorites' and op=='delete':continue
                menu.addAction(t(op),lambda checked=False,op=op:revise(op))
        menu.exec(at)
    def admin_menu(self):
        menu=QMenu(self)
        menu.addAction(t('stats'),lambda:self.command('panel'))
        for op in ('people','roster','reports','audit'):
            menu.addAction(t(op),lambda checked=False,op=op:self.command('console','people:0' if op=='people' else op))
        menu.exec(self.panel.mapToGlobal(self.panel.rect().bottomLeft()))
    def response(self,cmd,result):
        if result is None:return QMessageBox.warning(self,'SCP',t('permit' if cmd!='revise' else 'denied'))
        op=cmd.split(':')[0]
        if 'items' not in result:return QMessageBox.information(self,'SCP',t('done'))
        dialog=QDialog(self)
        dialog.setWindowTitle('SCP  /  '+t('feeds' if op=='read' else op))
        dialog.resize(560,540)
        v=layout(dialog,pad=20)
        widget=QListWidget()
        widget.setWordWrap(True)
        v.addWidget(widget)
        items=result['items']
        for item in items:
            fields={'feeds':['title'],'read':['byline','body'],'people':['username'],'reports':['username','subject','detail'],'audit':['actor','target','change'],'roster':['username','role','badge']}.get(op,[])
            widget.addItem('  ·  '.join(str(item[k]) for k in fields if item.get(k)))
        if not items:widget.addItem('—')
        if op=='feeds' and items:
            def show_feed():
                i=widget.currentRow()
                if i>=0:
                    self.command('console','read:'+items[i]['id'])
                    dialog.accept()
            widget.itemDoubleClicked.connect(lambda *_:show_feed())
            v.addWidget(button(t('open'),show_feed))
        if op=='people' and items:
            def apply(mode):
                i=widget.currentRow()
                if i<0:return
                person=items[i]
                name='@'+person['username']
                action=mode
                if mode=='ban':
                    minutes,ok=QInputDialog.getInt(dialog,name,t('ban'),60,1,525600)
                    if not ok:return
                    action='ban:'+str(minutes)
                if mode=='role':
                    role,ok=QInputDialog.getItem(dialog,name,t('role'),['user','helper','moderator','admin'],0,False)
                    if not ok:return
                    level,ok=QInputDialog.getInt(dialog,name,'L',1,1,5)
                    if not ok:return
                    action=role+':'+str(level)
                if QMessageBox.question(dialog,t(mode),name+' · '+action+'?',QMessageBox.Yes|QMessageBox.No,QMessageBox.No)==QMessageBox.Yes:
                    self.command('console',action,person['fingerprint'])
                    dialog.accept()
            for mode in ('role','ban','unblock'):v.addWidget(button(t(mode),lambda mode=mode:apply(mode)))
            if result.get('more'):
                v.addWidget(button(t('next'),lambda:(self.command('console','people:'+str(int(cmd.split(':')[1])+50)),dialog.accept())))
        dialog.exec()
    def dragEnterEvent(self,event):
        if self.active and self.peer!='saved' and not self.peer.startswith('m:') and event.mimeData().hasUrls():event.acceptProposedAction()
    def dropEvent(self,event):
        if not self.active or self.peer=='saved' or self.peer.startswith('m:'):return
        paths=[Path(x.toLocalFile()) for x in event.mimeData().urls() if x.isLocalFile() and Path(x.toLocalFile()).is_file()]
        if paths and QMessageBox.question(self,t('send'),'@'+self.data[self.peer]['name']+'\n'+'\n'.join(p.name for p in paths))==QMessageBox.Yes:
            for p in paths:self.command('send',self.peer,p.name,str(p))
            event.acceptProposedAction()
    def pair(self):
        name,ok=QInputDialog.getText(self,t('link'),f'@{self.me}   ·   {self.fp[:16]}\n'+t('steps'))
        if ok and name.strip():self.command('pair',name.strip())
    def room(self):
        if self.call:return self.start_call(self.call.peer)
        dialog=QDialog(self)
        dialog.setWindowTitle(t('room'))
        dialog.resize(450,420)
        v=layout(dialog,pad=18)
        hint=QLabel(t('pick'))
        hint.setWordWrap(True)
        v.addWidget(hint)
        peers=QListWidget()
        v.addWidget(peers)
        for fp,r in self.data.items():
            if fp=='saved' or fp.startswith('m:'):continue
            item=QListWidgetItem('@'+r['name'])
            item.setData(Qt.UserRole,fp)
            item.setCheckState(Qt.Unchecked)
            peers.addItem(item)
        go=button(t('call'),dialog.accept,'accent')
        v.addWidget(go)
        go.setEnabled(False)
        def selected():
            return {peers.item(i).data(Qt.UserRole):peers.item(i).text() for i in range(peers.count()) if peers.item(i).checkState()==Qt.Checked}
        peers.itemChanged.connect(lambda *_:go.setEnabled(len(selected())==2))
        if dialog.exec() and not self.call:
            group=selected()
            if len(group)==2:self.start_call(next(iter(group)),group=group)
    def start_call(self,peer,offer=None,group=None):
        if self.call:
            if offer:self.command('signal',peer,dict(event='end',call=offer['call']))
            elif WIN:
                if self.popup:self.popup.showNormal();self.popup.raise_()
            else:webbrowser.open(self.call.url)
            return
        token=offer['call'] if offer else uid()
        self.call=Call(peer,token,lambda fp,p:self.command('signal',fp,p),offer,i18n.index,group)
        self.command('ice',peer,token)
        QTimer.singleShot(1700,lambda:self.launch_call(token))
    def launch_call(self,token):
        if self.call and self.call.token==token and not self.call.started:
            self.call.started=True
            if WIN:
                self.popup=CallWindow(self.call,self)
                self.popup.destroyed.connect(lambda *args:setattr(self,'popup',None))
                self.popup.show()
                return
            if not webbrowser.open(self.call.url):QMessageBox.information(self,'SCP',self.call.url)
    def clean_call(self):
        if self.call and (self.call.closed or time.monotonic()-self.call.last>90):
            if self.popup:self.popup.close()
            self.call.close()
            self.call=None
            self.command('quiet')
    def rtc(self,fp,p):
        if self.call and fp in self.call.members and self.call.token==p.get('call'):
            p=dict(p,slot=self.call.members.index(fp))
            if not self.call.inbox.full():self.call.inbox.put(p)
        elif p['event']=='groupOffer' and not fp.startswith('m:'):
            name='@'+self.data.get(fp,{}).get('name',fp[:16])
            if not self.call and QMessageBox.question(self,t('room'),name+'\n'+t('join3'),QMessageBox.Yes|QMessageBox.No,QMessageBox.No)==QMessageBox.Yes:
                self.start_call(fp,dict(p,slot=0),{fp:name})
            else:self.command('signal',fp,dict(event='end',call=p['call']))
        elif p['event']=='offer' and not p.get('direct') and not fp.startswith('m:'):
            if not self.call and QMessageBox.question(self,t('call'),t('accept')+' @'+self.data.get(fp,{}).get('name',fp[:16]))==QMessageBox.Yes:
                self.start_call(fp,p)
            else:self.command('signal',fp,dict(event='end',call=p['call']))
    def older(self):
        self.limit+=250
        self.last=None
        self.refresh()
        QTimer.singleShot(50,lambda:self.scroll.verticalScrollBar().setValue(0))
    def fingerprint(self,fp):
        QMessageBox.information(self,t('key'),fp[:32]+'\n'+fp[32:])
    def archive(self):
        file=QFileDialog.getOpenFileName(self,t('import'),'','SCP (*.scp)')[0]
        if file:
            pwd,ok=QInputDialog.getText(self,t('import'),t('archive'),QLineEdit.Password)
            if ok:self.command('archive',file,pwd)
    def add(self):
        if self.search.text().strip():self.command('add',self.search.text())
    def file(self):
        path=QFileDialog.getOpenFileName(self,t('file'))[0]
        if path:self.command('send',self.peer,Path(path).name,path)
    def send(self):
        body=self.input.text().strip()
        if body and not self.pending:
            self.pending=(self.peer,body)
            self.command('send',self.peer,body,None)
    def select(self,fp):
        self.drafts[self.peer]=self.input.text()
        self.limit=250
        self.peer=fp
        self.input.setText(self.drafts.get(fp,''))
        self.input.setFocus()
        self.last=None
        self.lastlist=None
        self.find.clear()
        if fp!='saved':self.command('read',fp)
        self.refresh()
    def receive(self,event,value):
        if event=='opened':self.opened(*value)
        elif event=='closed':self.login()
        elif event=='failed':
            self.submit.setEnabled(True)
            self.toggle.setEnabled(True)
            self.language.setEnabled(True)
            self.error.setText(t(value))
        elif not self.active:return
        elif event=='response':self.response(*value)
        elif event=='profile':
            profile,self.approvals=value
            role=profile.get('role','user')
            self.panel.setVisible(role in ('sysadmin','admin','moderator'))
            premium='  ✦ PREMIUM' if profile.get('premium') else ''
            self.userbtn.setText('@'+profile.get('name',self.me)+'  ·  L'+str(profile.get('level',1))+'\n'+str(profile.get('badge') or role).upper()+premium)
            self.userbtn.setStyleSheet('color:#f9ce79' if premium else '')
        elif event=='stats':
            desc=t('stats').split(' · ')
            body='\n'.join(f'{label}    {value.get(key,0)}' for label,key in zip(desc,['users','online','pending','blocked']))
            QMessageBox.information(self,t('panel'),body if value else t('denied'))
        elif event=='rtc':self.rtc(*value)
        elif event=='ice':
            if self.call and self.call.token==value[0]:
                self.call.ice=value[1]
                self.launch_call(value[0])
        elif event=='error':
            self.pending=None
            QMessageBox.warning(self,'SCP',t(value))
        elif event=='status':
            self.state.setText(('●  ' if value=='online' else '○  ')+t(value))
        elif event=='sent':
            if value==self.pending:
                self.pending=None
                if self.peer==value[0] and self.input.text().strip()==value[1]:self.input.clear()
                if self.drafts.get(value[0],'').strip()==value[1]:self.drafts.pop(value[0])
        elif event=='select':
            self.search.clear()
            self.select(value)
        elif event=='snapshot':
            old=self.data
            self.data,self.online,self.transfers=value
            for fp,r in self.data.items():
                if r['unread'] and self.peer==fp and self.isActiveWindow():self.command('read',fp)
                elif old and r['unread']>old.get(fp,{}).get('unread',0):
                    self.tray.showMessage('SCP Messenger','@'+r['name'])
            self.refresh()
    def download(self,r):
        if not r.get('ready'):return self.command('download',self.peer,r['id'])
        safe=re.sub(r'[^\w. -]','_',r['body'])[:120].strip(' .') or 'file'
        dest=QFileDialog.getSaveFileName(self,t('save'),safe)[0]
        if dest:self.command('save',self.peer,r['id'],dest)
    def refresh(self):
        if not self.active or self.peer not in self.data:return
        rows=self.data[self.peer]
        saved=self.peer=='saved'
        self.title.setText(t('saved') if saved else '@'+rows['name'])
        self.sub.setText(t('local' if saved else 'online' if self.peer in self.online else 'offline'))
        mirror=self.peer.startswith('m:')
        writable=rows.get('chat',True)
        if mirror:
            until=self.approvals.get(self.peer[2:],0)
            self.sub.setText(t('access') if until==253402214400000 else t('direct')+' '+datetime.fromtimestamp(until/1000).strftime('%d.%m %H:%M') if until>now() else t('mirror' if writable else 'view'))
        self.input.setEnabled(writable)
        self.callbtn.setVisible(not saved and writable and self.peer!='m:local-favorites')
        self.attach.setVisible(not saved and not mirror)
        self.keybtn.setVisible(not saved and not mirror)
        listing=[(f,self.data[f]['unread'],f in self.online) for f in ['saved']+[x for x in self.data if x!='saved']]
        if listing!=self.lastlist:
            self.contacts.clear()
            for f,count,on in listing:
                text='★   '+t('saved') if f=='saved' else ('●   ' if on else '○   ')+'@'+self.data[f]['name']
                item=QListWidgetItem(text+(f'   • {count}' if count else ''))
                if f!='saved':item.setIcon(avatar(self.data[f]['name']))
                item.setData(Qt.UserRole,f)
                self.contacts.addItem(item)
                if f==self.peer:self.contacts.setCurrentItem(item)
            self.lastlist=listing
        q=self.find.text().casefold()
        records=[r for r in rows['rows'] if (not r.get('expiry') or r['expiry']>now()) and q in r['body'].casefold()]
        signature=(records,self.transfers)
        if self.last==signature:return
        bar=self.scroll.verticalScrollBar()
        keep=bar.value() if self.last and bar.maximum()-bar.value()>30 else None
        self.last=signature
        area=QWidget()
        v=layout(area,pad=8)
        v.addStretch()
        if not records:
            note=label(t('empty'),'note')
            note.setAlignment(Qt.AlignCenter)
            v.addWidget(note)
            v.addStretch()
        if len(records)>self.limit:v.addWidget(button(t('older'),self.older))
        records=records[-self.limit:]
        for r in records:
            row=layout(h=True)
            mine=r['mine']
            if mine:row.addStretch()
            bubble=QFrame()
            bubble.setObjectName('mine' if mine else 'incoming')
            bubble.setMaximumWidth(max(300,int((self.width()-360)*.78)))
            stack=layout(bubble,pad=12)
            bubble.setMinimumWidth(min(360,max(142,self.fontMetrics().horizontalAdvance(r["body"][:72])+38)))
            body=label(r['body']+('\n'+r['caption'] if r.get('caption') else ''),'body')
            body.setWordWrap(True)
            body.setContextMenuPolicy(Qt.CustomContextMenu)
            body.customContextMenuRequested.connect(lambda pos,body=body,r=r,fp=self.peer:self.actions(fp,r,body.mapToGlobal(pos)))
            body.setTextInteractionFlags(Qt.TextSelectableByMouse)
            if r.get('hidden'):
                body.hide()
                stack.addWidget(button(t('show'),body.show))
            stack.addWidget(body)
            if r.get('file'):
                stack.addWidget(label('%.2f MiB'%(r['size']/1048576),'note'))
                if not mine or mirror:
                    progress=self.transfers.get((self.peer,r['id']))
                    if progress is None:stack.addWidget(button(t('save' if r.get('ready') else 'get'),lambda r=r:self.download(r)))
                    else:stack.addWidget(label(str(round(progress*100/max(r['size'],1)))+'%'))
            try:stamp=datetime.fromtimestamp(r['time']/1000).strftime('%d.%m   %H:%M')
            except Exception:stamp='—'
            stack.addWidget(label(stamp+'   '+r.get('status',''),'note'))
            row.addWidget(bubble)
            if not mine:row.addStretch()
            v.addLayout(row)
        self.scroll.setWidget(area)
        QTimer.singleShot(0,lambda:bar.setValue(keep if keep is not None else bar.maximum()) if self.active else None)
    def closeEvent(self,event):
        if WIN and self.tray.isVisible() and not self.quitting:
            event.ignore()
            self.hide()
            return
        if self.popup:self.popup.close()
        if self.call:self.call.close();self.call=None
        self.worker.requestInterruption()
        if self.worker.isRunning():
            event.ignore()
            self.hide()
            QTimer.singleShot(100,self.close)
        else:
            event.accept()
            QApplication.instance().quit()

if __name__=='__main__':
    app=QApplication(sys.argv)
    app.setApplicationName('SCP Desktop')
    app.setOrganizationName('SCP Messenger')
    app.setStyle('Fusion')
    app.setStyleSheet(CSS)
    i18n.index=int(QSettings().value('language',i18n.index))
    root=Path(QStandardPaths.writableLocation(QStandardPaths.AppLocalDataLocation))
    root.mkdir(exist_ok=True,parents=True)
    lock=QLockFile(str(root/'instance.lock'))
    if not lock.tryLock(100):sys.exit(1)
    win=App(root)
    if '--tray' not in sys.argv or not win.tray.isVisible():win.show()
    if '--smoke' in sys.argv:
        if WIN:
            win.call=Call('mock',uid(),lambda *args:None,dict(event='end'),0)
            win.launch_call(win.call.token)
            assert win.popup is not None
            def verify_window():
                if not win.call or not win.call.closed:
                    print('Call page did not complete local handshake',flush=True)
                    os._exit(7)
                win.exit_app()
            win.timer.stop()
            QTimer.singleShot(8500,verify_window)
        else:QTimer.singleShot(350,win.exit_app)
    sys.exit(app.exec())
