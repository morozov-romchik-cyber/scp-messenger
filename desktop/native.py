"""Windows-only call window, startup preference and release checks."""
import sys,os,subprocess,re,hashlib,urllib.request,json,tempfile,threading
from pathlib import Path
from PySide6.QtCore import QUrl,Qt,QObject,Signal,QTimer
from PySide6.QtWidgets import QMainWindow,QMessageBox,QInputDialog
from PySide6.QtWebEngineCore import QWebEnginePage,QWebEngineSettings,QWebEngineProfile
from PySide6.QtWebEngineWidgets import QWebEngineView
from i18n import t

class LocalPage(QWebEnginePage):
    def acceptNavigationRequest(self,url,kind,main):
        return url==self.allowed

class CallWindow(QMainWindow):
    def __init__(self,call,parent):
        super().__init__(parent,Qt.Window)
        self.call=call
        self.setWindowTitle('SCP Messenger   /   '+t('call'))
        self.resize(1060,730)
        self.setAttribute(Qt.WA_DeleteOnClose)
        self.view=QWebEngineView(self)
        self.setCentralWidget(self.view)
        self.profile=QWebEngineProfile(self.view)
        page=LocalPage(self.profile,self.profile)
        page.allowed=QUrl(call.url)
        self.view.setPage(page)
        for setting in ('ScreenCaptureEnabled','FullScreenSupportEnabled'):
            page.settings().setAttribute(getattr(QWebEngineSettings.WebAttribute,setting),True)
        page.settings().setAttribute(QWebEngineSettings.WebAttribute.PlaybackRequiresUserGesture,False)
        page.permissionRequested.connect(self.permission)
        page.desktopMediaRequested.connect(self.sources)
        page.fullScreenRequested.connect(self.full)
        self.strip=self.addToolBar('SCP')
        self.strip.setMovable(False)
        small=self.strip.addAction('◲   '+t('mini'))
        small.setCheckable(True)
        small.toggled.connect(self.mini)
        self.view.load(page.allowed)
    def mini(self,on):
        if on:self.previous=self.saveGeometry()
        self.setWindowFlag(Qt.WindowStaysOnTopHint,on)
        if on:self.resize(460,320)
        else:self.restoreGeometry(self.previous)
        self.view.page().runJavaScript('document.body.classList.toggle("compact",'+str(on).lower()+')')
        self.show()
    def full(self,r):
        self.strip.setVisible(not r.toggleOn())
        r.accept()
        if r.toggleOn():self.showFullScreen()
        else:self.showNormal()
    def permission(self,r):
        kind=r.permissionType().name
        if self.view.url()!=QUrl(self.call.url) or kind not in ('MediaAudioCapture','MediaVideoCapture','MediaAudioVideoCapture','DesktopVideoCapture','DesktopAudioVideoCapture'):
            r.deny()
        elif kind=='DesktopVideoCapture' or QMessageBox.question(self,'SCP',t('allow')+' '+kind+'?',QMessageBox.Yes|QMessageBox.No,QMessageBox.No)==QMessageBox.Yes:r.grant()
        else:r.deny()
    def sources(self,r):
        choices=[]
        for model,fn in [(r.screensModel(),r.selectScreen),(r.windowsModel(),r.selectWindow)]:
            for i in range(model.rowCount()):
                index=model.index(i,0)
                choices.append((str(len(choices)+1)+'  ·  '+str(index.data()),fn,index))
        if not choices:return r.cancel()
        items=[x[0] for x in choices]
        name,ok=QInputDialog.getItem(self,'SCP',t('source'),items,0,False)
        if ok:
            _,fn,index=choices[items.index(name)]
            if index.isValid():return fn(index)
        r.cancel()
    def closeEvent(self,e):
        if not self.call.closed:
            self.view.page().runJavaScript("if(typeof finish==='function')finish()")
        super().closeEvent(e)

def startup(value=None):
    import winreg
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER,r'Software\Microsoft\Windows\CurrentVersion\Run') as key:
        name='SCP Messenger'
        if value is True:winreg.SetValueEx(key,name,0,winreg.REG_SZ,'"'+sys.executable+'" --tray')
        if value is False:
            try:winreg.DeleteValue(key,name)
            except FileNotFoundError:pass
        try:return winreg.QueryValueEx(key,name)[0]=='"'+sys.executable+'" --tray'
        except FileNotFoundError:return False

class Updates(QObject):
    ready=Signal(str)
    error=Signal()
    def check(self,manual=False):
        if getattr(self,'running',False):return
        self.running=True
        def fetch():
            try:
                url='https://api.github.com/repos/morozov-romchik-cyber/scp-messenger/releases?per_page=30'
                with urllib.request.urlopen(url,timeout=12) as res:releases=json.load(res)
                options=[]
                for release in releases:
                    match=re.fullmatch(r'desktop-v(\d+)\.(\d+)\.(\d+)',release['tag_name'])
                    if not match or release['draft'] or release['prerelease']:continue
                    version=tuple(map(int,match.groups()))
                    for a in release['assets']:
                        if version>(0,4,0) and a['name']=='SCP-Messenger-Setup.exe' and re.fullmatch('sha256:[0-9a-f]{64}',a.get('digest') or ''):
                            options.append((version,a))
                if not options:
                    if manual:self.ready.emit('')
                    return
                _,a=max(options,key=lambda e:e[0])
                if not a['browser_download_url'].startswith('https://github.com/morozov-romchik-cyber/scp-messenger/releases/download/'):raise ValueError()
                if not 0<a['size']<500000000:raise ValueError()
                out=Path(tempfile.mkdtemp())/'SCP-Messenger-Setup.exe'
                h=hashlib.sha256()
                with urllib.request.urlopen(a['browser_download_url'],timeout=60) as res,out.open('xb') as f:
                    while chunk:=res.read(1048576):
                        if f.tell()+len(chunk)>a['size']:raise ValueError()
                        f.write(chunk);h.update(chunk)
                if 'sha256:'+h.hexdigest()!=a['digest']:out.unlink();raise ValueError()
                self.ready.emit(str(out))
            except Exception:
                if manual:self.error.emit()
            finally:self.running=False
        threading.Thread(target=fetch,daemon=True).start()
