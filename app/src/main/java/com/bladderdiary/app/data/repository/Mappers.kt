package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.local.VoidingEventEntity
import com.bladderdiary.app.domain.model.VoidingEvent

fun VoidingEventEntity.toDomain(): VoidingEvent = VoidingEvent(
    localId = localId,
    voidedAtEpochMs = voidedAtEpochMs,
    localDate = localDate,
    isDeleted = isDeleted,
    updatedAtEpochMs = updatedAtEpochMs,
    memo = memo,
    volumeMl = volumeMl,
    urgency = urgency,
    hasIncontinence = hasIncontinence,
    isNocturia = isNocturia
)
