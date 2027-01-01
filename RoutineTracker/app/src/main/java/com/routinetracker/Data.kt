package com.routinetracker

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity data class Routine(@PrimaryKey val id: String, val name: String, val start: String, val end: String? = null, val position: Int = 0, @ColumnInfo(defaultValue = "''") val schedule: String = "", @ColumnInfo(defaultValue = "'check'") val icon: String = "check")
@Entity(primaryKeys = ["routineId", "day"]) data class Completion(val routineId: String, val day: String)
@Dao interface RoutineDao {
 @Query("SELECT * FROM Routine ORDER BY position, id") fun routines(): Flow<List<Routine>>
 @Query("SELECT * FROM Completion") fun completions(): Flow<List<Completion>>
 @Upsert suspend fun put(routine: Routine)
 @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun mark(completion: Completion)
 @Delete suspend fun unmark(completion: Completion)
 @Query("DELETE FROM Routine") suspend fun clearRoutines()
 @Query("DELETE FROM Completion") suspend fun clearCompletions()
 @Transaction suspend fun restore(routines: List<Routine>, completions: List<Completion>) { clearCompletions(); clearRoutines(); routines.forEach { put(it) }; completions.forEach { mark(it) } }
}
@Entity(tableName = "manual_steps")
data class ManualStepLog(@PrimaryKey val day: String, val steps: Long)
@Dao interface ActivityDao {
 @Query("SELECT * FROM manual_steps ORDER BY day") fun entries(): Flow<List<ManualStepLog>>
 @Upsert suspend fun save(entry: ManualStepLog)
 @Delete suspend fun delete(entry: ManualStepLog)
 @Query("DELETE FROM manual_steps") suspend fun clear()
 @Transaction suspend fun replace(entries: List<ManualStepLog>) { clear(); entries.forEach { save(it) } }
}
@Database(entities = [Routine::class, Completion::class, BodyMeasurement::class, ManualStepLog::class], version = 5, exportSchema = false)
abstract class RoutineDatabase : RoomDatabase() { abstract fun dao(): RoutineDao; abstract fun bodyDao(): BodyDao; abstract fun activityDao(): ActivityDao }
