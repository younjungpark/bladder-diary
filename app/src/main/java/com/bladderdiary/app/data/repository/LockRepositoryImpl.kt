package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.local.PinStoreDataSource
import com.bladderdiary.app.data.security.PinCrypto
import com.bladderdiary.app.domain.model.LockRepository
import com.bladderdiary.app.domain.model.LockState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import java.security.MessageDigest

class LockRepositoryImpl(
    private val pinStore: PinStoreDataSource,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : LockRepository {
    private val isRuntimeUnlocked = MutableStateFlow(false)

    override fun observeLockState(): Flow<LockState> = combine(
        pinStore.observe(),
        isRuntimeUnlocked
    ) { persisted, isUnlocked ->
        val now = clock()
        val isPinSet = !persisted.pinHash.isNullOrEmpty() && !persisted.pinSalt.isNullOrEmpty()
        val stillLockedUntil = persisted.lockedUntilEpochMs?.takeIf { it > now }
        val failedAttempts = if (persisted.lockedUntilEpochMs != null && stillLockedUntil == null) {
            0
        } else {
            persisted.failedAttempts
        }
        LockState(
            isPinSet = isPinSet,
            isUnlocked = isPinSet && isUnlocked,
            failedAttempts = if (isPinSet) failedAttempts else 0,
            lockedUntilEpochMs = if (isPinSet) stillLockedUntil else null
        )
    }

    override suspend fun setPin(pin: String): Result<Unit> = runCatching {
        require(pin.matches(PIN_REGEX)) { "PIN은 4자리 숫자여야 합니다." }
        val salt = PinCrypto.generateSaltBase64()
        val hash = PinCrypto.hashPinBase64(pin, salt)
        pinStore.savePin(hash, salt)
        isRuntimeUnlocked.value = true
    }

    override suspend fun verifyPin(pin: String): Result<Boolean> = runCatching {
        require(pin.matches(PIN_REGEX)) { "PIN은 4자리 숫자여야 합니다." }
        val stored = pinStore.read()
        val currentHash = stored.pinHash ?: throw IllegalStateException("PIN이 설정되지 않았습니다.")
        val currentSalt = stored.pinSalt ?: throw IllegalStateException("PIN이 설정되지 않았습니다.")
        val now = clock()

        if (stored.lockedUntilEpochMs != null && stored.lockedUntilEpochMs > now) {
            return@runCatching false
        }

        val normalizedAttempts = if (
            stored.lockedUntilEpochMs != null &&
            stored.lockedUntilEpochMs <= now
        ) {
            pinStore.clearFailedAttempts()
            0
        } else {
            stored.failedAttempts
        }

        val inputHash = PinCrypto.hashPinBase64(pin, currentSalt)
        val isValid = MessageDigest.isEqual(inputHash.toByteArray(), currentHash.toByteArray())
        if (isValid) {
            pinStore.clearFailedAttempts()
            isRuntimeUnlocked.value = true
            true
        } else {
            val nextAttempts = normalizedAttempts + 1
            val nextLockedUntil = if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
                now + LOCK_DURATION_MS
            } else {
                null
            }
            pinStore.updateFailedAttempts(nextAttempts, nextLockedUntil)
            isRuntimeUnlocked.value = false
            false
        }
    }

    override suspend fun removePin(): Result<Unit> = runCatching {
        pinStore.clear()
        isRuntimeUnlocked.value = false
    }

    override fun clearRuntimeUnlock() {
        isRuntimeUnlocked.value = false
    }

    companion object {
        private val PIN_REGEX = Regex("^\\d{4}$")
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCK_DURATION_MS = 30_000L
    }
}
