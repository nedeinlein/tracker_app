package com.routinetracker
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import java.time.*
import kotlin.math.roundToInt

@Composable internal fun Panel(title:String, content:@Composable ColumnScope.()->Unit) {
 Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) { Text(title,style=MaterialTheme.typography.titleLarge); content() } }
}
@Composable internal fun Trend(values:List<Float?>, bars:Boolean=false) {
 val color=MaterialTheme.colorScheme.primary; val grid=MaterialTheme.colorScheme.outlineVariant
 val valid=values.filterNotNull(); if(valid.isEmpty()){Text("No data for this period");return}
 val low=if(bars)0f else valid.minOrNull()!!; val high=if(bars)maxOf(1f,valid.maxOrNull()!!) else maxOf(low+1f,valid.maxOrNull()!!)
 Canvas(Modifier.fillMaxWidth().height(140.dp)) {
  repeat(5){i->val y=size.height*i/4;drawLine(grid,Offset(0f,y),Offset(size.width,y))}
  val step=size.width/maxOf(1,values.size); var previous:Offset?=null
  values.forEachIndexed{i,v-> if(v==null){previous=null}else{val y=size.height*(1-(v-low)/(high-low));val x=step*(i+.5f);if(bars)drawRect(color,Offset(x-step*.35f,y),Size(step*.7f,size.height-y))else{previous?.let{drawLine(color,it,Offset(x,y),3.dp.toPx())};drawCircle(color,3.dp.toPx(),Offset(x,y));previous=Offset(x,y)}}}
 }
 Text("Range: %.1f - %.1f".format(valid.minOrNull(),valid.maxOrNull()),style=MaterialTheme.typography.labelSmall)
}
@Composable fun Dashboard(rs:List<Routine>,logs:Set<Completion>,today:LocalDate,bodyDao:BodyDao,activityDao:ActivityDao){
 val prefs=LocalContext.current.getSharedPreferences("dashboard",0)
 var tab by remember{mutableStateOf("Routines")};var period by remember{mutableStateOf("Month")};var offset by remember{mutableIntStateOf(0)}
 var customize by remember{mutableStateOf(false)};val names=listOf("Overview","Trend","Individual routines","Heatmap","Activity","Body")
 val visible=remember{mutableStateListOf<Boolean>().apply{addAll(names.map{prefs.getBoolean(it,true)})}}
 val anchor=when(period){"Week"->today.minusWeeks(offset.toLong());"Year"->today.minusYears(offset.toLong());else->today.minusMonths(offset.toLong())}
 val from=when(period){"Week"->anchor.minusDays((anchor.dayOfWeek.value-1).toLong());"Year"->anchor.withDayOfYear(1);else->anchor.withDayOfMonth(1)}
 val end=when(period){"Week"->from.plusDays(6);"Year"->from.plusYears(1).minusDays(1);else->from.plusMonths(1).minusDays(1)};val through=minOf(end,today)
 val units=remember(rs,logs,through){rs.associateWith{it.units(through,logs)}}
 fun totals(a:LocalDate,b:LocalDate):Pair<Int,Int>{val u=units.values.flatten().filter{it.start in a..b};return u.sumOf{minOf(it.done,it.target)} to u.sumOf{it.target}}
 val (done,target)=totals(from,through);val rate=if(target==0)0f else done.toFloat()/target
 Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
 Row(verticalAlignment=Alignment.CenterVertically){Text("Your progress",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall);TextButton(onClick={customize=!customize}){Text("Customize")}}
 if(customize) Panel("Dashboard sections"){names.forEachIndexed{i,n->Row(verticalAlignment=Alignment.CenterVertically){Checkbox(visible[i],{visible[i]=it;prefs.edit().putBoolean(n,it).apply()});Text(n)}}}
 Row { listOf("Routines","Activity","Body").forEach{n->FilterChip(selected=tab==n,onClick={tab=n},label={Text(n)})} }
 Row { listOf("Week","Month","Year").forEach{n->FilterChip(selected=period==n,onClick={period=n;offset=0},label={Text(n)})} }
 Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={offset++}){Text("Previous")};Text("$from\n$through",Modifier.weight(1f));TextButton(enabled=offset>0,onClick={offset--}){Text("Next")}}
 when(tab){
 "Body"->if(visible[5])BodyPanel(bodyDao,from,through,today)
 "Activity"->if(visible[4])ActivityPanel(from,through,today,activityDao)
 else->{
 if(visible[0])Panel("Overall completion"){
 Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){Box(Modifier.size(100.dp),contentAlignment=Alignment.Center){CircularProgressIndicator(progress={rate},modifier=Modifier.fillMaxSize(),strokeWidth=9.dp);Text(if(target==0)"--" else "${(rate*100).roundToInt()}%")};Column{Text("$done / $target targets");Text("${target-done} remaining");Text("${rs.count{it.streak(through,logs).first>0}} active streaks")}}
 val prev=when(period){"Week"->from.minusWeeks(1);"Year"->from.minusYears(1);else->from.minusMonths(1)};val (pa,pb)=totals(prev,from.minusDays(1));if(pb>0&&target>0)Text("%+.1f percentage points vs previous period".format((rate-pa.toFloat()/pb)*100))
 }
 if(visible[1])Panel("Completion trend") {val buckets=generateSequence(from){if(period=="Year")it.plusMonths(1) else if(period=="Month")it.plusDays(7) else it.plusDays(1)}.takeWhile{it<=through}.toList();Trend(buckets.mapIndexed{i,d->val(a,b)=totals(d,if(i==buckets.lastIndex)through else buckets[i+1].minusDays(1));if(b==0)null else a*100f/b},true);Text("Targets assigned to the interval start; empty buckets have no targets.")}
 if(visible[2])Panel("Individual routines"){rs.forEach{r->var open by remember(r.id){mutableStateOf(false)};val u=units[r].orEmpty().filter{it.start in from..through};val a=u.sumOf{minOf(it.done,it.target)};val b=u.sumOf{it.target};Row(Modifier.fillMaxWidth().clickable{open=!open},verticalAlignment=Alignment.CenterVertically){Icon(routineIcon(r.icon),null);Column(Modifier.weight(1f).padding(8.dp)){Text(r.name);Text(r.summary(through,logs));Text(if(b==0)"No targets" else "$a/$b (${a*100/b}%)")};Text(if(open)"-" else "+")};if(b>0)LinearProgressIndicator(progress={a.toFloat()/b},modifier=Modifier.fillMaxWidth());if(open)Trend(u.map{100f*minOf(it.done,it.target)/it.target},true)}}
 if(visible[3])Panel("Consistency heatmap"){Text("Last 12 weeks ending $through; fixed-day routines only");val first=through.minusDays((through.dayOfWeek.value-1).toLong()).minusWeeks(11);val accent=MaterialTheme.colorScheme.primary;val neutral=MaterialTheme.colorScheme.surfaceVariant;repeat(7){day->Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){repeat(12){week->val d=first.plusWeeks(week.toLong()).plusDays(day.toLong());val due=rs.filter{it.scheduled(d)&&it.rule(d).type=="Days"};val n=due.count{Completion(it.id,d.toString()) in logs};Box(Modifier.weight(1f).aspectRatio(1f).background(if(d>through||due.isEmpty())neutral else accent.copy(alpha=.15f+.85f*n/due.size),MaterialTheme.shapes.extraSmall))}}}}
 }
 }
 }
}
