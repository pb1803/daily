package com.daymind.privateapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private var recorder:Recorder?=null
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val store=PrivateStore(this); val models=Models(this)
        setContent { DayMind(store,models) }
    }
    override fun onStop() { recorder?.requestStop(); super.onStop() }

    @Composable private fun DayMind(store:PrivateStore,models:Models) {
        var dark by remember { mutableStateOf(false) }
        var tab by remember { mutableStateOf("Today") }
        var date by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
        var tasks by remember { mutableStateOf(emptyList<Task>()) }
        var prefs by remember { mutableStateOf(Preferences()) }
        var loaded by remember { mutableStateOf(false) }
        var text by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var recording by remember { mutableStateOf(false) }
        var proposal by remember { mutableStateOf<Plan?>(null) }
        var editing by remember { mutableStateOf<Task?>(null) }
        var showEditor by remember { mutableStateOf(false) }
        var confirmDelete by remember { mutableStateOf<Task?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var language by remember { mutableStateOf("auto") }
        val scope=rememberCoroutineScope()
        fun runJob(label:String,work:suspend ()->Unit) {
            if(busy) return
            busy=true; status=label
            scope.launch {
                try { work() } catch(e:Exception) { status="Error: ${e.message ?: "Operation failed"}" }
                catch(e:LinkageError) { status="Native runtime unavailable: ${e.message}" }
                finally { busy=false; recording=false }
            }
        }
        LaunchedEffect(date) {
            loaded=false; proposal=null
            try { val result=withContext(Dispatchers.IO) { store.load(date) to store.prefs() }; tasks=result.first; prefs=result.second; loaded=true }
            catch(e:Exception) { status="Unable to read local storage. Changes disabled: ${e.message}" }
        }
        fun save(next:List<Task>) {
            if(!loaded) return
            val target=date
            runJob("Saving locally…") {
                withContext(Dispatchers.IO) { store.save(target,next) }
                tasks=next; proposal=null; status="Saved on this device."
            }
        }
        fun record() {
            if(!models.whisper.isFile) { status="Import Whisper in Settings first."; return }
            val r=Recorder(); recorder=r; recording=true
            runJob("Recording locally (max 2 minutes)…") {
                val audio=try { withContext(Dispatchers.IO) { r.capture() } } finally { recorder=null; recording=false }
                status="Transcribing on device…"
                try {
                    val transcript=withContext(Dispatchers.IO) { WhisperNative.transcribe(models.whisper,audio,language) }
                    if(transcript.isBlank()) status="No speech recognized." else { text= listOf(text,transcript).filter { it.isNotBlank() }.joinToString("\n"); status="Review the transcript, then generate a plan." }
                } finally { audio.fill(0) }
            }
        }
        val micPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if(granted) record() else status="Microphone permission denied. Typing still works." }
        val gemmaImport=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) runJob("Importing Gemma…") { withContext(Dispatchers.IO) { models.import(uri,models.gemma) }; revision++; status="Gemma imported. Runtime not yet tested." } }
        val whisperImport=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) runJob("Importing Whisper…") { withContext(Dispatchers.IO) { models.import(uri,models.whisper) }; revision++; status="Whisper imported. Runtime not yet tested." } }
        val scheme=if(dark) darkColorScheme(primary=Color(0xFF9ED6B5)) else lightColorScheme(primary=Color(0xFF216C51),secondary=Color(0xFF365D89),background=Color(0xFFFAF9F5),surface=Color(0xFFFAF9F5),surfaceVariant=Color(0xFFE7EEE6))
        MaterialTheme(colorScheme=scheme) {
            Scaffold(bottomBar={ NavigationBar { listOf("Today","Assistant","Settings").forEach { t -> NavigationBarItem(selected=tab==t,onClick={ tab=t },enabled=!busy,icon={Text(when(t){"Today"->"◷";"Assistant"->"✦";else->"⚙"})},label={Text(t)}) } } }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=20.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.height(8.dp)); Text("DayMind.",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
                    Text("PRIVATE  •  ON DEVICE",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
                    if(tab!="Settings") {
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick={date=LocalDate.now()},enabled=!busy) { Text("Today") }
                            OutlinedButton(onClick={date=LocalDate.now().plusDays(1)},enabled=!busy) { Text("Tomorrow") }
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick={date=date.minusDays(1)},enabled=!busy) { Text("‹") }
                            Text(date.toString(),modifier=Modifier.weight(1f).padding(top=12.dp))
                            TextButton(onClick={date=date.plusDays(1)},enabled=!busy) { Text("›") }
                        }
                    }
                    if(status.isNotBlank()) Text(status,style=MaterialTheme.typography.bodySmall)
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    when(tab) {
                        "Today" -> {
                            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text("Your day, simplified.",style=MaterialTheme.typography.titleLarge); Text("${tasks.count{it.done}} of ${tasks.size} completed"); LinearProgressIndicator(progress={if(tasks.isEmpty()) 0f else tasks.count{it.done}.toFloat()/tasks.size},modifier=Modifier.fillMaxWidth().padding(top=8.dp)) } }
                            Button(onClick={editing=null; showEditor=true},enabled=loaded&&!busy,modifier=Modifier.fillMaxWidth()) { Text("+ Add task") }
                            if(tasks.isEmpty()) Text("No tasks yet. Add one or ask your assistant.")
                            tasks.sortedBy{it.start?:Int.MAX_VALUE}.forEach { task ->
                                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                                    Row { Checkbox(checked=task.done,onCheckedChange={v->save(tasks.map{if(it.id==task.id) it.copy(done=v) else it})},enabled=loaded&&!busy); Column(Modifier.weight(1f)) { Text(task.title,fontWeight=FontWeight.SemiBold); Text("${Planner.time(task.start)} • ${task.duration} min${if(task.fixed) " • Fixed" else ""}",style=MaterialTheme.typography.bodySmall) } }
                                    Row { TextButton(onClick={editing=task; showEditor=true},enabled=loaded&&!busy) { Text("Edit") }; TextButton(onClick={confirmDelete=task},enabled=loaded&&!busy) { Text("Delete") } }
                                } }
                            }
                        }
                        "Assistant" -> {
                            Text("Talk naturally",style=MaterialTheme.typography.titleLarge); Text("Dictate your plans in English, Hindi or Marathi. Review the transcript before generating.")
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("auto","en","hi","mr").forEach { l -> FilterChip(selected=language==l,onClick={language=l},enabled=!busy,label={Text(l)}) } }
                            Button(onClick={if(recording) recorder?.requestStop() else if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) record() else micPermission.launch(Manifest.permission.RECORD_AUDIO)},enabled=!busy||recording,modifier=Modifier.fillMaxWidth()) { Text(if(recording) "Stop recording" else "Record voice") }
                            OutlinedTextField(value=text,onValueChange={text=it.take(1800);proposal=null},label={Text("Your thoughts")},minLines=4,enabled=!busy,modifier=Modifier.fillMaxWidth())
                            Button(onClick={val input=text; val d=date; val old=tasks; val p=prefs; proposal=null; runJob("Gemma is generating a plan locally…") { proposal=withContext(Dispatchers.IO) { GemmaPlanner(models).propose(input,d,old,p) }; status="Review the proposed day before saving." }},enabled=loaded&&!busy&&text.isNotBlank(),modifier=Modifier.fillMaxWidth()) { Text("Generate plan") }
                            proposal?.let { plan ->
                                Text("Proposed replacement for $date",style=MaterialTheme.typography.titleLarge)
                                plan.warnings.forEach { Text(it,color=MaterialTheme.colorScheme.error) }
                                plan.tasks.forEach { t -> Text("${Planner.time(t.start)}  •  ${t.title} (${t.duration} min)${if(t.done) " ✓" else ""}") }
                                Button(onClick={save(plan.tasks)},enabled=!busy&&loaded,modifier=Modifier.fillMaxWidth()) { Text("Approve & save entire day") }
                                TextButton(onClick={proposal=null},enabled=!busy) { Text("Discard proposal") }
                            }
                        }
                        else -> {
                            Text("Local models",style=MaterialTheme.typography.titleLarge)
                            key(revision) { Text("Gemma 3 1B: ${if(models.gemma.isFile) "Imported" else "Not imported"}"); Text("Whisper Base Q8: ${if(models.whisper.isFile) "Imported" else "Not imported"}") }
                            OutlinedButton(onClick={gemmaImport.launch(arrayOf("*/*"))},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("Import Gemma .litertlm") }
                            OutlinedButton(onClick={whisperImport.launch(arrayOf("*/*"))},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("Import Whisper .bin") }
                            Text("Models are copied into private app storage. Download them outside DayMind.")
                            var wake by remember(prefs) { mutableStateOf(Planner.time(prefs.wake)) }; var sleep by remember(prefs) { mutableStateOf(Planner.time(prefs.sleep)) }
                            OutlinedTextField(value=wake,onValueChange={wake=it},label={Text("Wake time (HH:mm)")},enabled=!busy)
                            OutlinedTextField(value=sleep,onValueChange={sleep=it},label={Text("Bedtime (HH:mm)")},enabled=!busy)
                            Button(onClick={runJob("Saving preferences…") { val p=Preferences(Planner.parseTime(wake),Planner.parseTime(sleep)); withContext(Dispatchers.IO){store.savePrefs(p)};prefs=p;status="Preferences saved locally." }},enabled=!busy&&loaded) { Text("Save preferences") }
                            Row { Text("Dark mode",Modifier.weight(1f)); Switch(checked=dark,onCheckedChange={dark=it}) }
                            Text("Privacy",style=MaterialTheme.typography.titleLarge); Text("No internet permission. No analytics. Encrypted task storage. Audio held in memory only. Android backups disabled. Screenshots blocked.")
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            if(showEditor) {
                TaskEditor(editing,onDismiss={showEditor=false},onSave={t->
                    val next=tasks.filterNot{it.id==t.id}+t
                    val result=Planner.arrange(next,prefs)
                    proposal=result; showEditor=false; tab="Assistant";status="Review the plan before saving."
                })
            }
            confirmDelete?.let { t -> AlertDialog(onDismissRequest={confirmDelete=null},title={Text("Delete task?")},text={Text(t.title)},confirmButton={TextButton(onClick={confirmDelete=null;save(tasks.filterNot{it.id==t.id})}){Text("Delete")}},dismissButton={TextButton(onClick={confirmDelete=null}){Text("Cancel")}}) }
        }
    }
}

@Composable private fun TaskEditor(original:Task?,onDismiss:()->Unit,onSave:(Task)->Unit) {
    var title by remember { mutableStateOf(original?.title?:"") }; var duration by remember { mutableStateOf((original?.duration?:30).toString()) }
    var time by remember { mutableStateOf(original?.start?.let{Planner.time(it)}?:"") }; var fixed by remember { mutableStateOf(original?.fixed?:false) }
    var priority by remember { mutableIntStateOf(original?.priority?:2) }; var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(original==null) "Add task" else "Edit task")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(title,{title=it},label={Text("Title")}); OutlinedTextField(duration,{duration=it},label={Text("Minutes")}); OutlinedTextField(time,{time=it},label={Text("HH:mm (optional)")}); Row { Checkbox(fixed,{fixed=it});Text("Fixed time",Modifier.padding(top=12.dp)) }
        Row { (1..3).forEach { p->FilterChip(selected=priority==p,onClick={priority=p},label={Text(listOf("Low","Normal","High")[p-1])}) } }; if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(onClick={try { val task=(original?:Task(title="",duration=30)).copy(title=title.trim(),duration=duration.toInt(),start=if(time.isBlank()) null else Planner.parseTime(time),fixed=fixed,priority=priority);Planner.validate(task);onSave(task) } catch(e:Exception){error=e.message?:"Invalid task"} }){Text("Review")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}
