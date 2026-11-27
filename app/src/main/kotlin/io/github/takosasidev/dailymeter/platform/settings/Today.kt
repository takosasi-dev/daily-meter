// 画面が使う「今日」。アプリで 1 つの値を持ち、睡眠・飲酒・習慣の画面が同じ物を読む。
// 開いたまま 0 時をまたいでも、全部の画面が同時に次の日へ切り替わる(前の日を「今日」として記録しない)。
package io.github.takosasidev.dailymeter.platform.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.takosasidev.dailymeter.core.day.DayRule
import kotlinx.coroutines.delay
import java.time.LocalDate

object Today {
    private val state = mutableStateOf(Clock.today())

    val value: LocalDate get() = state.value

    /** 時計から読み直す。日が変わっていれば、読んでいる画面が描き直される。 */
    fun refresh() {
        state.value = Clock.today()
    }
}

/**
 * 画面で使う今日の日付。画面が見えるようになるたびと、見えている間の 0 時に読み直す。
 * 裏に回っている間は待たない(戻った時に読み直すので、端末が眠って時計の待ちが遅れても日はずれない)。
 */
@Composable
fun rememberToday(): LocalDate {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                Today.refresh()
                // 0 時ちょうどの読み直しが時計の揺れで前の日に当たらないよう、少しだけ遅らせる
                delay(DayRule.untilNextDay(Clock.now(), Clock.zone()).toMillis() + 500)
            }
        }
    }
    return Today.value
}
