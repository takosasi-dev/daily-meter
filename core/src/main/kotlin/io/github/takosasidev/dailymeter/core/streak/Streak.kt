// 連続日数(ストリーク)。日ごとの判定はモジュールが返し、数え方はここ 1 か所に置く(D-14)。
// 控えめに数える: 確定前(今日)と対象外(フリーズを含む)は連続を切らないが、日数にも数えない。
package io.github.takosasidev.dailymeter.core.streak

import java.time.LocalDate

/** 達成 / 対象外・フリーズ / 未達 / まだ確定しない(今日) */
enum class DayMark { DONE, EXEMPT, MISSED, PENDING }

object Streak {
    /** 今日からさかのぼって、未達の日に当たるまでの達成の日数。[maxDays] 日より前は見ない。 */
    fun current(today: LocalDate, markOf: (LocalDate) -> DayMark, maxDays: Int): Int {
        var count = 0
        var day = today
        repeat(maxDays) {
            when (markOf(day)) {
                DayMark.DONE -> count++
                DayMark.MISSED -> return count
                DayMark.EXEMPT, DayMark.PENDING -> Unit
            }
            day = day.minusDays(1)
        }
        return count
    }

    /** いちばん長かった連続の日数。[marks] は日付の順でなくてもよい。 */
    fun longest(marks: List<Pair<LocalDate, DayMark>>): Int {
        var best = 0
        var run = 0
        marks.sortedBy { it.first }.forEach { (_, mark) ->
            when (mark) {
                DayMark.DONE -> {
                    run++
                    if (run > best) best = run
                }
                DayMark.MISSED -> run = 0
                DayMark.EXEMPT, DayMark.PENDING -> Unit
            }
        }
        return best
    }
}
