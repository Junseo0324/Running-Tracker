package com.devhjs.runningtracker.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RunEntity::class, RunPathEntity::class],
    version = 3,
    autoMigrations = [
        // 1 -> 2: run_path 테이블 추가. 기존 running_table 은 건드리지 않는다.
        AutoMigration(from = 1, to = 2)
    ]
)
abstract class RunningDatabase : RoomDatabase() {

    abstract fun getRunDao(): RunDAO

    companion object {
        // 기존 id, 이미지, run_path 연결을 그대로 두고 새 세션에만 고유 키를 적용한다.
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE running_table ADD COLUMN sessionId TEXT")
                db.execSQL("CREATE UNIQUE INDEX index_running_table_sessionId ON running_table(sessionId)")
            }
        }
    }
}
