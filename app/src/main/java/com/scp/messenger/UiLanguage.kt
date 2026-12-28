package com.scp.messenger
import android.content.Context
import androidx.compose.runtime.*
import org.json.JSONObject

internal object UiLanguage {
    val choices = linkedMapOf("ru" to "Русский","en" to "English","zh" to "简体中文","de" to "Deutsch","fr" to "Français","es" to "Español")
    private var table by mutableStateOf<Map<String,String>>(emptyMap())
    var current by mutableStateOf("ru")
        private set
    var preference by mutableStateOf("auto")
        private set
    fun select(context:Context,code:String){
        require(code=="auto" || code in choices)
        context.getSharedPreferences("scp_appearance",0).edit().putString("language",code).apply()
        load(context)
    }
    private var cachedCode111=""
    private var cachedLabels111=emptyMap<String,String>()
    fun load(context:Context){
        preference=context.getSharedPreferences("scp_appearance",0).getString("language",null)?.takeIf{it in choices}?:"auto"
        val locales=context.resources.configuration.locales
        val code=if(preference=="auto") (0 until locales.size()).map{locales[it].language}.firstOrNull{it in choices}?:"en" else preference
        require(code in choices)
        if(code==cachedCode111){
            table=if(code=="ru")emptyMap() else StaticLabels.cached(context,code)+cachedLabels111
            current=code
            return
        }
        val next=if(code=="ru") emptyMap() else runCatching {
            val obj=JSONObject(context.assets.open("lang/"+code+".json").bufferedReader(Charsets.UTF_8).use{it.readText()})
            obj.keys().asSequence().associateWith{obj.getString(it)}
        }.getOrDefault(emptyMap())
        var labels=if(code=="ru")next else next+extra995.mapValues{it.value[choices.keys.indexOf(code)-1]}
        if(code!="ru"){
            val index=choices.keys.indexOf(code)-1
            val patch=JSONObject(context.assets.open("lang/patch.json").bufferedReader().use{it.readText()})
            labels=labels+patch.keys().asSequence().associateWith{patch.getJSONArray(it).getString(index)}
        }
        cachedCode111=code
        cachedLabels111=labels
        table=if(code=="ru")emptyMap() else StaticLabels.cached(context,code)+labels
        current=code
    }
    fun text(value: String): String = table[value] ?: value
}
internal fun tr(value: String): String = UiLanguage.text(value)


private val extra995=mapOf(
    "Как на устройстве" to listOf("Device language", "跟随系统", "Gerätesprache", "Langue de l’appareil", "Idioma del dispositivo"),
    "Мой профиль" to listOf("My profile", "我的个人资料", "Mein Profil", "Mon profil", "Mi perfil"),
    "Сетевой адрес" to listOf("Network address", "网络地址", "Netzwerkadresse", "Adresse réseau", "Dirección de red"),
    "ДОПУСК" to listOf("CLEARANCE", "权限等级", "FREIGABE", "ACCÈS", "ACCESO"),
    "В Фонде с" to listOf("Member since", "加入日期", "Mitglied seit", "Membre depuis", "Miembro desde"),
    "Оформление и статус" to listOf("Appearance and status", "外观与状态", "Design und Status", "Apparence et statut", "Apariencia y estado"),
    "Свернуть оформление" to listOf("Hide appearance", "收起外观", "Design ausblenden", "Masquer l’apparence", "Ocultar apariencia"),
    "Как оформить профиль и получить рамки" to listOf("Customize your profile and unlock frames", "如何自定义个人资料并获取头像框", "Profil gestalten und Rahmen erhalten", "Personnaliser le profil et obtenir des cadres", "Personalizar el perfil y conseguir marcos"),
    "Коллекция Фонда" to listOf("Foundation collection", "基金会收藏", "Stiftungssammlung", "Collection de la Fondation", "Colección de la Fundación"),
    "Первая связь" to listOf("First contact", "首次联系", "Erster Kontakt", "Premier contact", "Primer contacto"),
    "Связист" to listOf("Signal operator", "通信员", "Funker", "Opérateur radio", "Operador de radio"),
    "Куратор сети" to listOf("Network curator", "网络主管", "Netzwerkbetreuer", "Responsable réseau", "Responsable de red"),
    "Ветеран Фонда" to listOf("Foundation veteran", "基金会元老", "Stiftungsveteran", "Vétéran de la Fondation", "Veterano de la Fundación"),
    "Получено" to listOf("Earned", "已获得", "Erhalten", "Obtenu", "Obtenido"),
    "Осталось" to listOf("Remaining", "还需", "Verbleibend", "Restant", "Faltan"),
    "ПОДАРКИ" to listOf("GIFTS", "礼物", "GESCHENKE", "CADEAUX", "REGALOS"),
    "Мой инвайт-код" to listOf("My invite code", "我的邀请码", "Mein Einladungscode", "Mon code d’invitation", "Mi código de invitación"),
    "Изменить отображаемое имя" to listOf("Edit display name", "更改显示名称", "Anzeigenamen ändern", "Modifier le nom affiché", "Editar nombre visible"),
    "Изменить описание" to listOf("Edit bio", "编辑简介", "Beschreibung ändern", "Modifier la description", "Editar descripción"),
    "Изменить пароль" to listOf("Change password", "更改密码", "Passwort ändern", "Changer le mot de passe", "Cambiar contraseña"),
    "Текст сообщений • AES-256-GCM" to listOf("Message text • AES-256-GCM", "消息文本 • AES-256-GCM", "Nachrichtentext • AES-256-GCM", "Texte des messages • AES-256-GCM", "Texto de mensajes • AES-256-GCM"),
    "Облегчённый режим" to listOf("Lite mode", "轻量模式", "Lite-Modus", "Mode léger", "Modo ligero"),
    "Меньше анимаций и фоновых эффектов" to listOf("Fewer animations and background effects", "减少动画和背景特效", "Weniger Animationen und Effekte", "Moins d’animations et d’effets", "Menos animaciones y efectos"),
    "Открытая бета" to listOf("Open beta", "公开测试", "Offene Beta", "Bêta ouverte", "Beta abierta"),
    "Закрыть панель тестирования" to listOf("Close test panel", "关闭测试面板", "Testbereich schließen", "Fermer les tests", "Cerrar pruebas"),
    "Жалоба" to listOf("Report", "举报", "Melden", "Signaler", "Denunciar"),
    "Запрос O5" to listOf("O5 request", "O5 请求", "O5-Anfrage", "Demande O5", "Solicitud O5"),
    "Синхронизация устройств" to listOf("Sync devices", "同步设备", "Geräte synchronisieren", "Synchroniser les appareils", "Sincronizar dispositivos"),
    "Резервная копия переписки" to listOf("Chat backup", "聊天备份", "Chat-Sicherung", "Sauvegarde des discussions", "Copia de chats"),
    "УВЕДОМЛЕНИЯ" to listOf("NOTIFICATIONS", "通知", "BENACHRICHTIGUNGEN", "NOTIFICATIONS", "NOTIFICACIONES"),
    "Сообщения из всех чатов" to listOf("Messages from all chats", "所有聊天消息", "Alle Chats", "Tous les messages", "Mensajes de todos los chats"),
    "Колокольчик в чате отключает уведомления только для него." to listOf("The bell mutes only that chat.", "铃铛仅静音该聊天。", "Die Glocke schaltet nur diesen Chat stumm.", "La cloche coupe les alertes de cette discussion uniquement.", "La campana solo silencia ese chat."),
    "Настройки сообщений в Android" to listOf("Android notification settings", "Android 通知设置", "Android-Benachrichtigungen", "Notifications Android", "Notificaciones de Android"),
    "Принимать в фоне" to listOf("Receive in background", "后台接收", "Im Hintergrund empfangen", "Recevoir en arrière-plan", "Recibir en segundo plano"),
    "Служба работает при закрытом окне и показывает постоянное уведомление. Может увеличить расход батареи." to listOf("The service stays active with a persistent notification when the window closes. This may use more battery.", "关闭窗口后服务仍会运行并显示常驻通知，可能增加耗电量。", "Bei geschlossenem Fenster bleibt der Dienst mit dauerhafter Benachrichtigung aktiv. Dies kann mehr Strom verbrauchen.", "Le service reste actif avec une notification permanente après fermeture. La consommation peut augmenter.", "El servicio sigue activo con una notificación permanente al cerrar la ventana. Puede consumir más batería."),
    "Стандартный SCP-фон" to listOf("Default SCP background", "默认 SCP 背景", "SCP-Standardhintergrund", "Fond SCP par défaut", "Fondo SCP predeterminado"),
    "Своё изображение • оригинал сохранён" to listOf("Custom image • original saved", "自定义图片 • 原图已保存", "Eigenes Bild • Original gespeichert", "Image personnalisée • original conservé", "Imagen propia • original guardado"),
    "Локальная сеть • экспериментальный TLS-канал" to listOf("Local network • experimental TLS channel", "局域网 • 实验性 TLS 通道", "Lokales Netz • experimenteller TLS-Kanal", "Réseau local • canal TLS expérimental", "Red local • canal TLS experimental"),
    "Все версии • журнал изменений" to listOf("All versions • changelog", "所有版本 • 更新日志", "Alle Versionen • Änderungen", "Toutes les versions • modifications", "Todas las versiones • cambios"),
    "Должность и допуск видны всем. Статус SYSADMIN скрыт. Администраторы видят последнее подключение и IP остальных пользователей до 30 дней." to listOf("Role and clearance are public. SYSADMIN status is hidden. Admins see other users’ last connection and IP for up to 30 days.", "职位和权限公开。SYSADMIN 身份隐藏。管理员可在最多 30 天内查看其他用户的上次连接和 IP。", "Rolle und Freigabe sind öffentlich. SYSADMIN bleibt verborgen. Admins sehen letzte Verbindung und IP anderer Nutzer bis zu 30 Tage.", "Rôle et accès publics. Statut SYSADMIN masqué. Les admins voient la dernière connexion et l’IP des autres pendant 30 jours maximum.", "Cargo y acceso públicos. SYSADMIN oculto. Los administradores ven la última conexión e IP de otros usuarios hasta 30 días."),
    "Никнейм, аватар и описание доступны доверенным контактам. Пароль, коды и личные данные не передаются." to listOf("Trusted contacts see your nickname, avatar and bio. Passwords, codes and personal data are not shared.", "可信联系人可查看昵称、头像和简介。不会发送密码、代码和个人数据。", "Vertraute Kontakte sehen Name, Bild und Bio. Passwörter, Codes und persönliche Daten werden nicht gesendet.", "Vos contacts de confiance voient pseudo, avatar et bio. Mot de passe, codes et données personnelles restent privés.", "Los contactos de confianza ven apodo, avatar y descripción. No se envían contraseñas, códigos ni datos personales."),
    "Вы" to listOf("You", "你", "Du", "Vous", "Tú"),
    "Экран" to listOf("Screen", "屏幕", "Bildschirm", "Écran", "Pantalla"),
    "Ваш экран" to listOf("Your screen", "你的屏幕", "Dein Bildschirm", "Votre écran", "Tu pantalla"),
    "Демонстрировать экран" to listOf("Share screen", "共享屏幕", "Bildschirm teilen", "Partager l’écran", "Compartir pantalla"),
    "Остановить показ" to listOf("Stop sharing", "停止共享", "Freigabe beenden", "Arrêter le partage", "Dejar de compartir"),
    "Вы показываете экран" to listOf("Sharing your screen", "正在共享屏幕", "Bildschirm wird geteilt", "Partage en cours", "Compartiendo pantalla"),
    "Показ недоступен" to listOf("Sharing unavailable", "无法共享", "Freigabe nicht verfügbar", "Partage indisponible", "No se puede compartir"),
    "Соединено" to listOf("Connected", "已连接", "Verbunden", "Connecté", "Conectado"),
    "Восстанавливаем связь…" to listOf("Reconnecting…", "正在重新连接…", "Erneute Verbindung…", "Reconnexion…", "Reconectando…"),
    "Соединяем • прямой маршрут" to listOf("Connecting directly", "正在直连", "Direktverbindung…", "Connexion directe…", "Conexión directa…"),
    "Вызов…" to listOf("Calling…", "正在呼叫…", "Anruf…", "Appel…", "Llamando…"),
    "Видеозвонок" to listOf("Video call", "视频通话", "Videoanruf", "Appel vidéo", "Videollamada"),
    "Завершить" to listOf("End call", "结束通话", "Auflegen", "Raccrocher", "Colgar"),
    "Свернуть в меню" to listOf("Minimize", "最小化", "Minimieren", "Réduire", "Minimizar"),
    "Камера" to listOf("Camera", "摄像头", "Kamera", "Caméra", "Cámara"),
    "Микрофон" to listOf("Microphone", "麦克风", "Mikrofon", "Microphone", "Micrófono"),
    "Динамик" to listOf("Speaker", "扬声器", "Lautsprecher", "Haut-parleur", "Altavoz"),
    "Сменить" to listOf("Switch", "切换", "Wechseln", "Changer", "Cambiar"),
    "Масштаб" to listOf("Zoom", "缩放", "Zoom", "Zoom", "Zoom"),
    "Уровень" to listOf("Level", "等级", "Stufe", "Niveau", "Nivel"),
    "Максимальный уровень" to listOf("Maximum level", "最高等级", "Höchste Stufe", "Niveau maximal", "Nivel máximo"),
    "Как получить опыт ↓" to listOf("How to earn XP ↓", "如何获得经验 ↓", "XP verdienen ↓", "Gagner de l’expérience ↓", "Cómo ganar XP ↓"),
    "Скрыть правила ↑" to listOf("Hide rules ↑", "收起规则 ↑", "Regeln ausblenden ↑", "Masquer les règles ↑", "Ocultar reglas ↑"),
    "Совет О5" to listOf("O5 Council", "O5 议会", "O5-Rat", "Conseil O5", "Consejo O5"),
    "Класс-D" to listOf("Class D", "D 级", "Klasse D", "Classe D", "Clase D"),
    "Научный сотрудник" to listOf("Researcher", "研究员", "Forscher", "Chercheur", "Investigador"),
    "Старший исследователь" to listOf("Senior researcher", "高级研究员", "Leitender Forscher", "Chercheur principal", "Investigador sénior"),
    "Руководитель Зоны" to listOf("Site director", "站点主管", "Standortleiter", "Directeur du site", "Director de zona"),
    "SCP   //   ЗВАНИЕ   •   300 XP / ДЕНЬ" to listOf("SCP // RANK • 300 XP / DAY", "SCP // 职级 • 每天 300 XP", "SCP // RANG • 300 XP / TAG", "SCP // RANG • 300 XP / JOUR", "SCP // RANGO • 300 XP / DÍA"),
    "Файлы до" to listOf("Files up to", "文件上限", "Dateien bis", "Fichiers jusqu’à", "Archivos de hasta"),
    "без паузы" to listOf("no delay", "无间隔", "ohne Pause", "sans pause", "sin pausa"),
    "пауза" to listOf("delay", "间隔", "Pause", "pause", "pausa"),
    "Создание групп и каналов (серверный L4)" to listOf("Groups and channels (server L4)", "创建群组和频道（服务器 L4）", "Gruppen und Kanäle (Server L4)", "Groupes et canaux (serveur L4)", "Grupos y canales (servidor L4)"),
    "Входящий звонок" to listOf("Incoming call","来电","Eingehender Anruf","Appel entrant","Llamada entrante"),
    "Начать звонок?" to listOf("Start call?","发起通话？","Anrufen?","Appeler ?","¿Llamar?"),
    "Без камеры и микрофона" to listOf("No camera or microphone","无摄像头或麦克风","Ohne Kamera und Mikrofon","Sans caméra ni micro","Sin cámara ni micrófono"),
    "Голосовой звонок" to listOf("Voice call","语音通话","Sprachanruf","Appel vocal","Llamada de voz"),
    "Ответить" to listOf("Answer","接听","Annehmen","Répondre","Responder"),
    "Позвонить" to listOf("Call","呼叫","Anrufen","Appeler","Llamar"),
    "Подключиться" to listOf("Connect","连接","Verbinden","Se connecter","Conectar"),
    "Собеседник, Google и Cloudflare могут видеть ваш IP при прямом соединении WebRTC." to listOf("Your contact, Google and Cloudflare may see your IP during direct WebRTC connections.","直接 WebRTC 连接时，对方、Google 和 Cloudflare 可能看到你的 IP。","Bei direktem WebRTC können Kontakt, Google und Cloudflare deine IP sehen.","En WebRTC direct, votre contact, Google et Cloudflare peuvent voir votre IP.","En WebRTC directo, tu contacto, Google y Cloudflare pueden ver tu IP."),
    "При сворачивании камера и микрофон могут оставаться включёнными." to listOf("Camera and microphone may stay on when minimized.","最小化后摄像头和麦克风可能保持开启。","Kamera und Mikrofon können beim Minimieren aktiv bleiben.","La caméra et le micro peuvent rester actifs après réduction.","La cámara y el micrófono pueden seguir activos al minimizar."),
    "Соединение завершится при выходе из приложения." to listOf("Leaving the app ends the connection.","离开应用后将断开连接。","Beim Verlassen der App endet die Verbindung.","La connexion se termine en quittant l’application.","La conexión termina al salir de la aplicación."),
    "Разрешение" to listOf("Resolution","分辨率","Auflösung","Résolution","Resolución"),
    "Начать показ" to listOf("Start sharing","开始共享","Teilen","Partager","Compartir"),
    "Качество зависит от экрана, кодека и сети." to listOf("Quality depends on your display, codec and network.","实际质量取决于屏幕、编解码器和网络。","Die Qualität hängt von Bildschirm, Codec und Netzwerk ab.","La qualité dépend de l’écran, du codec et du réseau.","La calidad depende de la pantalla, el códec y la red."),
    "Показ можно начать после соединения." to listOf("Start sharing once connected.","连接后即可共享。","Teilen ist nach dem Verbindungsaufbau möglich.","Le partage sera disponible après la connexion.","Podrás compartir cuando se establezca la conexión."),
    "Обновите приложение на обоих устройствах." to listOf("Update the app on both devices.","请在双方设备上更新应用。","App auf beiden Geräten aktualisieren.","Mettez l’application à jour sur les deux appareils.","Actualiza la aplicación en ambos dispositivos."),
    "При сворачивании микрофон может оставаться включённым." to listOf("Your microphone may stay on in the background.","切换到后台后麦克风可能保持开启。","Das Mikrofon kann im Hintergrund aktiv bleiben.","Le micro peut rester actif en arrière-plan.","El micrófono puede seguir activo en segundo plano."),
    "На весь экран" to listOf("Full screen","全屏","Vollbild","Plein écran","Pantalla completa"),
    "Вернуться к звонку" to listOf("Back to call","返回通话","Zurück zum Anruf","Retour à l’appel","Volver a la llamada"),
    "Голосовая комната" to listOf("Voice room","语音房间","Sprachraum","Salon vocal","Sala de voz"),
    "Звук и статистика" to listOf("Audio and stats","音频和统计","Ton und Statistik","Audio et statistiques","Audio y estadísticas"),
    "Минимальная задержка" to listOf("Low latency","低延迟","Geringe Latenz","Faible latence","Baja latencia"),
    "Звук приложений и игр" to listOf("App and game audio","应用和游戏音频","App- und Spielton","Son des applis et jeux","Audio de aplicaciones y juegos"),
    "Звук устройства передаётся независимо от микрофона." to listOf("Device audio is shared even when the mic is muted.","麦克风静音时仍共享设备音频。","Geräteton wird auch bei stummem Mikrofon geteilt.","Le son reste partagé même si le micro est coupé.","El sonido se comparte aunque se silencie el micrófono."),
    "Применить" to listOf("Apply","应用","Anwenden","Appliquer","Aplicar"),
    "Потери" to listOf("Lost packets","丢包","Paketverlust","Paquets perdus","Paquetes perdidos"),
    "Телефон" to listOf("Earpiece","听筒","Hörer","Écouteur","Auricular")
)
