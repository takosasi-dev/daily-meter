// ヒートマップの「値 → 段階」。段階の数と境界はモジュールが決め、色もモジュールが持つ。
// 段階 0 は「値が無い日」。
package io.github.takosasidev.dailymeter.core.heat

fun interface HeatScale {
    fun level(value: Double?): Int

    companion object {
        /** 境界の値で区切る。値が無ければ 0、いちばん下の境界より小さければ 1、境界を 1 つ超えるごとに +1。 */
        fun thresholds(vararg bounds: Double): HeatScale = HeatScale { value ->
            if (value == null) 0 else 1 + bounds.count { value >= it }
        }
    }
}
