package com.omnidoc.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [InkStrokeEntity::class],
    version = 1,
    exportSchema = false
)
abstract class OmniDocDatabase : RoomDatabase() {
    abstract fun inkStrokeDao(): InkStrokeDao
}
