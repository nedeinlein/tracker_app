package com.routinetracker
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.PermissionController
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val stepPermission=HealthPermission.getReadPermission(StepsRecord::class)
private val weightPermission=HealthPermission.getReadPermission(androidx.health.connect.client.records.WeightRecord::class)
private val bodyFatPermission=HealthPermission.getReadPermission(androidx.health.connect.client.records.BodyFatRecord::class)
private val routineTrackerHealthPermissions=setOf(stepPermission,weightPermission,bodyFatPermission)

@Composable internal fun HealthConnectAccessPanel(){
 val ctx=LocalContext.current;val available=remember{HealthConnectClient.getSdkStatus(ctx)==HealthConnectClient.SDK_AVAILABLE};var status by remember{mutableStateOf("Checking Health Connect access…")}
 val settingsIntent=remember{Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")}
 val launcher=rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()){granted->status=if(routineTrackerHealthPermissions.all{it in granted})"Connected. Steps, weight, and body fat access are granted." else "Some access was not granted. You can change permissions in Health Connect settings."}
 LaunchedEffect(available){if(!available)status="Health Connect is unavailable on this device." else try{val granted=HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions();status=if(routineTrackerHealthPermissions.all{it in granted})"Connected. Steps, weight, and body fat access are granted." else if(granted.isEmpty())"Not connected yet." else "Some Health Connect access is granted."}catch(e:Exception){status="Could not check Health Connect access: ${e.message}"}}
 Panel("Health Connect"){Text(status);if(available){Button(onClick={status="Opening Health Connect permissions…";runCatching{launcher.launch(routineTrackerHealthPermissions)}.onFailure{status="Could not open Health Connect: ${it.message}"}}){Text("Connect to Health Connect")};TextButton(onClick={runCatching{ctx.startActivity(settingsIntent)}.onFailure{status="Could not open Health Connect settings: ${it.message}"}}){Text("Health Connect settings")}}}
}
@Composable internal fun ActivityPanel(from:LocalDate,through:LocalDate,today:LocalDate,activityDao:ActivityDao){
 val ctx=LocalContext.current;val prefs=ctx.getSharedPreferences("step_cache",0);val available=remember{HealthConnectClient.getSdkStatus(ctx)==HealthConnectClient.SDK_AVAILABLE};val manualEntries by activityDao.entries().collectAsState(initial=emptyList());val manualByDay=remember(manualEntries){manualEntries.associate{it.day to it.steps}};var showManual by remember{mutableStateOf(false)};var refresh by remember{mutableIntStateOf(0)};var status by remember{mutableStateOf("Not connected")};var counts by remember{mutableStateOf<Map<LocalDate,Long>>(emptyMap())};var todayCount by remember{mutableStateOf<Long?>(null)}
 LaunchedEffect(from,through,refresh,manualEntries){
 val days=generateSequence(from){it.plusDays(1)}.takeWhile{it<=through}.toList();fun cached(d:LocalDate)=if(prefs.contains(d.toString()))prefs.getLong(d.toString(),0) else null
 val manualInRange=manualByDay.filterKeys{it>=from.toString()&&it<=through.toString()}.mapKeys{LocalDate.parse(it.key)};counts=days.mapNotNull{d->cached(d)?.let{d to it}}.toMap()+manualInRange;todayCount=manualByDay[today.toString()]?:cached(today)
 if(!available){status="Health Connect unavailable; showing cached data";return@LaunchedEffect}
 try{val client=HealthConnectClient.getOrCreate(ctx);if(stepPermission !in client.permissionController.getGrantedPermissions()){status="Permission needed; showing cached data";return@LaunchedEffect};status="Refreshing Samsung Health steps";val zone=ZoneId.systemDefault();val updated=counts.toMutableMap();var daysWithData=0;for(d in (days+today).distinct()) {if(d.atStartOfDay(zone).toInstant()>=Instant.now())continue;val result=client.aggregate(AggregateRequest(metrics=setOf(StepsRecord.COUNT_TOTAL),timeRangeFilter=TimeRangeFilter.between(d.atStartOfDay(zone).toInstant(),minOf(d.plusDays(1).atStartOfDay(zone).toInstant(),Instant.now())),dataOriginFilter=setOf(DataOrigin("com.sec.android.app.shealth"))));val n=result[StepsRecord.COUNT_TOTAL];if(n!=null){daysWithData++;prefs.edit().putLong(d.toString(),n).apply();if(d in days&&d.toString() !in manualByDay)updated[d]=n;if(d==today&&d.toString() !in manualByDay)todayCount=n}};counts=updated;status=if(daysWithData>0)"Samsung Health steps loaded for $daysWithData day(s)" else if(manualInRange.isNotEmpty())"Showing manual step logs; no Samsung Health steps found for this period" else "No Samsung Health step data found in Health Connect. Enable Steps sharing in Samsung Health, then refresh."}catch(e:CancellationException){throw e}catch(e:Exception){status="Sync incomplete; cached data shown (${e.message})"}
 }
 Panel("Activity statistics"){Text(status);Text("Today's steps: ${todayCount?.toString()?:"--"}",style=MaterialTheme.typography.headlineSmall);Row{TextButton(onClick={refresh++}){Text("Refresh")}};OutlinedButton(onClick={showManual=true}){Text("Log steps manually")};Text("Total: ${counts.values.sum()}");Text("Daily average (recorded days): ${if(counts.isEmpty())"--" else counts.values.average().toLong().toString()}");Text("Highest day: ${counts.values.maxOrNull()?:"--"}");Trend(generateSequence(from){it.plusDays(1)}.takeWhile{it<=through}.map{counts[it]?.toFloat()}.toList(),true);Text("A manual total replaces Health Connect for that day.");Text("Missing data is not counted as zero. Historical access depends on Health Connect permissions.")}
 if(showManual)ManualStepsDialog(today,manualByDay,activityDao){showManual=false}
}

@Composable private fun ManualStepsDialog(today:LocalDate,manualByDay:Map<String,Long>,activityDao:ActivityDao,onDismiss:()->Unit){
 val scope=rememberCoroutineScope();var day by remember{mutableStateOf(today.toString())};var stepsText by remember{mutableStateOf(manualByDay[today.toString()]?.toString()?:"")};val parsed=runCatching{LocalDate.parse(day)}.getOrNull();val steps=stepsText.toLongOrNull();val valid=parsed!=null&&parsed<=today&&steps!=null&&steps in 0..200000L
 AlertDialog(onDismissRequest=onDismiss,title={Text("Log daily steps")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(day,{day=it;stepsText=manualByDay[it]?.toString()?:""},label={Text("Date (YYYY-MM-DD)")},singleLine=true);OutlinedTextField(stepsText,{stepsText=it.filter(Char::isDigit).take(6)},label={Text("Total steps")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true);Text("This manual total replaces Health Connect for that day.")}},confirmButton={TextButton(enabled=valid,onClick={scope.launch{activityDao.save(ManualStepLog(parsed.toString(),steps!!));onDismiss()}}){Text("Save")}},dismissButton={Row{if(parsed!=null&&manualByDay.containsKey(parsed.toString()))TextButton(onClick={scope.launch{activityDao.delete(ManualStepLog(parsed.toString(),manualByDay.getValue(parsed.toString())));onDismiss()}}){Text("Remove")};TextButton(onClick=onDismiss){Text("Cancel")}}})
}

class HealthPrivacyActivity:android.app.Activity(){override fun onCreate(savedInstanceState:android.os.Bundle?){super.onCreate(savedInstanceState);setContentView(android.widget.TextView(this).apply{setPadding(32,32,32,32);text="Routine Tracker reads Samsung Health steps, weight, and body-fat records only with your permission. Data is stored locally for statistics. You can revoke access in Health Connect or clear app data to remove cached records."})}}
