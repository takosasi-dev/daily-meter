// モジュールの名前。DB とバックアップの manifest.json に保存する値なので、既にある名前を変えない。
// 後からモジュールを足すときは、ここに値を足す(仕様書 §9.7)。
package io.github.takosasidev.dailymeter.core.module

enum class ModuleId {
    SLEEP, DRINK, HABIT;

    companion object {
        /** 設定の「SLEEP,HABIT」のような文字列から読む。知らない名前は捨てる。 */
        fun parseSet(text: String?): Set<ModuleId> =
            text.orEmpty().split(",").mapNotNull { name -> entries.find { it.name == name.trim() } }.toSet()

        fun encodeSet(ids: Set<ModuleId>): String = entries.filter { it in ids }.joinToString(",") { it.name }
    }
}
