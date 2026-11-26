// アプリを更新しても記録が消えないことを守るためのテスト(INV-3)。端末かエミュレーターが要る:
// `gradlew :app:connectedDebugAndroidTest`。版を上げたら「前の版で作って新しい版へ上げる」ケースを 1 本足す。
package io.github.takosasidev.dailymeter

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    /**
     * 版 1 の DB が schemas/ の JSON のとおりに作れて、記録を入れて読めることを確かめる。
     * スキーマの JSON を commit し忘れたり、書き出しが壊れていたりすると、ここで落ちる。
     */
    @Test
    fun version1IsCreatedFromSchema() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO drink_record (day, drinkTypeName, volumeMl, abvPercent, pureAlcoholGrams, cost, location, memo, createdAt) " +
                    "VALUES ('2026-11-25', 'ビール', 500, 5.0, 20.0, NULL, NULL, NULL, 1)",
            )
            db.query("SELECT drinkTypeName, pureAlcoholGrams FROM drink_record").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ビール", c.getString(0))
                assertEquals(20.0, c.getDouble(1), 0.0)
            }
        }
    }

    /**
     * 版 1 から最新まで、全部のマイグレーションを通す。版 1 だけの間は「開けること」の確かめだが、
     * 版 2 以降はここが本番になる(入れた記録が残っていることを見る)。
     */
    @Test
    fun migrateAllTheWayUp() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL("INSERT INTO sober_day (day, note) VALUES ('2026-11-24', NULL)")
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, AppDatabase.VERSION, true, *AppDatabase.MIGRATIONS)
        migrated.query("SELECT day FROM sober_day").use { c ->
            assertTrue("マイグレーションの後に記録が消えている", c.moveToFirst())
            assertEquals("2026-11-24", c.getString(0))
        }
        migrated.close()
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
