package com.daymind.privateapp

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

class Models(private val context: Context) {
    private val dir=File(context.noBackupFilesDir,"models").apply { mkdirs() }
    val gemma get()=File(dir,"gemma3-1b-it-int4.litertlm")
    val whisper get()=File(dir,"ggml-base-q8_0.bin")
    fun import(uri:Uri, destination:File) {
        val tmp=File(dir,destination.name+".partial")
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Cannot open model file" }
                tmp.outputStream().use { out -> input.copyTo(out) }
            }
            require(tmp.length() > if(destination==whisper) 50_000_000L else 300_000_000L) { "Model appears incomplete or incorrect" }
            // Same filesystem, atomic replace; previous model survives failed imports.
            android.system.Os.rename(tmp.path,destination.path)
        } finally { tmp.delete() }
    }
}
object WhisperNative {
    init { System.loadLibrary("daymind_whisper") }
    private external fun transcribeNative(path:String, samples:ShortArray, language:String):ByteArray
    fun transcribe(file:File, samples:ShortArray, language:String):String =
        transcribeNative(file.path,samples,language).toString(Charsets.UTF_8).trim()
}
class Recorder {
    private val stop=AtomicBoolean(false)
    fun requestStop() { stop.set(true) }
    @android.annotation.SuppressLint("MissingPermission")
    fun capture():ShortArray {
        val rate=16000; val cap=rate*120
        val min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        require(min>0) { "Microphone format unavailable" }
        val mic=AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(min,8192))
        val all=ShortArray(cap); var count=0
        try {
            check(mic.state==AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
            mic.startRecording()
            check(mic.recordingState==AudioRecord.RECORDSTATE_RECORDING) { "Could not start microphone" }
            while(!stop.get() && count<cap) {
                val n=mic.read(all,count,minOf(2048,cap-count))
                if(n<0) error("Microphone read failed")
                count+=n
            }
            return all.copyOf(count)
        } finally { runCatching { mic.stop() }; mic.release(); all.fill(0) }
    }
}
class GemmaPlanner(private val models:Models) {
    fun propose(text:String,date:LocalDate,existing:List<Task>,prefs:Preferences):Plan {
        require(models.gemma.isFile) { "Import Gemma in Settings first" }
        require(text.isNotBlank() && text.length<=1800) { "Enter 1–1800 characters" }
        val prompt="""You are DayMind, a private task editor. Understand English, Hindi and Marathi. The user selected $date (local today ${LocalDate.now()}). Only plan for that selected date. Existing tasks: ${TaskJson.array(existing)}.
            |Planning window: ${Planner.time(prefs.wake)} to ${Planner.time(prefs.sleep)}.
            |Return only one JSON object: {"tasks":[{"id":"existing ID or new","title":"task","duration":30,"start":null,"fixed":false,"priority":2}],"notes":[]}
            |duration is minutes; start is minutes since midnight or null. 09:00=540, 15:00=900, 18:00=1080. priority 3 high, 2 normal, 1 low. Preserve all existing tasks and IDs unless the user explicitly requests removal or changes. Never change completed tasks. For explicit fixed times use fixed=true; flexible tasks use fixed=false. Do not invent commitments. If duration is unknown, estimate and mention it in notes. If time/date unclear, mention it in notes. Never claim a task has been saved. Return the entire proposed day, not just new tasks. If request concerns a different date, return existing tasks and explain in notes. User text follows:
            |$text""".trimMargin()
        val engine=Engine(EngineConfig(modelPath=models.gemma.path,backend=Backend.CPU(threadCount=4),maxNumTokens=4096,cacheDir=":nocache"))
        try {
            engine.initialize()
            val conversation=engine.createConversation(ConversationConfig(samplerConfig=SamplerConfig(topK=10,topP=0.9,temperature=0.1)))
            val raw=try { conversation.sendMessage(prompt).toString() } finally { conversation.close() }
            return parse(raw,existing,prefs)
        } finally { engine.close() }
    }
    private fun parse(raw:String,existing:List<Task>,prefs:Preferences):Plan {
        val first=raw.indexOf('{'); val last=raw.lastIndexOf('}')
        require(first>=0 && last>first) { "Gemma did not return a valid plan. Try a shorter request." }
        val json=JSONObject(raw.substring(first,last+1)); val arr=json.getJSONArray("tasks")
        require(arr.length()<=40) { "Too many tasks" }
        val old=existing.associateBy { it.id }; val proposed=mutableListOf<Task>(); val seen=mutableSetOf<String>()
        for(i in 0 until arr.length()) {
            val o=arr.getJSONObject(i); val id=o.optString("id"); val original=old[id]
            if(original!=null) require(seen.add(id)) { "Duplicate existing task" }
            if(original?.done==true) { proposed+=original; continue }
            // Do not let the model invent or mark completion state.
            val start=if(o.isNull("start")) null else o.getInt("start")
            val t=Task(title=o.getString("title").trim(),duration=o.getInt("duration"),start=start,fixed=o.getBoolean("fixed"),priority=o.getInt("priority"))
            proposed+=if(original!=null) t.copy(id=original.id) else t
        }
        proposed+=existing.filter { it.done && it.id !in seen }
        val arranged=Planner.arrange(proposed,prefs)
        val notes=json.optJSONArray("notes"); val warnings=mutableListOf<String>()
        if(notes!=null) for(i in 0 until minOf(notes.length(),10)) warnings+=notes.optString(i).take(250)
        val removed=existing.filter { t -> arranged.tasks.none { it.id==t.id } }
        if(removed.isNotEmpty()) warnings+="Proposed removals: "+removed.joinToString { it.title }
        return arranged.copy(warnings=arranged.warnings+warnings)
    }
}
