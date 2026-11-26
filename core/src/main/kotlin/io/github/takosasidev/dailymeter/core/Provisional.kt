// 依頼者がまだ決めていない値(仕様書 §8.6)を仮に置く所。決まったら、ここだけを直す。
// 通知チャネルの重要度は、端末にチャネルを作った後は変えられない(入れ直しが要る)。
package io.github.takosasidev.dailymeter.core

object Provisional {
    enum class ChannelImportance { LOW, DEFAULT, HIGH }

    /** 仮決め: 通知チャネルの重要度(睡眠・習慣)。DEFAULT は音が鳴り、画面の上には出ない。 */
    val SLEEP_CHANNEL_IMPORTANCE = ChannelImportance.DEFAULT
    val HABIT_CHANNEL_IMPORTANCE = ChannelImportance.DEFAULT

    /** 仮決め: インサイトを出し始める最小の件数(睡眠は起床まで閉じた本睡眠の数、習慣は対象になった日の数)。 */
    const val SLEEP_INSIGHT_MIN_SAMPLES = 7
    const val HABIT_INSIGHT_MIN_SAMPLES = 14

    /** 飲酒は元の仕様書の受け入れ基準「記録 3 件未満は案内」をそのまま使う(仮決めではない)。 */
    const val DRINK_INSIGHT_MIN_SAMPLES = 3

    /** 仮決め: この日数のあいだ記録が 1 件も無いモジュールに、設定の画面で「使っていない」と出す(R-5)。 */
    const val DISUSE_PERIOD_DAYS = 30

    /** 連続日数をさかのぼる上限(約 10 年)。無限に回らないための歯止め。 */
    const val STREAK_MAX_DAYS = 3660
}
