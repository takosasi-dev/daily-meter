// 睡眠の表と DAO。起床の時刻・睡眠時間・日は、進行中(まだ起きていない)の間だけ null(D-12)。
// 日は起床の時刻の暦日で、保存した後は計算し直さない(D-5)。
package io.github.takosasidev.dailymeter.modules.sleep

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

const val SLEEP_MAIN = "MAIN_SLEEP"
const val SLEEP_NAP = "NAP"

@Entity(tableName = "sleep_record", indices = [Index("day")])
data class SleepRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** MAIN_SLEEP / NAP */
    val sleepType: String,
    val bedTime: Long,
    val wakeTime: Long?,
    val durationMinutes: Int?,
    /** 1〜5 */
    val qualityRating: Int?,
    /** JSON の文字列の配列 */
    val factorTags: String?,
    val memo: String?,
    val createdAt: Long,
    val day: String?,
) {
    val isOngoing: Boolean get() = wakeTime == null
}

@Entity(tableName = "sleep_settings")
data class SleepSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val targetSleepMinutes: Int = 420,
    val bedtimeReminderEnabled: Boolean = false,
    /** HH:mm */
    val bedtimeReminderTime: String? = null,
    val wakeRecordPromptEnabled: Boolean = false,
    /** HH:mm。起床の時刻を推定せず、決めた時刻に鳴らす(D-13)。 */
    val wakeRecordPromptTime: String? = null,
)

@Dao
interface SleepDao {
    @Query("SELECT * FROM sleep_record ORDER BY bedTime DESC")
    fun observeAll(): Flow<List<SleepRecordEntity>>

    @Query("SELECT * FROM sleep_record ORDER BY bedTime DESC")
    suspend fun all(): List<SleepRecordEntity>

    @Query("SELECT * FROM sleep_record WHERE id = :id")
    suspend fun byId(id: Long): SleepRecordEntity?

    /** 進行中の本睡眠。1 件までしか作らない。 */
    @Query("SELECT * FROM sleep_record WHERE wakeTime IS NULL AND sleepType = 'MAIN_SLEEP' ORDER BY bedTime DESC LIMIT 1")
    suspend fun ongoingMain(): SleepRecordEntity?

    @Query("SELECT COUNT(*) FROM sleep_record WHERE wakeTime IS NULL AND sleepType = 'MAIN_SLEEP'")
    suspend fun ongoingMainCount(): Int

    @Query("SELECT COUNT(*) FROM sleep_record WHERE day >= :day OR wakeTime IS NULL")
    suspend fun countSince(day: String): Int

    @Upsert
    suspend fun put(record: SleepRecordEntity): Long

    @Delete
    suspend fun delete(record: SleepRecordEntity)

    @Query("SELECT * FROM sleep_settings WHERE id = 1")
    fun observeSettings(): Flow<SleepSettingsEntity?>

    @Query("SELECT * FROM sleep_settings WHERE id = 1")
    suspend fun settings(): SleepSettingsEntity?

    @Upsert
    suspend fun putSettings(settings: SleepSettingsEntity)
}
