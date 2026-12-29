package com.routinetracker
import android.content.Context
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
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.time.*
import kotlinx.coroutines.CancellationException

private val stepPermission=HealthPermission.getReadPermission(StepsRecord::class)
@Composable internal fun ActivityPanel(from:LocalDate,through:LocalDate,today:LocalDate){
 val ctx=LocalContext.current;val prefs=ctx.getSharedPreferences("step_cache",0);val available=remember{HealthConnectClient.getSdkStatus(ctx)==HealthConnectClient.SDK_AVAILABLE};var refresh by remember{mutableIntStateOf(0)};var status by remember{mutableStateOf("Not connected")};var requestFeedback by remember{mutableStateOf<String?>(null)};var counts by remember{mutableStateOf<Map<LocalDate,Long>>(emptyMap())};var todayCount by remember{mutableStateOf<Long?>(null)}
 val settingsIntent=remember{Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")}
 val launcher=rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()){granted->requestFeedback=if(stepPermission in granted)"Step access granted. Refreshing data…" else "Step access was not granted. Use Health Connect settings to allow access.";refresh++}
 LaunchedEffect(from,through,refresh){
 val days=generateSequence(from){it.plusDays(1)}.takeWhile{it<=through}.toList();fun cached(d:LocalDate)=if(prefs.contains(d.toString()))prefs.getLong(d.toString(),0) else null
 counts=days.mapNotNull{d->cached(d)?.let{d to it}}.toMap();todayCount=cached(today)
 if(!available){status="Health Connect unavailable; showing cached data";return@LaunchedEffect}
 try{val client=HealthConnectClient.getOrCreate(ctx);if(stepPermission !in client.permissionController.getGrantedPermissions()){status="Permission needed; showing cached data";return@LaunchedEffect};status="Refreshing Samsung Health steps";val zone=ZoneId.systemDefault();val updated=counts.toMutableMap();for(d in (days+today).distinct()) {if(d.atStartOfDay(zone).toInstant()>=Instant.now())continue;val result=client.aggregate(AggregateRequest(metrics=setOf(StepsRecord.COUNT_TOTAL),timeRangeFilter=TimeRangeFilter.between(d.atStartOfDay(zone).toInstant(),minOf(d.plusDays(1).atStartOfDay(zone).toInstant(),Instant.now())),dataOriginFilter=setOf(DataOrigin("com.sec.android.app.shealth"))));val n=result[StepsRecord.COUNT_TOTAL];if(n!=null){prefs.edit().putLong(d.toString(),n).apply();if(d in days)updated[d]=n;if(d==today)todayCount=n}};counts=updated;status="Samsung Health via Health Connect"}catch(e:CancellationException){throw e}catch(e:Exception){status="Sync incomplete; cached data shown (${e.message})"}
 }
 Panel("Activity statistics"){Text(requestFeedback?:status);Text("Today's steps: ${todayCount?.toString()?:"--"}",style=MaterialTheme.typography.headlineSmall);Row{if(available)Button(onClick={requestFeedback=null;try{launcher.launch(setOf(stepPermission))}catch(e:Exception){requestFeedback="Could not open Health Connect: ${e.message}"}}){Text("Connect")};TextButton(onClick={refresh++}){Text("Refresh")}};if(available)TextButton(onClick={runCatching{ctx.startActivity(settingsIntent)}.onFailure{requestFeedback="Could not open Health Connect settings: ${it.message}"}}){Text("Health Connect settings")};Text("Total: ${counts.values.sum()}");Text("Daily average (recorded days): ${if(counts.isEmpty())"--" else counts.values.average().toLong().toString()}");Text("Highest day: ${counts.values.maxOrNull()?:"--"}");Trend(generateSequence(from){it.plusDays(1)}.takeWhile{it<=through}.map{counts[it]?.toFloat()}.toList(),true);Text("Missing data is not counted as zero. Historical access depends on Health Connect permissions.")}
}

class HealthPrivacyActivity:android.app.Activity(){override fun onCreate(savedInstanceState:android.os.Bundle?){super.onCreate(savedInstanceState);setContentView(android.widget.TextView(this).apply{setPadding(32,32,32,32);text="Routine Tracker reads Samsung Health steps only with your permission. Steps are cached locally for statistics and never used for routine completion. You can revoke access in Health Connect or clear app data to remove cached records."})}}
