// 飲酒の表と DAO。純アルコール量は保存の時に計算して確定の値として持つ。
// 休肝日の宣言(sober_day)は補助の記録で、飲酒の記録が無い日は宣言しなくても「飲まない日」。
package io.github.takosasidev.dailymeter.modules.drink

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "drink_record", indices = [Index("day")])
data class DrinkRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val day: String,
    val drinkTypeName: String,
    val volumeMl: Int,
    val abvPercent: Double,
    val pureAlcoholGrams: Double,
    /** 円 */
    val cost: Int?,
    val location: String?,
    val memo: String?,
    val createdAt: Long,
)

/** 種別ごとの、前に入れた度数。次に同じ種別を選んだ時の初めの値にする。 */
@Entity(tableName = "drink_type_default")
data class DrinkTypeDefaultEntity(
    @PrimaryKey val name: String,
    val defaultAbvPercent: Double?,
)

@Entity(tableName = "sober_day")
data class SoberDayEntity(
    @PrimaryKey val day: String,
    val note: String?,
)

@Entity(tableName = "drink_settings")
data class DrinkSettingsEntity(
    @PrimaryKey val id: Int = 1,
    /** 利用者が自分で決める週の目安(g)。null なら目安を出さない。 */
    val weeklyGuidelineGrams: Double? = null,
    val soberDayStreakEnabled: Boolean = true,
)

@Dao
interface DrinkDao {
    @Query("SELECT * FROM drink_record ORDER BY day DESC, createdAt DESC")
    fun observeAll(): Flow<List<DrinkRecordEntity>>

    @Query("SELECT * FROM drink_record ORDER BY day DESC, createdAt DESC")
    suspend fun all(): List<DrinkRecordEntity>

    @Query("SELECT * FROM drink_record WHERE id = :id")
    suspend fun byId(id: Long): DrinkRecordEntity?

    @Query("SELECT COUNT(*) FROM drink_record WHERE day >= :day")
    suspend fun countSince(day: String): Int

    @Upsert
    suspend fun put(record: DrinkRecordEntity): Long

    @Delete
    suspend fun delete(record: DrinkRecordEntity)

    @Query("SELECT * FROM drink_type_default")
    fun observeTypeDefaults(): Flow<List<DrinkTypeDefaultEntity>>

    @Upsert
    suspend fun putTypeDefault(row: DrinkTypeDefaultEntity)

    @Query("SELECT * FROM sober_day")
    fun observeSoberDays(): Flow<List<SoberDayEntity>>

    @Query("SELECT * FROM sober_day")
    suspend fun soberDays(): List<SoberDayEntity>

    @Upsert
    suspend fun putSoberDay(row: SoberDayEntity)

    @Query("DELETE FROM sober_day WHERE day = :day")
    suspend fun deleteSoberDay(day: String)

    @Query("SELECT * FROM drink_settings WHERE id = 1")
    fun observeSettings(): Flow<DrinkSettingsEntity?>

    @Query("SELECT * FROM drink_settings WHERE id = 1")
    suspend fun settings(): DrinkSettingsEntity?

    @Upsert
    suspend fun putSettings(settings: DrinkSettingsEntity)
}
