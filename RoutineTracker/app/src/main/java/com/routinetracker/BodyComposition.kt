package com.routinetracker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private const val samsungHealthOrigin = "com.sec.android.app.shealth"
private val bodyReadPermissions = setOf(
 HealthPermission.getReadPermission(WeightRecord::class),
 HealthPermission.getReadPermission(BodyFatRecord::class)
)
private suspend inline fun <reified T:Record> readBodyRecords(client:HealthConnectClient,start:java.time.Instant,end:java.time.Instant):List<T>{
 val result=mutableListOf<T>();var token:String?=null
 do{val page=client.readRecords(ReadRecordsRequest(recordType=T::class,timeRangeFilter=TimeRangeFilter.between(start,end),dataOriginFilter=setOf(DataOrigin(samsungHealthOrigin)),pageToken=token));result+=page.records;token=page.pageToken}while(token!=null)
 return result
}
@Composable internal fun BodyPanel(dao:BodyDao,from:LocalDate,through:LocalDate,today:LocalDate){
 val ctx=LocalContext.current;val all by dao.entries().collectAsState(emptyList());val entries=all.filter{it.day in from.toString()..through.toString()};val latest=entries.lastOrNull();val scope=rememberCoroutineScope();val prefs=ctx.getSharedPreferences("dashboard",0);var syncStatus by remember{mutableStateOf("")};val hcAvailable=remember{HealthConnectClient.getSdkStatus(ctx)==HealthConnectClient.SDK_AVAILABLE}
 val bodyPermissionLauncher=rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()){granted->
  if(!bodyReadPermissions.all{it in granted})syncStatus="Allow weight and body-fat access in Health Connect, then sync again."
  else scope.launch{syncStatus="Reading Samsung Health body records…";try{
   val client=HealthConnectClient.getOrCreate(ctx);val zone=ZoneId.systemDefault();val start=from.atStartOfDay(zone).toInstant();val end=through.plusDays(1).atStartOfDay(zone).toInstant();val existing=all.associateBy{it.day}
   val weights=readBodyRecords<WeightRecord>(client,start,end).groupBy{it.time.atZone(zone).toLocalDate().toString()}.mapValues{(_,records)->records.maxBy{it.time}.weight.inKilograms}
   val fats=readBodyRecords<BodyFatRecord>(client,start,end).groupBy{it.time.atZone(zone).toLocalDate().toString()}.mapValues{(_,records)->records.maxBy{it.time}.percentage.value}
   var imported=0
   for(day in (weights.keys+fats.keys).sorted()){val old=existing[day];val weight=weights[day]?:old?.weightKg;if(weight!=null){dao.save(BodyMeasurement(day,weight,old?.muscleKg,fats[day]?:old?.fat,old?.notes.orEmpty()));imported++}}
   syncStatus=if(imported==0)"No Samsung Health weight or body-fat records found for this period." else "Imported Health Connect body data for $imported day(s). Skeletal muscle remains manually logged."
  }catch(e:Exception){syncStatus="Health Connect body sync failed: ${e.message}"}}
 }

 var unit by remember{mutableStateOf(prefs.getString("massUnit","lb")?:"lb")};val factor=if(unit=="lb")2.2046226218 else 1.0
 var metric by remember{mutableStateOf("Weight")};var editing by remember{mutableStateOf(false)};var original by remember{mutableStateOf<BodyMeasurement?>(null)};var day by remember{mutableStateOf(today.toString())};var weight by remember{mutableStateOf("")};var muscle by remember{mutableStateOf("")};var fat by remember{mutableStateOf("")};var notes by remember{mutableStateOf("")};var deleting by remember{mutableStateOf<BodyMeasurement?>(null)}
 fun start(e:BodyMeasurement?){original=e;day=e?.day?:today.toString();weight=e?.let{"%.2f".format(java.util.Locale.US,it.weightKg*factor)}?:"";muscle=e?.muscleKg?.let{"%.2f".format(java.util.Locale.US,it*factor)}?:"";fat=e?.fat?.toString()?:"";notes=e?.notes?:"";editing=true}
 fun value(e:BodyMeasurement,m:String):Double?=when(m){"Weight"->e.weightKg*factor;"Muscle"->e.muscleKg?.times(factor);else->e.fat}
 Panel("Body composition"){
 Row{listOf("lb","kg").forEach{u->FilterChip(selected=unit==u,onClick={unit=u;prefs.edit().putString("massUnit",u).apply()},label={Text(u)})};Spacer(Modifier.weight(1f));Button(onClick={start(null)}){Text("Log")}}
 if(hcAvailable)TextButton(onClick={bodyPermissionLauncher.launch(bodyReadPermissions)}){Text("Sync weight and body fat from Health Connect")}
 if(syncStatus.isNotBlank())Text(syncStatus,style=MaterialTheme.typography.bodySmall)

 if(latest==null)Text("No measurements in this period") else listOf("Weight","Muscle","Fat %").forEach{m->val v=value(latest,m);val first=entries.firstNotNullOfOrNull{value(it,m)};Text("$m: ${v?.let{"%.1f".format(it)}?:"--"} ${if(m=="Fat %")"%" else unit}",style=MaterialTheme.typography.titleMedium);if(v!=null&&first!=null)Text("%+.1f change in period".format(v-first))}
 }
 Panel("Measurement trends"){Row{listOf("Weight","Muscle","Fat %").forEach{m->FilterChip(selected=metric==m,onClick={metric=m},label={Text(m)})}};Trend(entries.map{value(it,metric)?.toFloat()});Text("Recorded measurements in date order")}
 latest?.let{e->Panel("Composition breakdown"){val f=e.fat?.let{e.weightKg*it/100};if(f!=null){Text("Fat mass: %.1f %s".format(f*factor,unit));Text("Fat-free mass: %.1f %s".format((e.weightKg-f)*factor,unit));LinearProgressIndicator(progress={(e.fat!!/100).toFloat()},modifier=Modifier.fillMaxWidth())};e.muscleKg?.let{Text("Skeletal muscle: %.1f %s".format(it*factor,unit))}}}
 Panel("Personal goals"){listOf("Weight","Muscle","Fat %").forEach{m->var goal by remember(m,unit){mutableStateOf(prefs.getString("goal$m$unit","")?:"")};OutlinedTextField(value=goal,onValueChange={goal=it;prefs.edit().putString("goal$m$unit",it).apply()},label={Text("$m goal (${if(m=="Fat %")"%" else unit})")});val g=goal.toDoubleOrNull();val v=latest?.let{value(it,m)};val initial=all.firstNotNullOfOrNull{value(it,m)};if(g!=null&&g.isFinite()&&g>0&&v!=null&&initial!=null&&g!=initial){val p=((v-initial)/(g-initial)).coerceIn(0.0,1.0);LinearProgressIndicator(progress={p.toFloat()},modifier=Modifier.fillMaxWidth());Text("${(p*100).toInt()}% toward goal")}}}
 Panel("Measurement history"){entries.reversed().forEach{e->Text(e.day);Text("%.1f %s".format(e.weightKg*factor,unit));if(e.notes.isNotBlank())Text(e.notes);Row{TextButton(onClick={start(e)}){Text("Edit")};TextButton(onClick={deleting=e}){Text("Delete")}};HorizontalDivider()}}
 Text("Health Connect imports weight and body fat from Samsung Health. Skeletal muscle is not shared by Samsung Health through Health Connect and remains manual.",style=MaterialTheme.typography.bodySmall)
 if(editing){val w=weight.toDoubleOrNull();val m=muscle.toDoubleOrNull();val f=fat.toDoubleOrNull();val d=runCatching{LocalDate.parse(day)}.getOrNull();val valid=d!=null&&d<=today&&w!=null&&w.isFinite()&&w>0&&(muscle.isBlank()||m!=null&&m.isFinite()&&m>0&&m<=w)&&(fat.isBlank()||f!=null&&f.isFinite()&&f in 0.0..100.0)&&(m==null||f==null||m+w*f/100<=w)&& (all.none{it.day==day}||original?.day==day)
 AlertDialog(onDismissRequest={editing=false},title={Text("Log measurement")},text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){OutlinedTextField(day,{day=it},label={Text("Date (YYYY-MM-DD)")});OutlinedTextField(weight,{weight=it},label={Text("Weight ($unit)")});OutlinedTextField(muscle,{muscle=it},label={Text("Skeletal muscle ($unit, optional)")});OutlinedTextField(fat,{fat=it},label={Text("Body fat % (optional)")});OutlinedTextField(notes,{notes=it},label={Text("Notes")});if(!valid)Text("Enter valid values and an unused date.")}},confirmButton={TextButton(enabled=valid,onClick={scope.launch{dao.save(BodyMeasurement(day,w!!/factor,m?.div(factor),f,notes));original?.takeIf{it.day!=day}?.let{dao.delete(it)};editing=false}}){Text("Save")}},dismissButton={TextButton(onClick={editing=false}){Text("Cancel")}})}
 deleting?.let{e->AlertDialog(onDismissRequest={deleting=null},title={Text("Delete measurement?")},confirmButton={TextButton(onClick={scope.launch{dao.delete(e);deleting=null}}){Text("Delete")}},dismissButton={TextButton(onClick={deleting=null}){Text("Cancel")}})}
}
