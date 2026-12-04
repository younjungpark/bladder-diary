package com.bladderdiary.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "voiding_events")
data class VoidingEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "local_id")
    val localId: String,
    @ColumnInfo(name = "voided_at_epoch_ms")
    val voidedAtEpochMs: Long,
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "memo")
    val memo: String? = null,
    @ColumnInfo(name = "volume_ml")
    val volumeMl: Int? = null,
    @ColumnInfo(name = "urgency")
    val urgency: Int? = null,
    @ColumnInfo(name = "has_incontinence")
    val hasIncontinence: Boolean = false,
    @ColumnInfo(name = "is_nocturia")
    val isNocturia: Boolean = false
)
