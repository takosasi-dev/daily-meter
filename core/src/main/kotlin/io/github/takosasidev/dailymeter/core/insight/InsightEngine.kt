// ルールで作る「傾向の文」。件数が最小の件数に満たないルールは評価せず、蓄積中の案内を返す。
// 生成 AI も外部の API も使わない。文は各モジュールがテンプレートで作る。診断や断定はしない。
package io.github.takosasidev.dailymeter.core.insight

/** [isPlaceholder] が true なら、傾向ではなく「まだ出せない」という案内。 */
data class Insight(val text: String, val isPlaceholder: Boolean = false)

/** [sampleCount] はこのルールが元にした記録の件数。[evaluate] は言える傾向が無ければ null を返す。 */
class InsightRule(val sampleCount: Int, val evaluate: () -> String?)

class InsightEngine(private val minSamples: Int) {
    fun run(rules: List<InsightRule>): List<Insight> {
        val ready = rules.filter { it.sampleCount >= minSamples }
        if (ready.isEmpty()) return listOf(Insight(ACCUMULATING, isPlaceholder = true))
        return ready.mapNotNull { it.evaluate() }.map { Insight(it) }
    }

    companion object {
        const val ACCUMULATING = "データが十分に蓄積されたら傾向が表示されます"
    }
}
