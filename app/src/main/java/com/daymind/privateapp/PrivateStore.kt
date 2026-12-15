package com.daymind.privateapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object TaskJson {
    fun encode(t: Task) = JSONObject().put("id",t.id).put("title",t.title).put("duration",t.duration)
        .put("start",t.start ?: JSONObject.NULL).put("fixed",t.fixed).put("priority",t.priority).put("done",t.done)
    fun decode(o: JSONObject): Task = Task(o.getString("id"),o.getString("title"),o.getInt("duration"),
        if(o.isNull("start")) null else o.getInt("start"),o.getBoolean("fixed"),o.getInt("priority"),o.getBoolean("done")).also(Planner::validate)
    fun array(tasks: List<Task>) = JSONArray().also { a -> tasks.forEach { a.put(encode(it)) } }
}

// App-private, AES-GCM encrypted records. No cloud or external storage.
class PrivateStore(context: Context) {
    private val dir = File(context.noBackupFilesDir,"planner").apply { mkdirs() }
    private val alias="daymind.local.aes.v1"
    @Synchronized private fun key(): SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    private fun file(name:String)=AtomicFile(File(dir,name))
    @Synchronized private fun write(name:String,text:String) {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key()); cipher.updateAAD(name.toByteArray())
        val bytes=cipher.iv+cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val f=file(name); val out=f.startWrite()
        try { out.write(bytes); f.finishWrite(out) } catch(e: Exception) { f.failWrite(out); throw e }
    }
    @Synchronized private fun read(name:String):String? {
        val bytes=try { file(name).readFully() } catch(e: java.io.FileNotFoundException) { return null }
        require(bytes.size>=28) { "Invalid encrypted record" }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12))); cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(bytes.copyOfRange(12,bytes.size)).toString(Charsets.UTF_8)
    }
    fun load(date:LocalDate):List<Task> = read("$date.enc")?.let { s -> JSONArray(s).let { a -> List(a.length()) { TaskJson.decode(a.getJSONObject(it)) } } } ?: emptyList()
    fun save(date:LocalDate,tasks:List<Task>) { tasks.forEach(Planner::validate); write("$date.enc",TaskJson.array(tasks).toString()) }
    fun prefs():Preferences = read("prefs.enc")?.let { JSONObject(it).let { o -> Preferences(o.getInt("wake"),o.getInt("sleep")) } } ?: Preferences()
    fun savePrefs(p:Preferences) { Planner.arrange(emptyList(),p); write("prefs.enc",JSONObject().put("wake",p.wake).put("sleep",p.sleep).toString()) }
}
