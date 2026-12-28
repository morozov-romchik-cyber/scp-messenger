package com.scp.messenger

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyProperties as KP
import android.security.keystore.KeyProtection
import java.io.*
import java.security.*
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.*
import okhttp3.tls.HeldCertificate

// The previous hardware-bound identity never leaves AndroidKeyStore.
// A portable identity is created once and imported under fresh, isolated aliases.
internal object OwnerKit {
    private val header="SCP-OWNER-1".toByteArray()
    private fun random(n:Int)=ByteArray(n).also{SecureRandom().nextBytes(it)}
    private fun cipher(password:String,salt:ByteArray,iv:ByteArray,mode:Int):Cipher{
        require(password.length in 16..256)
        val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
        val raw=try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
        return try{
            Cipher.getInstance("AES/GCM/NoPadding").apply{
                init(mode,SecretKeySpec(raw,"AES"),GCMParameterSpec(128,iv))
                updateAAD(header)
            }
        }finally{raw.fill(0)}
    }
    private fun make(password:String):ByteArray{
        val salt=random(32);val iv=random(12)
        val stream=ByteArrayOutputStream()
        DataOutputStream(stream).use{out->
            for(alg in listOf("EC","RSA")){
                val builder=HeldCertificate.Builder().commonName("SCP").duration(3650L,TimeUnit.DAYS)
                val cert=if(alg=="EC")builder.ecdsa256().build() else builder.rsa2048().build()
                for(bytes in listOf(cert.certificate.encoded,cert.keyPair.private.encoded)){
                    out.writeInt(bytes.size);out.write(bytes);bytes.fill(0)
                }
            }
        }
        val raw=stream.toByteArray()
        return try{header+salt+iv+cipher(password,salt,iv,Cipher.ENCRYPT_MODE).doFinal(raw)}finally{raw.fill(0)}
    }
    private fun decode(bytes:ByteArray,password:String):List<KeyStore.PrivateKeyEntry>{
        val input=DataInputStream(bytes.inputStream())
        fun take(n:Int)=ByteArray(n).also{input.readFully(it)}
        require(take(header.size).contentEquals(header))
        val plain=cipher(password,take(32),take(12),Cipher.DECRYPT_MODE).doFinal(take(input.available()))
        try{
            val data=DataInputStream(plain.inputStream())
            fun field():ByteArray{
                val n=data.readInt()
                require(n in 1..8192)
                return ByteArray(n).also{data.readFully(it)}
            }
            return listOf("EC","RSA").map{alg->
                val cert=CertificateFactory.getInstance("X.509").generateCertificate(field().inputStream()) as X509Certificate
                require(cert.publicKey.algorithm==alg)
                val buf=field()
                val key=try{KeyFactory.getInstance(alg).generatePrivate(PKCS8EncodedKeySpec(buf))}finally{buf.fill(0)}
                val test=random(32)
                val sig=Signature.getInstance(if(alg=="EC")"SHA256withECDSA" else "SHA256withRSA")
                sig.initSign(key);sig.update(test)
                val proof=sig.sign()
                sig.initVerify(cert);sig.update(test);check(sig.verify(proof))
                KeyStore.PrivateKeyEntry(key,arrayOf(cert))
            }.also{require(data.available()==0)}
        }finally{plain.fill(0)}
    }
    private fun read(ctx:Context,uri:Uri):ByteArray{
        val out=ByteArrayOutputStream()
        requireNotNull(ctx.contentResolver.openInputStream(uri)).use{input->
            val b=ByteArray(4096)
            while(true){
                val n=input.read(b)
                if(n<0)break
                require(n>0 && out.size()+n<=16384)
                out.write(b,0,n)
            }
        }
        return out.toByteArray()
    }
    fun fingerprint(ctx:Context,uri:Uri,password:String)=PeerIdentity.fingerprint(decode(read(ctx,uri),password).first().certificate.publicKey.encoded)
    fun save(ctx:Context,uri:Uri,password:String):String{
        val bytes=make(password)
        requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}
        val copy=read(ctx,uri)
        check(copy.contentEquals(bytes))
        return PeerIdentity.fingerprint(decode(copy,password).first().certificate.publicKey.encoded)
    }
    private fun names(id:String)=listOf("scp_peer_v1_"+id,"scp_relay_rsa_v1_"+id)
    private fun keystore()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    fun discard(id:String){
        val ks=keystore()
        names(id).forEach{ks.deleteEntry(it)}
    }
    fun install(ctx:Context,uri:Uri,password:String):String{
        val keys=decode(read(ctx,uri),password)
        val id=UUID.randomUUID().toString()
        val ks=keystore()
        val aliases=names(id)
        check(aliases.none{ks.containsAlias(it)})
        try{
            ks.setEntry(aliases[0],keys[0],KeyProtection.Builder(KP.PURPOSE_SIGN or KP.PURPOSE_VERIFY)
                .setDigests(KP.DIGEST_SHA256).build())
            ks.setEntry(aliases[1],keys[1],KeyProtection.Builder(KP.PURPOSE_DECRYPT)
                .setEncryptionPaddings(KP.ENCRYPTION_PADDING_RSA_OAEP)
                .setDigests(KP.DIGEST_SHA256,KP.DIGEST_SHA1).build())
            val identity=PeerIdentity(id)
            check(identity.fingerprint==PeerIdentity.fingerprint(keys[0].certificate.publicKey.encoded))
            val registry=DirectoryClient()
            val old=registry.lookup("admin")?.fingerprint
            val name=registry.register("admin",identity).username
            check(personnel(id,null,"inspect").optBoolean("owner"))
            if(name!="admin"){
                check(personnel(id,null,"bindadmin:"+(old?:"none")).optBoolean("ok"))
            }
            check(registry.lookup("admin")?.fingerprint==identity.fingerprint)
            return id
        }catch(e:Exception){runCatching{discard(id)};throw e}
    }
}
