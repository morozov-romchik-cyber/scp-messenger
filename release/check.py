"""Run from the checkout with Python 3. Optional APK check needs Android build tools."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile

root = Path(__file__).resolve().parents[1]
src = root / 'app/src/main'
cli = argparse.ArgumentParser()
cli.add_argument('--apk', type=Path)
cli.add_argument('--cert-sha256', help='Trusted SHA-256 from the previous release certificate')
args = cli.parse_args()

def check(value, error):
    if not value:
        raise SystemExit(error)

notes = json.loads((src / 'assets/update_history.json').read_text(encoding='utf-8'))
codes = [tuple(map(int, entry['version'].split('.'))) for entry in notes]
check(codes and codes == sorted(set(codes), reverse=True), 'Duplicate or unordered releases')
for entry in notes:
    v = entry['version']
    check(re.fullmatch(r'\d\.\d\.\d\.\d(?:\.\d){0,2}', v) and int(v.replace('.', '')) == entry['code'], v)
    check(entry['title'].strip() and entry['changes'] and all(s.strip() for s in entry['changes']), v)
patch=json.loads((src / 'assets/lang/patch.json').read_text(encoding='utf-8'))
for key,values in patch.items():
    check(len(values)==5 and all(v.strip() and not re.search('[А-Яа-яЁё]',v) for v in values),key)
for key in ['Мой профиль','Чаты','Контакты','Данные и память','Фонд SCP','Настройки чатов','Конфиденциальность','Файлы','Вложения','ДИАЛОГИ','Группы','Боты','Каналы','Не в сети','Все записи']:
    check(key in patch,key)
for entry in notes[:6]:
    for key in [entry['title'],*entry['changes']]:
        check(key in patch,'Missing translation: '+key)
print('Localization:',len(patch),'strings in six languages')
current = notes[0]['version']
print('Release history:', current, len(notes))
android = '{http://schemas.android.com/apk/res/android}'
app = ET.parse(src / 'AndroidManifest.xml').getroot().find('application')
for flag in ('allowBackup', 'usesCleartextTraffic'):
    check(app.get(android + flag) == 'false', flag)
check(app.get(android+'debuggable','false') == 'false', 'Debug manifest')
for node in app:
    if node.tag in ('service', 'provider', 'receiver'):
        check(node.get(android+'exported') == 'false', 'Review exported '+node.tag)
print('Source manifest checks passed')
if args.apk:
    check(args.cert_sha256 and re.fullmatch('[a-fA-F0-9]{64}',args.cert_sha256),'Provide trusted --cert-sha256')
    with zipfile.ZipFile(args.apk) as apk:
        check(apk.testzip() is None,'Corrupt APK')
        check(json.loads(apk.read('assets/update_history.json')) == notes, 'Mismatched APK history')
        for path in apk.namelist():
            check(not path.lower().endswith(('.jks','.p12','.keystore','.env')), 'Review '+path)
    output = subprocess.check_output(['apksigner','verify','--print-certs',str(args.apk)],text=True)
    digests = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]+)',output)
    check([s.lower() for s in digests] == [args.cert_sha256.lower()],'Signing identity mismatch')
    info = subprocess.check_output(['aapt','dump','badging',str(args.apk)],text=True)
    check("versionName='"+current+"'" in info and 'application-debuggable' not in info,'APK version or debug flag')
    print('APK SHA-256:',hashlib.sha256(args.apk.read_bytes()).hexdigest())
else:
    print('APK not supplied. Binary checks skipped.')
