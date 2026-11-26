// 共通の表: アプリの設定(1 行だけ)と、入力の候補。日付は ISO の文字列、日時は epoch ミリ秒で持つ。
// 設定を DataStore でなく DB に置くのは、バックアップを DB のファイル 1 つで済ませるため(D-18)。
package io.github.takosasidev.dailymeter.platform.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.module.ModuleId
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    /** DYNAMIC / MANUAL */
    val themeColorMode: String = "DYNAMIC",
    val manualThemeColor: Int? = null,
    /** SYSTEM / LIGHT / DARK */
    val darkModeMode: String = "SYSTEM",
    val appLockEnabled: Boolean = false,
    val autoBackupEnabled: Boolean = false,
    val autoBackupIntervalDays: Int = 7,
    val autoBackupKeepCount: Int = 5,
    val lastAutoBackupAt: Long? = null,
    val backupTreeUri: String? = null,
    /** java.time.DayOfWeek の名前 */
    val weekStart: String = "MONDAY",
    /** ModuleId の名前をカンマで並べた物。無効にしても表と記録は消さない(D-27)。 */
    val enabledModules: String = "SLEEP,DRINK,HABIT",
) {
    val week: WeekRule get() = WeekRule.parse(weekStart)
    val enabled: Set<ModuleId> get() = ModuleId.parseSet(enabledModules)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observe(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun get(): AppSettingsEntity?

    @Upsert
    suspend fun put(settings: AppSettingsEntity)
}

/** [kind] は `sleep.factor` `drink.type` `drink.location` のどれか(D-28)。 */
@Entity(tableName = "suggestion_history", primaryKeys = ["kind", "text"])
data class SuggestionEntity(
    val kind: String,
    val text: String,
    val useCount: Int,
    val lastUsedAt: Long,
)

@Dao
interface SuggestionDao {
    /** よく使う物、最近使った物の順。 */
    @Query("SELECT text FROM suggestion_history WHERE kind = :kind ORDER BY useCount DESC, lastUsedAt DESC")
    fun observe(kind: String): Flow<List<String>>

    @Query("UPDATE suggestion_history SET useCount = useCount + 1, lastUsedAt = :now WHERE kind = :kind AND text = :text")
    suspend fun bump(kind: String, text: String, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: SuggestionEntity)

    /** 使った候補を数える。初めての文字列なら足す。 */
    @Transaction
    suspend fun touch(kind: String, text: String, now: Long) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (bump(kind, trimmed, now) == 0) insert(SuggestionEntity(kind, trimmed, 1, now))
    }
}
