package com.bladderdiary.app.domain.model

const val DEFAULT_URGENCY = 3

data class VoidingEvent(
    val localId: String,
    val userId: String,
    val voidedAtEpochMs: Long,
    val localDate: String,
    val isDeleted: Boolean,
    val syncState: SyncState,
    val updatedAtEpochMs: Long,
    val memo: String? = null,
    val volumeMl: Int? = null,
    val urgency: Int? = null,
    val hasIncontinence: Boolean = false,
    val isNocturia: Boolean = false
)
