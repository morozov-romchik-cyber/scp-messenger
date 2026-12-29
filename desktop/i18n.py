from PySide6.QtCore import QLocale
languages=['Русский','English','简体中文','Deutsch','Français','Español']
index={'ru':0,'zh':2,'de':3,'fr':4,'es':5}.get(QLocale.system().name()[:2],1)
rows="""room|Втроём|Group call|三人通话|Dreiergruppe|Appel à trois|Llamada de tres
pick|Выберите два контакта ПК с Desktop 0.5. Если списка нет, добавьте друг друга по имени ПК через Ctrl+N. Ваш ПК передаёт звук и видео между участниками. При вашем выходе звонок завершится.|Select two Desktop 0.5 contacts. Add each other with Ctrl+N first. Your PC relays media and the call ends when you leave.|选择两个 Desktop 0.5 联系人。用 Ctrl+N 互相添加。你的电脑中转音视频，退出后通话结束。|Zwei Desktop-0.5-Kontakte wählen. Zuerst gegenseitig mit Ctrl+N hinzufügen. Ihr PC leitet Medien weiter. Beim Verlassen endet der Anruf.|Choisissez deux contacts Desktop 0.5. Ajoutez-vous via Ctrl+N. Votre PC relaie les flux. Votre départ termine l’appel.|Elige dos contactos de Desktop 0.5. Agréguense con Ctrl+N. Tu PC retransmite los medios. Al salir termina la llamada.
join3|Войти в звонок на троих? Организатор передаёт ваши звук и видео другому участнику. При выходе организатора звонок завершится.|Join a three-way call? The host forwards your audio and video to another participant. Leaving as host ends the call.|加入三人通话？主持人会向另一人转发你的音视频。主持人退出后通话结束。|Zu dritt telefonieren? Der Host leitet Ton und Bild an eine weitere Person weiter. Verlässt er den Anruf, endet dieser.|Rejoindre à trois ? L’hôte transmet votre son et votre vidéo à une autre personne. Son départ termine l’appel.|¿Unirse a la llamada de tres? El anfitrión comparte tu audio y vídeo con otra persona. Al salir el anfitrión finaliza la llamada.
device|Подключить телефон без выбора нового ника|Link phone without choosing a new username|关联手机，无需另选昵称|Handy ohne neuen Wunschnamen koppeln|Associer le téléphone sans choisir de pseudo|Vincular el móvil sin elegir otro nombre
alias|ПК получит техническое имя автоматически. Задайте локальный пароль и подтвердите подключение на телефоне.|The PC gets an automatic device name. Set a local password and confirm on your phone.|电脑会自动获得设备名。设置本机密码后在手机确认。|Der PC erhält einen Gerätenamen. Lokales Passwort festlegen und am Handy bestätigen.|Le nom du PC est automatique. Définissez un mot de passe local et confirmez sur le téléphone.|El PC recibe un nombre automático. Elige una contraseña local y confirma en el móvil.
edit|Изменить|Edit|编辑|Bearbeiten|Modifier|Editar
hide|Удалить у меня|Delete for me|仅为自己删除|Für mich löschen|Supprimer pour moi|Eliminar para mí
delete|Удалить у всех|Delete for everyone|为所有人删除|Für alle löschen|Supprimer pour tous|Eliminar para todos
copy|Копировать|Copy|复制|Kopieren|Copier|Copiar
access|Автономно до отзыва|Independent until revoked|独立使用直到撤销|Unabhängig bis Widerruf|Autonome jusqu’à révocation|Independiente hasta revocación
people|Пользователи|Users|用户|Benutzer|Utilisateurs|Usuarios
audit|Журнал действий|Audit log|操作记录|Protokoll|Journal|Historial
roster|Сотрудники|Staff|工作人员|Personal|Équipe|Personal
reports|Жалобы|Reports|投诉|Meldungen|Signalements|Denuncias
ban|Блокировка в минутах|Ban duration in minutes|封禁分钟数|Sperre in Minuten|Blocage en minutes|Bloqueo en minutos
unblock|Разблокировать|Unblock|解除封禁|Entsperren|Débloquer|Desbloquear
role|Роль|Role|角色|Rolle|Rôle|Rol
done|Выполнено|Done|完成|Erledigt|Terminé|Listo
permit|Нет доступа. Для управления с ПК разрешите его на телефоне в SCP Desktop.|Access denied. Enable management under SCP Desktop on your phone.|无权访问。在手机 SCP Desktop 中授权。|Kein Zugriff. Verwaltung auf dem Handy unter SCP Desktop erlauben.|Accès refusé. Activez la gestion dans SCP Desktop sur le téléphone.|Acceso denegado. Activa la gestión en SCP Desktop en tu móvil.
feeds|Каналы|Channels|频道|Kanäle|Chaînes|Canales
next|Далее|Next|下一页|Weiter|Suivant|Siguiente
mini|Поверх окон|Always on top|置顶小窗|Immer im Vordergrund|Toujours au premier plan|Siempre visible
look|Оформление|Appearance|外观|Darstellung|Apparence|Aspecto
snow|Снег|Snow|雪|Schnee|Neige|Nieve
rain|Дождь|Rain|雨|Regen|Pluie|Lluvia
off|Выключить|Off|关|Aus|Désactiver|Desactivar
start|Запускать с Windows|Start with Windows|开机启动|Mit Windows starten|Lancer avec Windows|Iniciar con Windows
quit|Выйти из приложения|Quit|退出程序|Beenden|Quitter|Salir
open|Открыть|Open|打开|Öffnen|Ouvrir|Abrir
update|Проверить обновления|Check for updates|检查更新|Updates suchen|Vérifier les mises à jour|Buscar actualizaciones
current|Новых выпусков Windows нет|No newer Windows releases|没有新版本|Keine neuen Versionen|Aucune nouvelle version|No hay versiones nuevas
install|Установить обновление и закрыть приложение?|Install update and quit?|安装更新并退出？|Update installieren und beenden?|Installer et quitter ?|¿Actualizar y salir?
source|Выберите экран или окно|Select screen or window|选择屏幕或窗口|Bildschirm oder Fenster wählen|Sélectionner un écran ou une fenêtre|Selecciona pantalla o ventana
allow|Разрешить доступ|Allow access|允许访问|Zugriff zulassen|Autoriser|Permitir acceso
panel|Админпанель|Admin panel|管理面板|Verwaltung|Administration|Administración
stats|Пользователи · В сети · В очереди · Блокировки|Users · Online · Queued · Blocked|用户 · 在线 · 排队 · 封禁|Nutzer · Online · Wartend · Gesperrt|Utilisateurs · En ligne · En attente · Bloqués|Usuarios · En línea · En cola · Bloqueados
auto|Автозагрузка файлов Android|Auto-download Android files|自动下载安卓文件|Android-Dateien automatisch laden|Téléchargement auto Android|Descarga automática de Android
direct|Автономно до|Independent until|独立访问截止|Unabhängig bis|Autonome jusqu’à|Independiente hasta
link|Связать с Android|Link Android|关联安卓|Android koppeln|Associer Android|Vincular Android
steps|На телефоне откройте профиль → SCP Desktop. Подтвердите имя и код выше. Здесь введите сетевое имя телефона.|On Android open Profile → SCP Desktop. Confirm the name and code above. Enter your phone username here.|在手机个人资料 → SCP Desktop 确认上方名称和指纹。在这里输入手机账号。|Im Android-Profil unter SCP Desktop Name und Code bestätigen. Hier den Nutzernamen des Handys eingeben.|Sur Android confirmez le nom et le code sous Profil → SCP Desktop. Ici indiquez le pseudo du téléphone.|En Perfil → SCP Desktop confirma el nombre y código. Escribe aquí el usuario del móvil.
call|Звонок|Call|通话|Anruf|Appel|Llamar
accept|Принять звонок от|Answer call from|接听来电|Anruf annehmen von|Accepter l’appel de|Aceptar llamada de
older|Показать ещё|Show earlier|更早的消息|Ältere anzeigen|Voir plus|Ver anteriores
mirror|Через Android|Via Android|通过安卓|Über Android|Via Android|Vía Android
view|Только просмотр|Read only|只读|Nur lesen|Lecture seule|Solo lectura
login|Войти|Sign in|登录|Anmelden|Connexion|Entrar
new|Создать профиль|Create profile|创建账号|Profil erstellen|Créer un profil|Crear perfil
info|Для ПК нужен новый сетевой ник. Пароль открывает профиль только на этом компьютере.|Use a new network name for this PC. Your password unlocks this profile only on this computer.|电脑需要新的用户名。密码仅用于解锁本机账号。|Für diesen PC ist ein neuer Nutzername nötig. Das Passwort gilt nur auf diesem Gerät.|Choisissez un nouveau pseudo pour ce PC. Le mot de passe ouvre ce profil sur cet ordinateur uniquement.|Elige otro nombre para el PC. La contraseña solo abre el perfil en este equipo.
name|Ник · 3–32 символа A–Z, 0–9, _|Username · 3–32 letters A–Z, 0–9, _|用户名 · 3–32 位 A–Z、0–9、_|Name · 3–32 Zeichen A–Z, 0–9, _|Pseudo · 3 à 32 caractères A–Z, 0–9, _|Usuario · 3–32 caracteres A–Z, 0–9, _
pass|Пароль · от 10 символов|Password · 10+ characters|密码 · 至少10位|Passwort · ab 10 Zeichen|Mot de passe · 10 caractères min.|Contraseña · mínimo 10 caracteres
repeat|Повтори пароль|Confirm password|确认密码|Passwort bestätigen|Confirmer le mot de passe|Confirmar contraseña
wrong|Проверь пароль|Check your password|请检查密码|Passwort prüfen|Vérifiez le mot de passe|Revisa la contraseña
taken|Имя занято или зарезервировано|Username taken or reserved|用户名已被使用或保留|Name vergeben oder reserviert|Pseudo pris ou réservé|Nombre ocupado o reservado
network|Нет связи. Повторим автоматически.|Offline. Retrying automatically.|离线，正在重试。|Offline. Automatischer Neuversuch.|Hors ligne. Nouvelle tentative automatique.|Sin conexión. Reintentando.
invalid|Операция не выполнена|Operation failed|操作失败|Vorgang fehlgeschlagen|Échec de l’opération|Error en la operación
denied|Доступ закрыт сервером|Access denied by server|服务器拒绝访问|Zugriff vom Server verweigert|Accès refusé par le serveur|Acceso denegado por el servidor
contact|Контакт не найден|Contact not found|未找到联系人|Kontakt nicht gefunden|Contact introuvable|Contacto no encontrado
saved|Избранное|Saved messages|收藏|Gespeichert|Favoris|Guardados
search|Найти по @нику|Find by @username|搜索用户名|Nach @Name suchen|Chercher par @pseudo|Buscar por @usuario
local|Только на этом компьютере|Only on this computer|仅在此电脑上|Nur auf diesem Computer|Sur cet ordinateur uniquement|Solo en este equipo
import|Импорт из Android|Import from Android|从安卓导入|Android-Import|Importer depuis Android|Importar desde Android
archive|Пароль резервной копии|Backup password|备份密码|Backup-Passwort|Mot de passe de la sauvegarde|Contraseña de la copia
online|В сети|Online|在线|Online|En ligne|En línea
offline|Не в сети|Offline|离线|Offline|Hors ligne|Sin conexión
logout|Сменить профиль|Switch profile|切换账号|Profil wechseln|Changer de profil|Cambiar perfil
write|Сообщение…|Message…|消息…|Nachricht…|Message…|Mensaje…
send|Отправить|Send|发送|Senden|Envoyer|Enviar
file|Файл до 32 МиБ|File up to 32 MiB|文件最大32 MiB|Datei bis 32 MiB|Fichier de 32 Mio max.|Archivo hasta 32 MiB
get|Скачать|Download|下载|Herunterladen|Télécharger|Descargar
save|Сохранить|Save|保存|Speichern|Enregistrer|Guardar
empty|Здесь пока нет сообщений|No messages yet|暂无消息|Noch keine Nachrichten|Aucun message|Sin mensajes
show|Показать|Show|显示|Anzeigen|Afficher|Mostrar
length|До 16 КиБ текста|Text up to 16 KiB|文本最多16 KiB|Text bis 16 KiB|Texte de 16 Kio max.|Texto hasta 16 KiB
key|Отпечаток ключа|Key fingerprint|密钥指纹|Schlüsselfingerabdruck|Empreinte de la clé|Huella de la clave
chats|Чаты|Chats|聊天|Chats|Discussions|Chats
busy|Подключение…|Connecting…|连接中…|Verbinden…|Connexion…|Conectando…
history|Последние 500 записей|Latest 500 entries|最近500条|Letzte 500 Einträge|500 dernières entrées|Últimas 500 entradas
other|Этот тип сообщения пока не поддерживается|Unsupported message type|暂不支持此消息类型|Nachrichtentyp nicht unterstützt|Type de message non pris en charge|Tipo de mensaje no admitido
find|Поиск в переписке|Search messages|搜索消息|Nachrichten durchsuchen|Rechercher des messages|Buscar mensajes"""
table={s.split('|')[0]:s.split('|')[1:] for s in rows.splitlines()}
def t(key):return table.get(key,table['invalid'])[index]
