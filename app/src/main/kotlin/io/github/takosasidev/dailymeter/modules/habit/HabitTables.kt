// 習慣の表と DAO。達成の記録は 1 習慣 × 1 日 = 1 行で、数値目標は同じ行の numericValue に足す(D-15)。
// 外部キーは張らず、習慣を消す時に関係する行を同じトランザクションで消す(参照の実物と同じ考え方)。
package io.github.takosasidev.dailymeter.modules.habit

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

const val GOAL_CHECK_ONLY = "CHECK_ONLY"
const val GOAL_NUMERIC = "NUMERIC"

@Entity(tableName = "habit")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val iconKey: String,
    val colorArgb: Int,
    val categoryId: Long?,
    /** DAILY / WEEKDAYS / TIMES_PER_WEEK / INTERVAL_DAYS */
    val frequencyType: String,
    /** JSON。{"weekdays":[1,3,5]}・{"times":3}・{"interval":2} */
    val frequencyConfig: String,
    /** CHECK_ONLY / NUMERIC */
    val goalType: String,
    val goalTargetValue: Double?,
    val goalUnit: String?,
    val reminderEnabled: Boolean,
    /** JSON の配列。["07:00","21:00"] */
    val reminderTimes: String,
    val streakFreezeAllowedPerMonth: Int = 0,
    val sortOrder: Int,
    val isArchived: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "habit_category")
data class HabitCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sortOrder: Int,
)

@Entity(
    tableName = "check_in",
    indices = [Index(value = ["habitId", "day"], unique = true)],
)
data class CheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val habitId: Long,
    val day: String,
    /** DONE / SKIPPED_FREEZE / MISSED */
    val status: String,
    val numericValue: Double?,
    val memo: String?,
    /** 気分(1〜5)。元の仕様書の表に列が無かったので足した。 */
    val mood: Int?,
    val completedAt: Long?,
)

@Entity(tableName = "achievement", indices = [Index("habitId")])
data class AchievementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val habitId: Long,
    /** STREAK_7 / STREAK_30 / STREAK_100 / STREAK_365 */
    val milestoneType: String,
    val achievedAt: Long,
)

@Entity(tableName = "habit_settings")
data class HabitSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val celebrationEnabled: Boolean = true,
)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habit ORDER BY sortOrder, id")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit ORDER BY sortOrder, id")
    suspend fun habits(): List<HabitEntity>

    @Query("SELECT * FROM habit WHERE id = :id")
    suspend fun habit(id: Long): HabitEntity?

    @Upsert
    suspend fun putHabit(habit: HabitEntity): Long

    @Query("UPDATE habit SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Int)

    @Transaction
    suspend fun reorder(idsInOrder: List<Long>) {
        idsInOrder.forEachIndexed { index, id -> setSortOrder(id, index) }
    }

    @Query("DELETE FROM habit WHERE id = :id")
    suspend fun deleteHabitRow(id: Long)

    @Query("DELETE FROM check_in WHERE habitId = :habitId")
    suspend fun deleteCheckInsOf(habitId: Long)

    @Query("DELETE FROM achievement WHERE habitId = :habitId")
    suspend fun deleteAchievementsOf(habitId: Long)

    /** 習慣と、その達成の記録・バッジをまとめて消す。 */
    @Transaction
    suspend fun deleteHabit(id: Long) {
        deleteCheckInsOf(id)
        deleteAchievementsOf(id)
        deleteHabitRow(id)
    }

    @Query("SELECT * FROM habit_category ORDER BY sortOrder, id")
    fun observeCategories(): Flow<List<HabitCategoryEntity>>

    @Upsert
    suspend fun putCategory(category: HabitCategoryEntity): Long

    @Query("DELETE FROM habit_category WHERE id = :id")
    suspend fun deleteCategoryRow(id: Long)

    @Query("UPDATE habit SET categoryId = NULL WHERE categoryId = :id")
    suspend fun clearCategory(id: Long)

    /** カテゴリを消し、入っていた習慣は「未分類」にする。 */
    @Transaction
    suspend fun deleteCategory(id: Long) {
        clearCategory(id)
        deleteCategoryRow(id)
    }

    @Query("SELECT * FROM check_in")
    fun observeCheckIns(): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM check_in")
    suspend fun checkIns(): List<CheckInEntity>

    @Query("SELECT * FROM check_in WHERE habitId = :habitId")
    suspend fun checkInsOf(habitId: Long): List<CheckInEntity>

    @Query("SELECT * FROM check_in WHERE habitId = :habitId AND day = :day")
    suspend fun checkIn(habitId: Long, day: String): CheckInEntity?

    @Query("SELECT COUNT(*) FROM check_in WHERE day >= :day")
    suspend fun countSince(day: String): Int

    @Upsert
    suspend fun putCheckIn(checkIn: CheckInEntity): Long

    @Query("DELETE FROM check_in WHERE habitId = :habitId AND day = :day")
    suspend fun deleteCheckIn(habitId: Long, day: String)

    @Query("SELECT * FROM achievement ORDER BY achievedAt DESC")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievement WHERE habitId = :habitId")
    suspend fun achievementsOf(habitId: Long): List<AchievementEntity>

    @Upsert
    suspend fun putAchievement(achievement: AchievementEntity)

    @Query("SELECT * FROM habit_settings WHERE id = 1")
    fun observeSettings(): Flow<HabitSettingsEntity?>

    @Query("SELECT * FROM habit_settings WHERE id = 1")
    suspend fun settings(): HabitSettingsEntity?

    @Upsert
    suspend fun putSettings(settings: HabitSettingsEntity)
}
