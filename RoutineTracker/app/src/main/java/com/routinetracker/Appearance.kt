package com.routinetracker

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal val accentOptions = linkedMapOf(
 "Green" to (Color(0xFF34D399) to Color(0xFF087F5B)),
 "Blue" to (Color(0xFF38BDF8) to Color(0xFF075985)),
 "Red" to (Color(0xFFF87171) to Color(0xFFB91C1C)),
 "Yellow" to (Color(0xFFFACC15) to Color(0xFF854D0E)),
 "Orange" to (Color(0xFFFB923C) to Color(0xFFC2410C))
)
internal fun trackerColors(name:String,dark:Boolean):ColorScheme {
 val pair=accentOptions[name] ?: accentOptions.getValue("Green")
 val primary=if(dark) pair.first else pair.second
 val container=if(dark) androidx.compose.ui.graphics.lerp(Color(0xFF10141E),pair.first,0.30f) else androidx.compose.ui.graphics.lerp(Color.White,pair.first,0.28f)
 val foreground=if(dark) Color.White else Color(0xFF17202A)
 val base=if(dark) darkColorScheme() else lightColorScheme()
 return base.copy(primary=primary,onPrimary=if(dark) Color(0xFF10141E) else Color.White,primaryContainer=container,onPrimaryContainer=foreground,secondary=primary,secondaryContainer=container,onSecondaryContainer=foreground,tertiaryContainer=if(dark) Color(0xFF604A20) else Color(0xFFFFE2A8),onTertiaryContainer=foreground)
}
private val routineIcons: Map<String,ImageVector> = linkedMapOf(
 "check" to Icons.Filled.CheckCircle, "water" to Icons.Filled.WaterDrop,
 "gym" to Icons.Filled.FitnessCenter, "medicine" to Icons.Filled.Medication,
 "book" to Icons.Filled.MenuBook, "pets" to Icons.Filled.Pets,
 "walk" to Icons.Filled.DirectionsWalk, "moon" to Icons.Filled.Bedtime,
 "coffee" to Icons.Filled.Coffee, "sun" to Icons.Filled.WbSunny,
 "heart" to Icons.Filled.Favorite, "bike" to Icons.Filled.DirectionsBike,
 "food" to Icons.Filled.Restaurant, "brush" to Icons.Filled.Brush,
 "laundry" to Icons.Filled.LocalLaundryService, "work" to Icons.Filled.Work,
 "calendar" to Icons.Filled.CalendarMonth, "music" to Icons.Filled.MusicNote,
 "wallet" to Icons.Filled.AccountBalanceWallet, "leaf" to Icons.Filled.Eco,
 "alarm" to Icons.Filled.Alarm, "home" to Icons.Filled.Home,
 "mind" to Icons.Filled.SelfImprovement, "star" to Icons.Filled.Star,
 "bed" to Icons.Filled.Bed, "shopping" to Icons.Filled.ShoppingCart,
 "fire" to Icons.Filled.LocalFireDepartment, "headphones" to Icons.Filled.Headphones
)
internal fun routineIcon(key:String):ImageVector = routineIcons[key] ?: Icons.Filled.CheckCircle
@Composable internal fun RoutineIconPicker(selected:String,onSelect:(String)->Unit) {
 routineIcons.keys.chunked(5).forEach { group ->
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
   group.forEach { key ->
    FilledIconToggleButton(checked=selected==key,onCheckedChange={onSelect(key)},modifier=Modifier.weight(1f).height(48.dp),colors=IconButtonDefaults.filledIconToggleButtonColors(containerColor=MaterialTheme.colorScheme.surfaceVariant,contentColor=MaterialTheme.colorScheme.onSurfaceVariant,checkedContainerColor=MaterialTheme.colorScheme.primary,checkedContentColor=MaterialTheme.colorScheme.onPrimary)) {
     Icon(routineIcon(key),contentDescription=key,modifier=Modifier.size(22.dp))
    }
   }
   repeat(5-group.size){Spacer(Modifier.weight(1f))}
  }
 }
}
