package com.tako.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Local-only workspace draft. It is not a published or shared server. */
@Entity(tableName = "community_drafts")
data class CommunityDraftEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val createdAtEpochMillis: Long
)
