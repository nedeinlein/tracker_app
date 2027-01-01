package com.routinetracker

import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.room.Room
import kotlinx.coroutines.*
import org.json.*
import java.time.*
import java.util.UUID

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val db = Room.databaseBuilder(applicationContext, RoutineDatabase::class.java, "routines.db").addMigrations(object : androidx.room.migration.Migration(1, 2) {
   override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("ALTER TABLE Routine ADD COLUMN schedule TEXT NOT NULL DEFAULT ''") }
  }, object : androidx.room.migration.Migration(2, 3) {
   override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("ALTER TABLE Routine ADD COLUMN icon TEXT NOT NULL DEFAULT 'check'") }
  }, object : androidx.room.migration.Migration(3, 4) {
   override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("CREATE TABLE IF NOT EXISTS body_measurements (day TEXT NOT NULL PRIMARY KEY, weightKg REAL NOT NULL, muscleKg REAL, fat REAL, notes TEXT NOT NULL)") }
  }, object : androidx.room.migration.Migration(4, 5) {
   override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("CREATE TABLE IF NOT EXISTS manual_steps (day TEXT NOT NULL PRIMARY KEY, steps INTEGER NOT NULL)") }
  }).build()
  setContent { Tracker(db.dao(), db.bodyDao(), db.activityDao()) }
 }
}
private fun encode(rs: List<Routine>, cs: List<Completion>, steps: List<ManualStepLog>): String = JSONObject().put("version",5).put("routines",JSONArray().apply { rs.forEach { r -> put(JSONObject().put("id",r.id).put("name",r.name).put("start",r.start).put("end",r.end ?: JSONObject.NULL).put("position",r.position).put("schedule",r.schedule).put("icon",r.icon)) } }).put("completions",JSONArray().apply { cs.forEach { put(JSONObject().put("id",it.routineId).put("day",it.day)) } }).put("manualSteps",JSONArray().apply { steps.forEach { put(JSONObject().put("day",it.day).put("steps",it.steps)) } }).toString(2)
private fun decode(raw: String): Pair<List<Routine>,List<Completion>> {
 val obj=JSONObject(raw); require(obj.getInt("version") in 1..5)
 val a=obj.getJSONArray("routines"); val b=obj.getJSONArray("completions")
 val rs=(0 until a.length()).map { val r=a.getJSONObject(it); Routine(r.getString("id"),r.getString("name"),LocalDate.parse(r.getString("start")).toString(),if(r.isNull("end")) null else LocalDate.parse(r.getString("end")).toString(),r.getInt("position"),r.optString("schedule",""),r.optString("icon","check")) }
 require(rs.map { it.id }.distinct().size==rs.size && rs.all { validSchedule(it.schedule) && it.name.isNotBlank() && (it.end==null || it.end>=it.start) })
 val map=rs.associateBy { it.id }
 val cs=(0 until b.length()).map { val c=b.getJSONObject(it); val d=LocalDate.parse(c.getString("day")); val id=c.getString("id"); require(map[id]?.scheduled(d)==true && d<=LocalDate.now()); Completion(id,d.toString()) }
 return rs to cs
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Tracker(dao: RoutineDao, bodyDao: BodyDao, activityDao: ActivityDao) {
 val ctx=LocalContext.current; val prefs=remember { ctx.getSharedPreferences("settings",0) }; val scope=rememberCoroutineScope()
 val bodyEntries by bodyDao.entries().collectAsState(initial=emptyList()); val manualSteps by activityDao.entries().collectAsState(initial=emptyList()); var pendingBody by remember { mutableStateOf<List<BodyMeasurement>?>(null) }; var pendingManualSteps by remember { mutableStateOf<List<ManualStepLog>?>(null) }; val routines by dao.routines().collectAsState(initial=emptyList()); val logs by dao.completions().collectAsState(initial=emptyList())
 val completed=remember(logs) { logs.toHashSet() }
 var today by remember { mutableStateOf(LocalDate.now()) }; var selected by remember { mutableStateOf(today) }; var month by remember { mutableStateOf(YearMonth.from(today)) }
 LaunchedEffect(Unit) { while(true) { val now=LocalDate.now(); if(now!=today) { if(selected==today) selected=now; if(month==YearMonth.from(today)) month=YearMonth.from(now); today=now }; delay(1000) } }
 var tab by remember { mutableStateOf("Today") }; var filter by remember { mutableStateOf<String?>(null) }; var period by remember { mutableStateOf("Month") }
 var theme by remember { mutableStateOf(prefs.getString("theme","System") ?: "System") }; var reminder by remember { mutableStateOf(prefs.getBoolean("reminder",false)) }; var hour by remember { mutableIntStateOf(prefs.getInt("hour",20)) }
 var accentName by remember { mutableStateOf(prefs.getString("accent","Green") ?: "Green") }; var draftIcon by remember { mutableStateOf("check") }; var edit by remember { mutableStateOf<Routine?>(null) }; var draft by remember { mutableStateOf("") }; var days by remember { mutableIntStateOf(127) }; var mode by remember { mutableStateOf("Days") }; var target by remember { mutableIntStateOf(3) }; var showEdit by remember { mutableStateOf(false) }; var archive by remember { mutableStateOf<Routine?>(null) }; var pending by remember { mutableStateOf<Pair<List<Routine>,List<Completion>>?>(null) }; var message by remember { mutableStateOf("") }
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if(!granted) message="Notifications are disabled by Android." }
 val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if(uri!=null) scope.launch { try { val raw=JSONObject(encode(routines,logs,manualSteps)).put("body",JSONArray().apply { bodyEntries.forEach { e -> put(JSONObject().put("day",e.day).put("weight",e.weightKg).put("muscle",e.muscleKg?:JSONObject.NULL).put("fat",e.fat?:JSONObject.NULL).put("notes",e.notes)) } }).toString(2); withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray()) } ?: error("Cannot open file") }; message="Backup saved" } catch(e:Exception) { message="Backup failed: ${e.message}" } } }
 val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) scope.launch { try { pending=withContext(Dispatchers.IO) { val raw=ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Cannot read file"); val pair=decode(raw); val obj=JSONObject(raw); val body=obj.optJSONArray("body"); pendingBody=body?.let { a -> (0 until a.length()).map { i -> val e=a.getJSONObject(i); val d=LocalDate.parse(e.getString("day")); val w=e.getDouble("weight"); val m=if(e.isNull("muscle"))null else e.getDouble("muscle"); val f=if(e.isNull("fat"))null else e.getDouble("fat"); require(d<=LocalDate.now() && w.isFinite() && w>0 && (m==null || m.isFinite() && m>0 && m<=w) && (f==null || f.isFinite() && f in 0.0..100.0)); BodyMeasurement(d.toString(),w,m,f,e.optString("notes")) } }; val manual=obj.optJSONArray("manualSteps"); pendingManualSteps=manual?.let { a -> (0 until a.length()).map { i -> val e=a.getJSONObject(i); val d=LocalDate.parse(e.getString("day")); val n=e.getLong("steps"); require(d<=LocalDate.now() && n in 0..200000L); ManualStepLog(d.toString(),n) } } ?: emptyList(); pair } } catch(e:Exception) { message="Invalid backup: ${e.message}" } } }
 fun active(d:LocalDate, f:String?=null)=routines.filter { it.scheduled(d) && (f==null || it.id==f) }
 fun count(d:LocalDate,f:String?=null):Pair<Int,Int> { val rs=active(d,f).filter { it.rule(d).type=="Days" || Completion(it.id,d.toString()) in completed }; return rs.count { Completion(it.id,d.toString()) in completed } to rs.size }
 fun perfect(d:LocalDate):Boolean { val (a,b)=count(d,filter); return b>0 && a==b }
 fun toggle(r:Routine,d:LocalDate) { if(d>today || !r.scheduled(d))return; scope.launch { val c=Completion(r.id,d.toString()); if(c in completed) dao.unmark(c) else dao.mark(c) } }
 val dark=theme=="Dark" || (theme=="System" && isSystemInDarkTheme())
 MaterialTheme(colorScheme=trackerColors(accentName,dark)) {
 Scaffold(contentWindowInsets=WindowInsets.safeDrawing, bottomBar={ NavigationBar { listOf("Today","Calendar","Stats","Settings").forEach { t -> NavigationBarItem(selected=tab==t,onClick={tab=t},icon={Icon(imageVector=when(t) { "Today" -> Icons.Filled.Checklist; "Calendar" -> Icons.Filled.CalendarMonth; "Stats" -> Icons.Filled.BarChart; else -> Icons.Filled.Settings },contentDescription=null)},label={Text(t)}) } } }) { padding ->
 LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
 item { Spacer(Modifier.height(8.dp)); Text("Routine Tracker",style=MaterialTheme.typography.headlineMedium) }
 if(message.isNotEmpty()) item { Text(message); TextButton(onClick={message=""}) { Text("Dismiss") } }
 when(tab) {
 "Today" -> { val (a,b)=count(today); item { Text(today.toString()); Card { Column(Modifier.padding(16.dp)) { Text("$a of $b daily items completed",style=MaterialTheme.typography.headlineSmall); LinearProgressIndicator(progress={if(b==0)0f else a.toFloat()/b},modifier=Modifier.fillMaxWidth()); Text(if(b==0) "No daily items due" else "${b-a} remaining") } }; Button(onClick={edit=null;draft="";draftIcon="check";days=127;mode="Days";target=3;showEdit=true}) { Text("Add routine") } }; items(active(today),key={it.id}) { r -> RoutineRow(r,Completion(r.id,today.toString()) in completed,true,r.summary(today,completed)) { toggle(r,today) } } }
 "Calendar" -> { item { Filter(routines,filter){filter=it}; Row(verticalAlignment=Alignment.CenterVertically) { TextButton(onClick={month=month.minusMonths(1)}) { Text("Previous") }; Text(month.toString(),Modifier.weight(1f)); TextButton(onClick={month=month.plusMonths(1)}) { Text("Next") } }; Row { listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun").forEach { Text(it,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall) } } }
 val offset=month.atDay(1).dayOfWeek.value-1; val weeks=(offset+month.lengthOfMonth()+6)/7
 items(weeks) { w -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) { repeat(7) { col -> val n=w*7+col-offset+1; if(n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f)) else { val d=month.atDay(n); val (a,b)=count(d,filter); val color=when { d>today || b==0 -> MaterialTheme.colorScheme.surfaceVariant; a==b -> MaterialTheme.colorScheme.primaryContainer; a>0 -> MaterialTheme.colorScheme.tertiaryContainer; else -> MaterialTheme.colorScheme.surface }; Surface(color=color,shape=MaterialTheme.shapes.small,modifier=Modifier.weight(1f).height(52.dp).clickable { selected=d }.then(if(selected==d) Modifier.border(2.dp,MaterialTheme.colorScheme.primary,MaterialTheme.shapes.small) else if(d<=today && b>0 && a==0) Modifier.border(1.dp,MaterialTheme.colorScheme.outline,MaterialTheme.shapes.small) else Modifier)) { Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Text("$n"); if(d<=today && b>0) Text("$a/$b",style=MaterialTheme.typography.labelSmall) } } } } } }
 item { Text("Accent = complete; amber = partial; outlined neutral = missed; gray = no tracking",style=MaterialTheme.typography.bodySmall); Text(selected.toString(),style=MaterialTheme.typography.titleLarge) }; items(active(selected,filter),key={it.id}) { r -> RoutineRow(r,Completion(r.id,selected.toString()) in completed,selected<=today,r.summary(minOf(selected,today),completed)) { toggle(r,selected) } } }
 "Stats" -> item { Dashboard(routines, completed, today, bodyDao, activityDao) }
 "Settings" -> { item { Text("Manage routines",style=MaterialTheme.typography.titleLarge); Button(onClick={edit=null;draft="";draftIcon="check";days=127;mode="Days";target=3;showEdit=true}){Text("Add routine")} }; val rs=routines.filter { it.active(today) }; items(rs,key={it.id}) { r -> Column { Text(r.name); Text(r.description(today.plusDays(1)),style=MaterialTheme.typography.bodySmall); Row { TextButton(onClick={edit=r;draft=r.name;draftIcon=r.icon;val rule=r.rule(today.plusDays(1));mode=rule.type;days=if(mode=="Days")rule.target else 127;target=if(mode=="Days")3 else rule.target;showEdit=true}){Text("Edit")}; TextButton(onClick={archive=r}){Text("Archive")}; val i=rs.indexOf(r); TextButton(enabled=i>0,onClick={scope.launch { val list=rs.toMutableList();java.util.Collections.swap(list,i,i-1);list.forEachIndexed { index,x->dao.put(x.copy(position=index)) } }}){Text("Up")}; TextButton(enabled=i<rs.lastIndex,onClick={scope.launch { val list=rs.toMutableList();java.util.Collections.swap(list,i,i+1);list.forEachIndexed { index,x->dao.put(x.copy(position=index)) } }}){Text("Down")} } } }; item { HealthConnectAccessPanel() }; item { HorizontalDivider(); Text("Appearance"); Row { listOf("System","Light","Dark").forEach { t -> FilterChip(selected=theme==t,onClick={theme=t;prefs.edit().putString("theme",t).apply()},label={Text(t)}) } }; Text("Accent color"); Column { accentOptions.keys.chunked(3).forEach { group -> Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { group.forEach { name -> FilterChip(selected=accentName==name,onClick={accentName=name;prefs.edit().putString("accent",name).apply()},label={Text(name)},leadingIcon={Box(Modifier.size(14.dp).background(accentOptions.getValue(name).first,MaterialTheme.shapes.small))}) } } } }; Row(verticalAlignment=Alignment.CenterVertically){Text("Daily reminder",Modifier.weight(1f));Switch(checked=reminder,onCheckedChange={reminder=it;prefs.edit().putBoolean("reminder",it).apply();if(it&&Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS);Reminder.schedule(ctx,it,hour)})}; Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={hour=(hour+23)%24;prefs.edit().putInt("hour",hour).apply();Reminder.schedule(ctx,reminder,hour)}){Text("−")};Text("%02d:00".format(hour));TextButton(onClick={hour=(hour+1)%24;prefs.edit().putInt("hour",hour).apply();Reminder.schedule(ctx,reminder,hour)}){Text("+")}};Text("Reminder time is approximate.");HorizontalDivider();Button(onClick={export.launch("routine-backup.json")}){Text("Export backup")};OutlinedButton(onClick={import.launch(arrayOf("application/json","text/plain"))}){Text("Restore backup")}; Text("Version ${BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.bodySmall)} }
 }
 item { Spacer(Modifier.height(16.dp)) }
 }
 }
 if(showEdit) AlertDialog(onDismissRequest={showEdit=false},title={Text(if(edit==null)"Add routine" else "Edit routine")},text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState())) { OutlinedTextField(value=draft,onValueChange={draft=it},label={Text("Routine name")},singleLine=true); Text("Routine icon"); RoutineIconPicker(draftIcon){draftIcon=it}; Text("Schedule type"); Row { listOf("Days","Week","Month").forEach { m -> FilterChip(selected=mode==m,onClick={mode=m;target=3},label={Text(m)}) } }; if(mode=="Days") { Text("Scheduled days"); listOf("Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday").forEachIndexed { i,label -> Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=(days and (1 shl i))!=0,onCheckedChange={days=days xor (1 shl i)}); Text(label) } } } else { Text("Times per ${mode.lowercase()}"); Row(verticalAlignment=Alignment.CenterVertically) { TextButton(onClick={target=(target-1).coerceAtLeast(1)}){Text("−")};Text("$target");TextButton(onClick={target=(target+1).coerceAtMost(if(mode=="Week")7 else 31)}){Text("+")} } }; Text(if(edit==null) "Starts today" else "Schedule changes start tomorrow; history is preserved.",style=MaterialTheme.typography.bodySmall) }},confirmButton={TextButton(enabled=draft.isNotBlank() && (mode!="Days" || days!=0),onClick={val r=edit?.copy(name=draft.trim()) ?: Routine(UUID.randomUUID().toString(),draft.trim(),today.toString(),position=(routines.maxOfOrNull{it.position}?:-1)+1);val updated=r.copy(icon=draftIcon).withRule(if(edit==null) today else today.plusDays(1),Rule(mode,if(mode=="Days")days else target));scope.launch{dao.put(updated)};showEdit=false}){Text("Save")}},dismissButton={TextButton(onClick={showEdit=false}){Text("Cancel")}})
 archive?.let { r -> AlertDialog(onDismissRequest={archive=null},title={Text("Archive ${r.name}?")},text={Text("Stops tracking tomorrow; preserves today's and previous records.")},confirmButton={TextButton(onClick={scope.launch{dao.put(r.copy(end=today.plusDays(1).toString()))};archive=null}){Text("Archive")}},dismissButton={TextButton(onClick={archive=null}){Text("Cancel")}}) }
 pending?.let { data -> AlertDialog(onDismissRequest={pending=null},title={Text("Replace local history?")},text={Text("Restore ${data.first.size} routines, ${data.second.size} completions, and ${pendingManualSteps?.size?:0} manual step logs. Existing records will be replaced.")},confirmButton={TextButton(onClick={scope.launch{try{dao.restore(data.first,data.second);pendingBody?.let { bodyDao.replace(it) };activityDao.replace(pendingManualSteps.orEmpty());pendingBody=null;pendingManualSteps=null;filter=null;message="Backup restored"}catch(e:Exception){message="Restore failed: ${e.message}"}};pending=null}){Text("Restore")}},dismissButton={TextButton(onClick={pending=null}){Text("Cancel")}}) }
 }
}
@Composable private fun RoutineRow(r:Routine,checked:Boolean,enabled:Boolean,summary:String,onToggle:()->Unit) {
 val accent = MaterialTheme.colorScheme.primary
 val background by animateColorAsState(if (checked) accent.copy(alpha=0.16f) else MaterialTheme.colorScheme.surfaceVariant, label="routineBackground")
 val outline by animateColorAsState(if (checked) accent else MaterialTheme.colorScheme.outlineVariant, label="routineOutline")
 val shape = MaterialTheme.shapes.large
 Surface(color=background, shape=shape, border=BorderStroke(if(checked) 2.dp else 1.dp,outline), modifier=Modifier.fillMaxWidth().toggleableRoutine(checked,enabled,onToggle)) {
  Row(Modifier.padding(horizontal=18.dp,vertical=20.dp),verticalAlignment=Alignment.CenterVertically) {
   Icon(routineIcon(r.icon),contentDescription=null,modifier=Modifier.size(28.dp),tint=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant)
   Spacer(Modifier.width(16.dp))
   Column(Modifier.weight(1f)) {
    Text(r.name,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onSurface); Text(summary,style=MaterialTheme.typography.bodySmall)
    Text(if(checked) "Completed" else if(enabled) "Tap to complete" else "Upcoming routine",style=MaterialTheme.typography.bodySmall,color=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant)
   }
   Text(if(checked) "✓" else "○",color=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.headlineSmall)
  }
 }
}
private fun Modifier.toggleableRoutine(checked:Boolean,enabled:Boolean,onToggle:()->Unit):Modifier = this.then(Modifier.toggleable(value=checked,enabled=enabled,role=Role.Checkbox,onValueChange={onToggle()}))
@Composable private fun Filter(rs:List<Routine>,selected:String?,change:(String?)->Unit) { var open by remember{mutableStateOf(false)}; Box { OutlinedButton(onClick={open=true}){Text(rs.find{it.id==selected}?.name ?: "All routines")};DropdownMenu(expanded=open,onDismissRequest={open=false}){DropdownMenuItem(text={Text("All routines")},onClick={change(null);open=false});rs.forEach{r->DropdownMenuItem(text={Text(r.name)},onClick={change(r.id);open=false})}} } }
