// 飲酒の記録の読み書き。保存の時に純アルコール量を計算して確定の値にし、入力の候補と前回の度数を覚える。
// 飲まない日を数え始める日(使い始めた日)もここで決める。
package io.github.takosasidev.dailymeter.modules.drink

import android.content.Context
import io.github.takosasidev.dailymeter.AppDatabase
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.day.DayRule
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import java.time.Instant
import java.time.LocalDate

const val SUGGEST_DRINK_TYPE = "drink.type"
const val SUGGEST_DRINK_LOCATION = "drink.location"

/** 種別の候補が 1 つも無い時に出す、一般的な名前と度数。 */
val PRESET_DRINK_TYPES: List<Pair<String, Double>> = listOf(
    "ビール" to 5.0, "ハイボール" to 7.0, "チューハイ" to 5.0, "ワイン" to 12.0, "日本酒" to 15.0, "焼酎" to 25.0,
)

fun List<DrinkRecordEntity>.dayGrams(): List<DayValue> = map { DayValue(LocalDate.parse(it.day), it.pureAlcoholGrams) }
fun List<DrinkRecordEntity>.dayCost(): List<DayValue> = mapNotNull { r -> r.cost?.let { DayValue(LocalDate.parse(r.day), it.toDouble()) } }
fun List<DrinkRecordEntity>.drinkDays(): Set<LocalDate> = map { LocalDate.parse(it.day) }.toSet()

object DrinkStore {
    fun dao(context: Context): DrinkDao = AppDatabase.get(context).drinkDao()

    suspend fun settings(context: Context): DrinkSettingsEntity = dao(context).settings() ?: DrinkSettingsEntity()

    /**
     * 飲まない日を数え始める日。アプリを入れた日と、いちばん古い記録(飲酒・休肝日の宣言)の日の、早い方。
     * 入れる前の日まで「飲まなかった日」に数えないため。
     */
    fun startDay(context: Context, records: List<DrinkRecordEntity>, soberDays: List<SoberDayEntity>): LocalDate? {
        val oldest = (records.map { it.day } + soberDays.map { it.day }).minOrNull()?.let(LocalDate::parse)
        return listOfNotNull(installedDay(context), oldest).minOrNull()
    }

    /** 入れた時刻はプロセスの間は変わらないので、1 回だけ聞く(画面は記録が変わるたびに startDay を呼ぶ。パッケージの問い合わせは別のプロセスへの呼び出し)。 */
    @Volatile
    private var installedMillis: Long? = null

    private fun installedDay(context: Context): LocalDate? {
        val millis = installedMillis ?: runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        }.getOrNull()?.also { installedMillis = it }
        return millis?.let { DayRule.dayOf(Instant.ofEpochMilli(it), Clock.zone()) }
    }

    /** 検証は画面の側で済ませてある前提(DrinkCalc.validate)。純アルコール量はここで計算し直す。 */
    suspend fun save(context: Context, record: DrinkRecordEntity) {
        val name = record.drinkTypeName.trim()
        val clean = record.copy(
            drinkTypeName = name,
            pureAlcoholGrams = DrinkCalc.pureAlcoholGrams(record.volumeMl, record.abvPercent),
            location = record.location?.trim()?.ifEmpty { null },
            memo = record.memo?.trim()?.ifEmpty { null },
        )
        val dao = dao(context)
        dao.put(clean)
        dao.putTypeDefault(DrinkTypeDefaultEntity(name, clean.abvPercent))
        SettingsRepo.touchSuggestion(context, SUGGEST_DRINK_TYPE, name)
        clean.location?.let { SettingsRepo.touchSuggestion(context, SUGGEST_DRINK_LOCATION, it) }
        DrinkWidget.refresh(context)
    }

    suspend fun delete(context: Context, record: DrinkRecordEntity) {
        dao(context).delete(record)
        DrinkWidget.refresh(context)
    }

    /** 休肝日として宣言する・取り消す。宣言しなくても、記録の無い日は「飲まない日」。 */
    suspend fun setSober(context: Context, day: LocalDate, declared: Boolean) {
        if (declared) dao(context).putSoberDay(SoberDayEntity(day.toString(), null)) else dao(context).deleteSoberDay(day.toString())
    }

    suspend fun putSettings(context: Context, settings: DrinkSettingsEntity) {
        dao(context).putSettings(settings.copy(id = 1))
        DrinkWidget.refresh(context)
    }
}
