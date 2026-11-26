// 年間の振り返りの 1 頁。共通の画面が、有効なモジュールから頁を受け取って順にめくる(FR-8)。
// 年がまだ終わっていなければ「集計期間(進行中)」と出す。
package io.github.takosasidev.dailymeter.core.annual

import java.time.LocalDate

data class AnnualPage(val title: String, val lines: List<String>)

object AnnualPeriod {
    /** その年のうち、集計に入れる最後の日(今年なら今日まで、過去の年なら 12/31)。 */
    fun lastDay(year: Int, today: LocalDate): LocalDate = minOf(LocalDate.of(year, 12, 31), today)

    fun label(year: Int, today: LocalDate): String =
        if (year >= today.year) "集計期間(進行中): ${year}年1月1日 〜 ${today.monthValue}月${today.dayOfMonth}日" else "${year}年の 1 年間"
}
