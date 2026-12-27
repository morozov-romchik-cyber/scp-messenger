package com.scp.messenger

import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.*
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

private val magic249="SCP-V249".toByteArray()
private const val limit249=4194304
private fun random249(n:Int)=ByteArray(n).also{SecureRandom().nextBytes(it)}
private class Box249(val key:SecretKey,val salt:ByteArray,val folders:JSONObject){
    fun store(file:AtomicFile){
        val plain=folders.toString().toByteArray()
        require(plain.size<=limit249)
        val iv=random249(12)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key,GCMParameterSpec(128,iv))
        cipher.updateAAD(magic249)
        val data=magic249+salt+iv+cipher.doFinal(plain)
        val out=file.startWrite()
        try{
            out.write(data)
            file.finishWrite(out)
        }catch(e:Exception){file.failWrite(out);throw e}
    }
}
private fun open249(password:String,data:ByteArray?):Box249{
    if(data!=null)require(data.size in 70..(limit249+68)&&data.copyOfRange(0,8).contentEquals(magic249))
    val salt=data?.copyOfRange(8,40)?:random249(32)
    val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
    val key=try{SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,"AES")}finally{spec.clearPassword()}
    if(data==null)return Box249(key,salt,JSONObject())
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,data.copyOfRange(40,52)))
    cipher.updateAAD(magic249)
    val folders=JSONObject(String(cipher.doFinal(data,52,data.size-52),Charsets.UTF_8))
    for(f in folders.keys()){
        val folder=folders.getJSONObject(f)
        folder.getBoolean("hidden")
        val notes=folder.getJSONObject("notes")
        for(n in notes.keys())notes.getString(n)
    }
    return Box249(key,salt,folders)
}
private fun InputStream.read249():ByteArray{
    val out=ByteArrayOutputStream()
    val b=ByteArray(8192)
    while(true){
        val n=read(b)
        if(n<0)break
        require(n>0&&out.size()+n<=limit249+68)
        out.write(b,0,n)
    }
    return out.toByteArray()
}

@Composable internal fun Vault249(uid:String){
    val ctx=LocalContext.current
    val file=remember(uid){AtomicFile(File(ctx.noBackupFilesDir,"vault-"+java.util.UUID.nameUUIDFromBytes(uid.toByteArray())))}
    var exists by remember{mutableStateOf(file.baseFile.exists()||File(file.baseFile.path+".bak").exists())}
    var box by remember{mutableStateOf<Box249?>(null)}
    var password by remember{mutableStateOf("")}
    var repeatPass by remember{mutableStateOf("")}
    var folder by remember{mutableStateOf("")}
    var title by remember{mutableStateOf("")}
    var body by remember{mutableStateOf("")}
    var newFolder by remember{mutableStateOf("")}
    var hidden by remember{mutableStateOf(false)}
    var reveal by remember{mutableStateOf(false)}
    var editing by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf<ByteArray?>(null)}
    var busy by remember{mutableStateOf(false)}
    var generation by remember{mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    fun clearNote(){title="";body="";editing=false}
    fun lock(){
        generation++
        box=null;password="";repeatPass="";newFolder="";folder="";clearNote()
        hidden=false;reveal=false;message="";pending=null
    }
    val owner=ctx as? LifecycleOwner
    val view=LocalView.current
    DisposableEffect(view,owner){
        val window=(view.parent as? DialogWindowProvider)?.window
        val flag=android.view.WindowManager.LayoutParams.FLAG_SECURE
        val previous=((window?.attributes?.flags?:0) and flag)!=0
        window?.addFlags(flag)
        val observer=LifecycleEventObserver{_,e->if(e==Lifecycle.Event.ON_STOP)lock()}
        owner?.lifecycle?.addObserver(observer)
        onDispose{owner?.lifecycle?.removeObserver(observer);if(!previous)window?.clearFlags(flag)}
    }
    fun work(action:suspend ()->Unit){
        if(busy)return
        busy=true;message=""
        scope.launch{
            try{action()}catch(e:Exception){message="Проверьте пароль, файл и свободное место. Лимит хранилища — 4 МиБ."}
            finally{busy=false;exists=file.baseFile.exists()||File(file.baseFile.path+".bak").exists()}
        }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null)work{
            withContext(Dispatchers.IO){
                val data=file.readFully()
                requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{it.write(data)}
            }
            message="Зашифрованная копия сохранена"
        }
    }
    val restore=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)work{
            pending=withContext(Dispatchers.IO){requireNotNull(ctx.contentResolver.openInputStream(uri)).use{it.read249()}}
            password="";repeatPass=""
        }
    }
    Text("SCP   /   VAULT",fontSize=22.sp)
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(message.isNotEmpty())Text(message)
    val current=box
    if(current==null){
        val backup=pending
        val creating=!exists&&backup==null
        Text(if(backup!=null)"Введите пароль копии. При восстановлении существующие заметки сохранятся." else if(exists)"Заметки и названия папок зашифрованы на устройстве." else "Задайте отдельный пароль от 12 символов. Без него восстановление невозможно.")
        @Composable fun field(label:String,v:String,set:(String)->Unit){
            OutlinedTextField(v,{set(it.take(256))},singleLine=true,enabled=!busy,label={Text(label)},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        }
        field("Пароль хранилища",password){password=it}
        if(creating)field("Повторите пароль",repeatPass){repeatPass=it}
        Button(enabled=!busy&&password.length>=12&&password.isNotBlank()&&(!creating||password==repeatPass),onClick={
            val pass=password
            password="";repeatPass=""
            val version=generation
            val existing=exists
            work{
                val opened=withContext(Dispatchers.IO){
                    synchronized(Box249::class.java){
                        val local=if(existing)open249(pass,file.readFully()) else null
                        val result=if(backup==null)local?:open249(pass,null) else{
                            val imported=open249(pass,backup)
                            if(local==null)imported else{
                                for(f in imported.folders.keys()){
                                    var name=f
                                    var count=1
                                    while(local.folders.has(name))name=f+" ("+(count++)+")"
                                    local.folders.put(name,imported.folders.getJSONObject(f))
                                }
                                local
                            }
                        }
                        if(!existing)require(!file.baseFile.exists()&&!File(file.baseFile.path+".bak").exists())
                        if(!existing||backup!=null)result.store(file)
                        result
                    }
                }
                if(version==generation){box=opened;pending=null}
            }
        }){Text(if(backup!=null)"Восстановить" else if(creating)"Создать хранилище" else "Открыть")}
        if(backup==null){
            OutlinedButton(enabled=!busy,onClick={restore.launch(arrayOf("*/*"))}){Text(tr("Восстановить из копии"))}
            if(exists)Text(tr("Для объединения папок пароль копии должен совпадать с текущим."))
        }else TextButton(enabled=!busy,onClick={pending=null;password=""}){Text(tr("Отмена"))}
        return
    }
    fun save(change:(JSONObject)->Unit){
        val version=generation
        work{
            val next=JSONObject(current.folders.toString())
            change(next)
            val updated=Box249(current.key,current.salt,next)
            withContext(Dispatchers.IO){synchronized(Box249::class.java){updated.store(file)}}
            if(version==generation){box=updated;clearNote();newFolder="";hidden=false;message="Сохранено"}
        }
    }
    Text(tr("При сворачивании Vault закрывается. Сохраните изменения перед выходом."))
    Button(onClick={lock()}){Text(tr("Закрыть хранилище"))}
    if(folder.isEmpty()){
        OutlinedButton(enabled=!busy,onClick={export.launch("SCP-Vault.scpv")}){Text(tr("Создать зашифрованную копию"))}
        TextButton(onClick={reveal=!reveal}){Text(if(reveal)"Спрятать скрытые папки" else "Показать скрытые папки")}
        for(f in current.folders.keys()){
            val item=current.folders.getJSONObject(f)
            val secret=item.getBoolean("hidden")
            if(reveal||!secret)OutlinedButton(enabled=!busy,onClick={folder=f;message=""}){Text((if(secret)"◈ " else "▤ ")+f+" · "+item.getJSONObject("notes").length())}
        }
        OutlinedTextField(newFolder,{newFolder=it.take(60)},enabled=!busy,singleLine=true,label={Text(tr("Новая папка"))})
        Row{Checkbox(hidden,{hidden=it},enabled=!busy);Text(tr("Скрытая папка"))}
        Button(enabled=!busy&&newFolder.isNotBlank()&&!current.folders.has(newFolder.trim()),onClick={
            save{it.put(newFolder.trim(),JSONObject().put("hidden",hidden).put("notes",JSONObject()))}
        }){Text(tr("Создать папку"))}
    }else{
        val item=current.folders.getJSONObject(folder)
        val notes=item.getJSONObject("notes")
        TextButton(enabled=!busy,onClick={folder="";clearNote()}){Text("← Папки   /   "+folder)}
        val secret=item.getBoolean("hidden")
        TextButton(enabled=!busy,onClick={save{it.getJSONObject(folder).put("hidden",!secret)}}){Text(if(secret)"Сделать видимой" else "Скрыть папку")}
        for(n in notes.keys())OutlinedButton(enabled=!busy,onClick={title=n;body=notes.getString(n);editing=true}){Text(n)}
        TextButton(enabled=!busy,onClick={clearNote()}){Text(tr("+ Новая заметка"))}
        OutlinedTextField(title,{title=it.take(100)},enabled=!editing&&!busy,label={Text(tr("Название"))},singleLine=true)
        OutlinedTextField(body,{body=it.take(100000)},enabled=!busy,label={Text(tr("Текст заметки"))},minLines=4,maxLines=12,modifier=Modifier.fillMaxWidth())
        Button(enabled=!busy&&title.isNotBlank()&&body.isNotBlank()&&(editing||!notes.has(title.trim())),onClick={
            save{it.getJSONObject(folder).getJSONObject("notes").put(title.trim(),body)}
        }){Text(tr("Сохранить заметку"))}
    }
}
