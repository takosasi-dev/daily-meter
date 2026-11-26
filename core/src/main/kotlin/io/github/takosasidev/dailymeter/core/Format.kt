// 画面とウィジェットに出す数字の書き方。単位はここで付ける。
package io.github.takosasidev.dailymeter.core

import java.util.Locale

object Format {
    /** 450 → 「7時間30分」 */
    fun duration(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "${m}分"
            m == 0 -> "${h}時間"
            else -> "${h}時間${m}分"
        }
    }

    /** 1 日の中の分 → 「23:05」 */
    fun clock(minuteOfDay: Int): String =
        String.format(Locale.ROOT, "%02d:%02d", (minuteOfDay / 60) % 24, minuteOfDay % 60)

    fun oneDecimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

    fun grams(value: Double): String = oneDecimal(value) + " g"

    fun percent(ratio: Double): String = oneDecimal(ratio * 100) + "%"

    /** 2.0 → 「2」、0.5 → 「0.5」。数値目標の表示用。 */
    fun number(value: Double): String =
        if (value == Math.floor(value) && Math.abs(value) < 1e9) value.toLong().toString() else oneDecimal(value)
}
