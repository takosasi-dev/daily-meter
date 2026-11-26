// JSON の文字列の配列と整数だけを読み書きする小さな道具。DB の JSON の列と manifest.json に使う。
// shortcut: 入れ子や Unicode エスケープは扱わない。形が増えたら JSON のライブラリを足す。
package io.github.takosasidev.dailymeter.core.text

object MiniJson {
    private val STRING = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")

    fun quote(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    fun encodeStrings(list: List<String>): String = list.joinToString(",", "[", "]") { quote(it) }

    /** 配列の中の文字列を順に返す。null や壊れた文字列は空のリスト。 */
    fun decodeStrings(text: String?): List<String> =
        STRING.findAll(text.orEmpty()).map { unescape(it.groupValues[1]) }.toList()

    /** 文字列の中の整数を順に返す(例: {"weekdays":[1,3,5]} → 1, 3, 5)。 */
    fun ints(text: String?): List<Int> = Regex("\\d+").findAll(text.orEmpty()).mapNotNull { it.value.toIntOrNull() }.toList()

    /** {"key":"value"} の value。無ければ null。 */
    fun stringField(text: String, key: String): String? =
        Regex(Regex.escape(quote(key)) + "\\s*:\\s*" + STRING.pattern).find(text)?.let { unescape(it.groupValues[1]) }

    fun intField(text: String, key: String): Int? =
        Regex(Regex.escape(quote(key)) + "\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull()

    /** {"key":["a","b"]} の配列。無ければ null。 */
    fun stringArrayField(text: String, key: String): List<String>? =
        Regex(Regex.escape(quote(key)) + "\\s*:\\s*\\[([^\\]]*)\\]").find(text)?.let { decodeStrings(it.groupValues[1]) }

    private fun unescape(raw: String): String = raw.replace(Regex("\\\\(.)")) { it.groupValues[1] }
}
