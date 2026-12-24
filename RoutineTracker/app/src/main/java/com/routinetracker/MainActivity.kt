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
  }).build()
  setContent { Tracker(db.dao()) }
 }
}
private fun Routine.active(day: LocalDate) = day.toString() >= start && (end == null || day.toString() < end)
// Effective-date schedule entries: YYYY-MM-DD:bitmask; Monday is bit 0.
private fun Routine.mask(day: LocalDate): Int = schedule.split(';').filter { it.isNotBlank() }.map { it.split(':') }.filter { it[0] <= day.toString() }.maxByOrNull { it[0] }?.get(1)?.toInt() ?: 127
private fun Routine.scheduled(day: LocalDate) = active(day) && (mask(day) and (1 shl (day.dayOfWeek.value-1))) != 0
private fun Routine.withSchedule(day: LocalDate, mask: Int): Routine = copy(schedule=(schedule.split(';').filter { it.isNotBlank() && it.substringBefore(':') != day.toString() } + "${day}:$mask").sorted().joinToString(";"))
private fun validSchedule(s: String): Boolean = runCatching { s.split(';').filter { it.isNotBlank() }.all { val x=it.split(':'); x.size==2 && LocalDate.parse(x[0]).toString()==x[0] && x[1].toInt() in 1..127 } && s.split(';').filter { it.isNotBlank() }.map { it.substringBefore(':') }.distinct().size==s.split(';').count { it.isNotBlank() } }.getOrDefault(false)
private fun encode(rs: List<Routine>, cs: List<Completion>): String = JSONObject().put("version",3).put("routines",JSONArray().apply { rs.forEach { r -> put(JSONObject().put("id",r.id).put("name",r.name).put("start",r.start).put("end",r.end ?: JSONObject.NULL).put("position",r.position).put("schedule",r.schedule).put("icon",r.icon)) } }).put("completions",JSONArray().apply { cs.forEach { put(JSONObject().put("id",it.routineId).put("day",it.day)) } }).toString(2)
private fun decode(raw: String): Pair<List<Routine>,List<Completion>> {
 val obj=JSONObject(raw); require(obj.getInt("version") in 1..3)
 val a=obj.getJSONArray("routines"); val b=obj.getJSONArray("completions")
 val rs=(0 until a.length()).map { val r=a.getJSONObject(it); Routine(r.getString("id"),r.getString("name"),LocalDate.parse(r.getString("start")).toString(),if(r.isNull("end")) null else LocalDate.parse(r.getString("end")).toString(),r.getInt("position"),r.optString("schedule",""),r.optString("icon","check")) }
 require(rs.map { it.id }.distinct().size==rs.size && rs.all { validSchedule(it.schedule) && it.name.isNotBlank() && (it.end==null || it.end>=it.start) })
 val map=rs.associateBy { it.id }
 val cs=(0 until b.length()).map { val c=b.getJSONObject(it); val d=LocalDate.parse(c.getString("day")); val id=c.getString("id"); require(map[id]?.scheduled(d)==true && d<=LocalDate.now()); Completion(id,d.toString()) }
 return rs to cs
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Tracker(dao: RoutineDao) {
 val ctx=LocalContext.current; val prefs=remember { ctx.getSharedPreferences("settings",0) }; val scope=rememberCoroutineScope()
 val routines by dao.routines().collectAsState(initial=emptyList()); val logs by dao.completions().collectAsState(initial=emptyList())
 val completed=remember(logs) { logs.toHashSet() }
 var today by remember { mutableStateOf(LocalDate.now()) }; var selected by remember { mutableStateOf(today) }; var month by remember { mutableStateOf(YearMonth.from(today)) }
 LaunchedEffect(Unit) { while(true) { val now=LocalDate.now(); if(now!=today) { if(selected==today) selected=now; if(month==YearMonth.from(today)) month=YearMonth.from(now); today=now }; delay(1000) } }
 var tab by remember { mutableStateOf("Today") }; var filter by remember { mutableStateOf<String?>(null) }; var period by remember { mutableStateOf("Month") }
 var theme by remember { mutableStateOf(prefs.getString("theme","System") ?: "System") }; var reminder by remember { mutableStateOf(prefs.getBoolean("reminder",false)) }; var hour by remember { mutableIntStateOf(prefs.getInt("hour",20)) }
 var accentName by remember { mutableStateOf(prefs.getString("accent","Green") ?: "Green") }; var draftIcon by remember { mutableStateOf("check") }; var edit by remember { mutableStateOf<Routine?>(null) }; var draft by remember { mutableStateOf("") }; var days by remember { mutableIntStateOf(127) }; var showEdit by remember { mutableStateOf(false) }; var archive by remember { mutableStateOf<Routine?>(null) }; var pending by remember { mutableStateOf<Pair<List<Routine>,List<Completion>>?>(null) }; var message by remember { mutableStateOf("") }
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if(!granted) message="Notifications are disabled by Android." }
 val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if(uri!=null) scope.launch { try { val raw=encode(routines,logs); withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray()) } ?: error("Cannot open file") }; message="Backup saved" } catch(e:Exception) { message="Backup failed: ${e.message}" } } }
 val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) scope.launch { try { pending=withContext(Dispatchers.IO) { decode(ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Cannot read file")) } } catch(e:Exception) { message="Invalid backup: ${e.message}" } } }
 fun active(d:LocalDate, f:String?=null)=routines.filter { it.scheduled(d) && (f==null || it.id==f) }
 fun count(d:LocalDate,f:String?=null):Pair<Int,Int> { val rs=active(d,f); return rs.count { Completion(it.id,d.toString()) in completed } to rs.size }
 fun perfect(d:LocalDate):Boolean { val (a,b)=count(d,filter); return b>0 && a==b }
 fun toggle(r:Routine,d:LocalDate) { if(d>today || !r.scheduled(d))return; scope.launch { val c=Completion(r.id,d.toString()); if(c in completed) dao.unmark(c) else dao.mark(c) } }
 val dark=theme=="Dark" || (theme=="System" && isSystemInDarkTheme())
 MaterialTheme(colorScheme=trackerColors(accentName,dark)) {
 Scaffold(contentWindowInsets=WindowInsets.safeDrawing, bottomBar={ NavigationBar { listOf("Today","Calendar","Stats","Settings").forEach { t -> NavigationBarItem(selected=tab==t,onClick={tab=t},icon={Text(t.take(1))},label={Text(t)}) } } }) { padding ->
 LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
 item { Spacer(Modifier.height(8.dp)); Text("Routine Tracker",style=MaterialTheme.typography.headlineMedium) }
 if(message.isNotEmpty()) item { Text(message); TextButton(onClick={message=""}) { Text("Dismiss") } }
 when(tab) {
 "Today" -> { val (a,b)=count(today); item { Text(today.toString()); Card { Column(Modifier.padding(16.dp)) { Text("$a of $b completed",style=MaterialTheme.typography.headlineSmall); LinearProgressIndicator(progress={if(b==0)0f else a.toFloat()/b},modifier=Modifier.fillMaxWidth()); Text(if(b==0) "No routines scheduled today" else "${b-a} remaining") } }; Button(onClick={edit=null;draft="";draftIcon="check";days=127;showEdit=true}) { Text("Add routine") } }; items(active(today),key={it.id}) { r -> RoutineRow(r,Completion(r.id,today.toString()) in completed,true) { toggle(r,today) } } }
 "Calendar" -> { item { Filter(routines,filter){filter=it}; Row(verticalAlignment=Alignment.CenterVertically) { TextButton(onClick={month=month.minusMonths(1)}) { Text("Previous") }; Text(month.toString(),Modifier.weight(1f)); TextButton(onClick={month=month.plusMonths(1)}) { Text("Next") } }; Row { listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun").forEach { Text(it,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall) } } }
 val offset=month.atDay(1).dayOfWeek.value-1; val weeks=(offset+month.lengthOfMonth()+6)/7
 items(weeks) { w -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) { repeat(7) { col -> val n=w*7+col-offset+1; if(n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f)) else { val d=month.atDay(n); val (a,b)=count(d,filter); val color=when { d>today || b==0 -> MaterialTheme.colorScheme.surfaceVariant; a==b -> MaterialTheme.colorScheme.primaryContainer; a>0 -> MaterialTheme.colorScheme.tertiaryContainer; else -> MaterialTheme.colorScheme.surface }; Surface(color=color,shape=MaterialTheme.shapes.small,modifier=Modifier.weight(1f).height(52.dp).clickable { selected=d }.then(if(selected==d) Modifier.border(2.dp,MaterialTheme.colorScheme.primary,MaterialTheme.shapes.small) else if(d<=today && b>0 && a==0) Modifier.border(1.dp,MaterialTheme.colorScheme.outline,MaterialTheme.shapes.small) else Modifier)) { Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) { Text("$n"); if(d<=today && b>0) Text("$a/$b",style=MaterialTheme.typography.labelSmall) } } } } } }
 item { Text("Accent = complete; amber = partial; outlined neutral = missed; gray = no tracking",style=MaterialTheme.typography.bodySmall); Text(selected.toString(),style=MaterialTheme.typography.titleLarge) }; items(active(selected,filter),key={it.id}) { r -> RoutineRow(r,Completion(r.id,selected.toString()) in completed,selected<=today) { toggle(r,selected) } } }
 "Stats" -> { item { Filter(routines,filter){filter=it}; Row { listOf("Week","Month","Year").forEach { p -> FilterChip(selected=period==p,onClick={period=p},label={Text(p)}) } }; val start=when(period){"Week"->today.minusDays((today.dayOfWeek.value-1).toLong());"Year"->today.withDayOfYear(1);else->today.withDayOfMonth(1)}; var d=start; var a=0;var b=0;var full=0; while(d<=today){val (x,y)=count(d,filter);a+=x;b+=y;if(y>0&&x==y)full++;d=d.plusDays(1)}; Text(if(b==0) "No scheduled tasks" else "${a*100/b}% completion",style=MaterialTheme.typography.headlineMedium); Text("$a / $b tasks • $full perfect days"); val first=routines.filter{filter==null||it.id==filter}.minOfOrNull{LocalDate.parse(it.start)} ?: today; var run=0;var best=0;d=first;while(d<=today){if(count(d,filter).second>0) run=if(perfect(d))run+1 else 0;best=maxOf(best,run);d=d.plusDays(1)};d=if(perfect(today))today else today.minusDays(1);var current=0;while(d>=first){if(count(d,filter).second>0){if(!perfect(d))break;current++};d=d.minusDays(1)}; Text("Current streak: $current scheduled days");Text("Longest streak: $best scheduled days") } }
 "Settings" -> { item { Text("Manage routines",style=MaterialTheme.typography.titleLarge); Button(onClick={edit=null;draft="";draftIcon="check";days=127;showEdit=true}){Text("Add routine")} }; val rs=routines.filter { it.active(today) }; items(rs,key={it.id}) { r -> Column { Text(r.name); Text(listOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun").filterIndexed { i,_ -> (r.mask(today.plusDays(1)) and (1 shl i)) != 0 }.joinToString(" · "),style=MaterialTheme.typography.bodySmall); Row { TextButton(onClick={edit=r;draft=r.name;draftIcon=r.icon;days=r.mask(today.plusDays(1));showEdit=true}){Text("Edit")}; TextButton(onClick={archive=r}){Text("Archive")}; val i=rs.indexOf(r); TextButton(enabled=i>0,onClick={scope.launch { val list=rs.toMutableList();java.util.Collections.swap(list,i,i-1);list.forEachIndexed { index,x->dao.put(x.copy(position=index)) } }}){Text("Up")}; TextButton(enabled=i<rs.lastIndex,onClick={scope.launch { val list=rs.toMutableList();java.util.Collections.swap(list,i,i+1);list.forEachIndexed { index,x->dao.put(x.copy(position=index)) } }}){Text("Down")} } } }; item { HorizontalDivider(); Text("Appearance"); Row { listOf("System","Light","Dark").forEach { t -> FilterChip(selected=theme==t,onClick={theme=t;prefs.edit().putString("theme",t).apply()},label={Text(t)}) } }; Text("Accent color"); Column { accentOptions.keys.chunked(3).forEach { group -> Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { group.forEach { name -> FilterChip(selected=accentName==name,onClick={accentName=name;prefs.edit().putString("accent",name).apply()},label={Text(name)},leadingIcon={Box(Modifier.size(14.dp).background(accentOptions.getValue(name).first,MaterialTheme.shapes.small))}) } } } }; Row(verticalAlignment=Alignment.CenterVertically){Text("Daily reminder",Modifier.weight(1f));Switch(checked=reminder,onCheckedChange={reminder=it;prefs.edit().putBoolean("reminder",it).apply();if(it&&Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS);Reminder.schedule(ctx,it,hour)})}; Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={hour=(hour+23)%24;prefs.edit().putInt("hour",hour).apply();Reminder.schedule(ctx,reminder,hour)}){Text("−")};Text("%02d:00".format(hour));TextButton(onClick={hour=(hour+1)%24;prefs.edit().putInt("hour",hour).apply();Reminder.schedule(ctx,reminder,hour)}){Text("+")}};Text("Reminder time is approximate.");HorizontalDivider();Button(onClick={export.launch("routine-backup.json")}){Text("Export backup")};OutlinedButton(onClick={import.launch(arrayOf("application/json","text/plain"))}){Text("Restore backup")} } }
 }
 item { Spacer(Modifier.height(16.dp)) }
 }
 }
 if(showEdit) AlertDialog(onDismissRequest={showEdit=false},title={Text(if(edit==null)"Add routine" else "Edit routine")},text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState())) { OutlinedTextField(value=draft,onValueChange={draft=it},label={Text("Routine name")},singleLine=true); Text("Routine icon"); RoutineIconPicker(draftIcon){draftIcon=it}; Text("Scheduled days"); listOf("Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday").forEachIndexed { i,label -> Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=(days and (1 shl i))!=0,onCheckedChange={days=days xor (1 shl i)}); Text(label) } }; Text(if(edit==null) "Starts today" else "Schedule changes start tomorrow; history is preserved.",style=MaterialTheme.typography.bodySmall) }},confirmButton={TextButton(enabled=draft.isNotBlank() && days!=0,onClick={val r=edit?.copy(name=draft.trim()) ?: Routine(UUID.randomUUID().toString(),draft.trim(),today.toString(),position=(routines.maxOfOrNull{it.position}?:-1)+1);val updated=r.copy(icon=draftIcon).withSchedule(if(edit==null) today else today.plusDays(1),days);scope.launch{dao.put(updated)};showEdit=false}){Text("Save")}},dismissButton={TextButton(onClick={showEdit=false}){Text("Cancel")}})
 archive?.let { r -> AlertDialog(onDismissRequest={archive=null},title={Text("Archive ${r.name}?")},text={Text("Stops tracking tomorrow; preserves today's and previous records.")},confirmButton={TextButton(onClick={scope.launch{dao.put(r.copy(end=today.plusDays(1).toString()))};archive=null}){Text("Archive")}},dismissButton={TextButton(onClick={archive=null}){Text("Cancel")}}) }
 pending?.let { data -> AlertDialog(onDismissRequest={pending=null},title={Text("Replace local history?")},text={Text("Restore ${data.first.size} routines and ${data.second.size} completions. Existing records will be replaced.")},confirmButton={TextButton(onClick={scope.launch{try{dao.restore(data.first,data.second);filter=null;message="Backup restored"}catch(e:Exception){message="Restore failed: ${e.message}"}};pending=null}){Text("Restore")}},dismissButton={TextButton(onClick={pending=null}){Text("Cancel")}}) }
 }
}
@Composable private fun RoutineRow(r:Routine,checked:Boolean,enabled:Boolean,onToggle:()->Unit) {
 val accent = MaterialTheme.colorScheme.primary
 val background by animateColorAsState(if (checked) accent.copy(alpha=0.16f) else MaterialTheme.colorScheme.surfaceVariant, label="routineBackground")
 val outline by animateColorAsState(if (checked) accent else MaterialTheme.colorScheme.outlineVariant, label="routineOutline")
 val shape = MaterialTheme.shapes.large
 Surface(color=background, shape=shape, border=BorderStroke(if(checked) 2.dp else 1.dp,outline), modifier=Modifier.fillMaxWidth().toggleableRoutine(checked,enabled,onToggle)) {
  Row(Modifier.padding(horizontal=18.dp,vertical=20.dp),verticalAlignment=Alignment.CenterVertically) {
   Icon(routineIcon(r.icon),contentDescription=null,modifier=Modifier.size(28.dp),tint=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant)
   Spacer(Modifier.width(16.dp))
   Column(Modifier.weight(1f)) {
    Text(r.name,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onSurface)
    Text(if(checked) "Completed" else if(enabled) "Tap to complete" else "Upcoming routine",style=MaterialTheme.typography.bodySmall,color=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant)
   }
   Text(if(checked) "✓" else "○",color=if(checked) accent else MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.headlineSmall)
  }
 }
}
private fun Modifier.toggleableRoutine(checked:Boolean,enabled:Boolean,onToggle:()->Unit):Modifier = this.then(Modifier.toggleable(value=checked,enabled=enabled,role=Role.Checkbox,onValueChange={onToggle()}))
@Composable private fun Filter(rs:List<Routine>,selected:String?,change:(String?)->Unit) { var open by remember{mutableStateOf(false)}; Box { OutlinedButton(onClick={open=true}){Text(rs.find{it.id==selected}?.name ?: "All routines")};DropdownMenu(expanded=open,onDismissRequest={open=false}){DropdownMenuItem(text={Text("All routines")},onClick={change(null);open=false});rs.forEach{r->DropdownMenuItem(text={Text(r.name)},onClick={change(r.id);open=false})}} } }
