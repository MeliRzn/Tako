package com.tako.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CommunityDraftDao {
    @Query("SELECT * FROM community_drafts ORDER BY createdAtEpochMillis DESC")
    fun observeAll(): Flow<List<CommunityDraftEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(draft: CommunityDraftEntity)

    @Query("DELETE FROM community_drafts WHERE id = :id")
    suspend fun deleteById(id: String)
}
