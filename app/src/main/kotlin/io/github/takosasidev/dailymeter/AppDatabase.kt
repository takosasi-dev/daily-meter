// Room の DB(アプリに 1 つ)。全モジュールの表をここに並べる。マイグレーションの系列も 1 本(D-3)。
// platform の下でなく組み立ての層に置く。@Database がモジュールの表のクラスを参照するので、
// platform に置くと「platform はモジュールを import しない」(INV-6)に反するため。
package io.github.takosasidev.dailymeter

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import io.github.takosasidev.dailymeter.modules.drink.DrinkDao
import io.github.takosasidev.dailymeter.modules.drink.DrinkRecordEntity
import io.github.takosasidev.dailymeter.modules.drink.DrinkSettingsEntity
import io.github.takosasidev.dailymeter.modules.drink.DrinkTypeDefaultEntity
import io.github.takosasidev.dailymeter.modules.drink.SoberDayEntity
import io.github.takosasidev.dailymeter.modules.habit.AchievementEntity
import io.github.takosasidev.dailymeter.modules.habit.CheckInEntity
import io.github.takosasidev.dailymeter.modules.habit.HabitCategoryEntity
import io.github.takosasidev.dailymeter.modules.habit.HabitDao
import io.github.takosasidev.dailymeter.modules.habit.HabitEntity
import io.github.takosasidev.dailymeter.modules.habit.HabitSettingsEntity
import io.github.takosasidev.dailymeter.modules.sleep.SleepDao
import io.github.takosasidev.dailymeter.modules.sleep.SleepRecordEntity
import io.github.takosasidev.dailymeter.modules.sleep.SleepSettingsEntity
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.db.SettingsDao
import io.github.takosasidev.dailymeter.platform.db.SuggestionDao
import io.github.takosasidev.dailymeter.platform.db.SuggestionEntity
import java.io.File

/**
 * 版を上げるときは、Migration を書いて [MIGRATIONS] に足し、schemas の JSON を commit し、
 * MigrationTest にケースを足す(3 つを同じ変更で行う。INV-3)。
 * 記録を黙って消す「破壊的な移行へのフォールバック」は、どのビルドでも使わない(INV-2)。
 */
@Database(
    entities = [
        AppSettingsEntity::class,
        SuggestionEntity::class,
        SleepRecordEntity::class,
        SleepSettingsEntity::class,
        DrinkRecordEntity::class,
        DrinkTypeDefaultEntity::class,
        SoberDayEntity::class,
        DrinkSettingsEntity::class,
        HabitEntity::class,
        HabitCategoryEntity::class,
        CheckInEntity::class,
        AchievementEntity::class,
        HabitSettingsEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun suggestionDao(): SuggestionDao
    abstract fun sleepDao(): SleepDao
    abstract fun drinkDao(): DrinkDao
    abstract fun habitDao(): HabitDao

    companion object {
        const val VERSION = 1
        const val NAME = "dailymeter.db"

        /** 版 1 が最初なので、まだ 1 本も無い。版 2 を作るときに MIGRATION_1_2 をここへ足す。 */
        val MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                // 先行書き込みログ(WAL)を使わない。DB が常に 1 つのファイルにまとまるので、
                // バックアップでそのファイルだけを写せば足りる(付属のファイルを取りこぼさない)。
                .setJournalMode(JournalMode.TRUNCATE)
                .build()
                .also { instance = it }
        }

        fun file(context: Context): File = context.getDatabasePath(NAME)

        /** 読み込みで DB のファイルを差し替える前に閉じる。次に [get] を呼ぶと開き直す。 */
        fun closeAndReset() = synchronized(this) {
            instance?.close()
            instance = null
        }
    }
}
