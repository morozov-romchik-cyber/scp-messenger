package com.scp.messenger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import java.io.*
import java.util.UUID
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*
import org.json.JSONObject

private class Archive(password:String, salt:ByteArray) {
    private val key=SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(password.toCharArray(),salt,600000,256)).encoded,"AES")
    fun transform(mode:Int,index:Int,data:ByteArray):ByteArray {
        val nonce=java.nio.ByteBuffer.allocate(12).putLong(0).putInt(index).array()
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode,key,GCMParameterSpec(128,nonce))
            updateAAD("SCP-TEXT-1".toByteArray())
            doFinal(data)
        }
    }
}

private fun LocalStore.backup(out:DataOutputStream,password:String,uid:String,ctx:android.content.Context):Int {
    out.writeUTF("SCP-TEXT-1")
    val salt=ByteArray(32).also { SecureRandom().nextBytes(it) }
    out.write(salt)
    val archive=Archive(password,salt)
    var count=0
    fun frame(bytes:ByteArray) {
        require(bytes.size<=524288)
        val data=archive.transform(Cipher.ENCRYPT_MODE,count,bytes)
        out.writeInt(data.size)
        out.write(data)
    }
    val owner=PeerIdentity(uid).fingerprint
    val names=rooms().associate { it.id to it.title }
    var cursor=0L
    while(true) {
        val page=archivePage(cursor)
        if(page.isEmpty())break
        for((row,m) in page) {
            cursor=row
            val lockKey=(if(m.kind=="group")"g-" else "d-")+m.peer
            if(pinSet(ctx,uid,lockKey))continue
            require(count<500000)
            val group=if(m.kind=="group") JSONObject(m.body) else null
            val chat=names[m.peer] ?: if(m.peer=="local-favorites") "Избранное" else m.peer.take(12)
            val author=if(m.outgoing)"Я" else group?.getString("sender")?.take(12) ?: "Собеседник"
            val body=group?.getString("text") ?: m.body
            frame(JSONObject().put("owner259",owner).put("mine259",m.outgoing).put("direct259",m.kind=="text").put("body259",if(m.kind=="text")m.body else "").put("time",m.createdAt).put("key",m.peer+"/"+m.id)
                .put("text",if(m.peer=="local-favorites")body else "[$chat • $author]\n$body").toString().toByteArray())
            count++
        }
    }
    frame(ByteArray(0))
    return count
}

private fun LocalStore.restore(input:DataInputStream,password:String,uid:String,ctx:android.content.Context,originalChats:Boolean):Int {
    val owner=PeerIdentity(uid).fingerprint
    val contacts=TrustedPeers(ctx,uid).list().map{it.id}.toSet()
    require(input.readUTF()=="SCP-TEXT-1")
    val archive=Archive(password,ByteArray(32).also { input.readFully(it) })
    val db=writableDatabase
    db.beginTransaction()
    try {
        var added=0
        for(index in 0..500000) {
            val length=input.readInt()
            require(length in 16..524304)
            val bytes=archive.transform(Cipher.DECRYPT_MODE,index,ByteArray(length).also { input.readFully(it) })
            if(bytes.isEmpty()) {
                require(input.read()==-1)
                db.setTransactionSuccessful()
                return added
            }
            val item=JSONObject(String(bytes,Charsets.UTF_8))
            val original=item.getString("key")
            val peer=original.substringBefore("/")
            if(originalChats && peer in contacts && item.optString("owner259")==owner && item.optBoolean("direct259")){
                val mid=UUID.fromString(original.substringAfter("/")).toString()
                val raw=item.getString("body259")
                if(insert(LocalMessage(mid,peer,"[Из копии] "+raw,item.getBoolean("mine259"),item.getLong("time"),"saved",forwarded=true)))added++
                continue
            }
            val id=if(original.startsWith("local-favorites/")) UUID.fromString(original.substringAfter('/'))
                else UUID.nameUUIDFromBytes(("scp-archive/"+original).toByteArray())
            if(insert(LocalMessage(id.toString(),"local-favorites",item.getString("text"),true,item.getLong("time"),"saved")))added++
        }
        error("Слишком много записей")
    } finally { db.endTransaction() }
}

@Composable
internal fun BackupPanel(uid:String,recovery:Boolean=false) {
    val app=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var password by remember(uid){ mutableStateOf("") }
    var busy by remember(uid){ mutableStateOf(false) }
    var status by remember(uid){ mutableStateOf("") }
    var opened by remember(uid){ mutableStateOf(recovery) }
    var originalChats by remember(uid){mutableStateOf(false)}
    fun runArchive(uri:android.net.Uri?,export:Boolean) {
        val session=RelaySession.current()?.takeIf { it.uid==uid }
        if(uri==null || busy)return
        if(session==null || password.length<12) { status="Откройте сеанс и повторите выбор файла";return }
        val secret=password
        password=""
        busy=true
        status="Обработка…"
        scope.launch {
            try {
                val count=withContext(Dispatchers.IO) {
                    LocalStore(app,session.dbKey).use { db ->
                        val resolver=app.contentResolver
                        if(export) DataOutputStream(checkNotNull(resolver.openOutputStream(uri,"wt")).buffered()).use { db.backup(it,secret,uid,app) }
                        else DataInputStream(checkNotNull(resolver.openInputStream(uri)).buffered()).use { db.restore(it,secret,uid,app,originalChats) }
                    }
                }
                status=if(export)"Сохранено сообщений — $count" else "Восстановлено записей — $count"
            } catch(e:Exception) { status=if(export)"Не удалось записать копию" else "Проверьте пароль и целостность файла" }
            finally { busy=false }
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { runArchive(it,true) }
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { runArchive(it,false) }
    TextButton(enabled=!busy,onClick={opened=!opened;password=""}) { Text(tr("Резервная копия переписки")) }
    if(opened) {
        Text("Тексты личных и групповых чатов и избранное. Чаты с PIN, вложения и ключи аккаунта не входят в новую копию. По умолчанию записи попадут в Избранное. Для новых копий на исходном устройстве можно вернуть личные сообщения известных контактов в чаты с пометкой «Из копии».")
        TextButton(enabled=!busy,onClick={originalChats=!originalChats}){Text(if(originalChats)"✓ Вернуть личные сообщения в чаты" else "○ Вернуть личные сообщения в чаты")}
        OutlinedTextField(password,{password=it},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),label={Text(tr("Пароль от 12 символов"))})
        if(!recovery)TextButton(enabled=!busy && password.length>=12,onClick={save.launch("SCP-history.scp")}) { Text(tr("Сохранить копию")) }
        TextButton(enabled=!busy && password.length>=12,onClick={open.launch(arrayOf("*/*"))}) { Text(tr("Восстановить")) }
        Text(status)
    }
}
