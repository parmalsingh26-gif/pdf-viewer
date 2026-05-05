package com.omnidoc.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface InkStrokeDao {
    @Query("SELECT * FROM ink_strokes WHERE documentId = :documentId AND page = :page")
    fun observeByPage(documentId: String, page: Int): Flow<List<InkStrokeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: InkStrokeEntity)
}
