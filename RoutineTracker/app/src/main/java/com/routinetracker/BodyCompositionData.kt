package com.routinetracker
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Entity(tableName="body_measurements")
data class BodyMeasurement(@PrimaryKey val day:String,val weightKg:Double,val muscleKg:Double?,val fat:Double?,val notes:String="")
@Dao interface BodyDao {
 @Query("SELECT * FROM body_measurements ORDER BY day") fun entries():Flow<List<BodyMeasurement>>
 @Upsert suspend fun save(entry:BodyMeasurement)
 @Delete suspend fun delete(entry:BodyMeasurement)
 @Query("DELETE FROM body_measurements") suspend fun clear()
 @Transaction suspend fun replace(entries:List<BodyMeasurement>){clear();entries.forEach{save(it)}}
}
