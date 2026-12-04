package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.local.PinStoreDataSource
import com.bladderdiary.app.data.local.PinStoredState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRepositoryImplTest {
    @Test
    fun `PIN 설정 후 검증 성공 시 잠금 해제 상태가 된다`() = runTest {
        val store = FakePinStore()
        val repo = LockRepositoryImpl(store)

        repo.setPin("1234")
        repo.clearRuntimeUnlock()
        val result = repo.verifyPin("1234")

        assertTrue(result.getOrThrow())
        assertTrue(repo.observeLockState().first().isUnlocked)
    }

    @Test
    fun `앱을 다시 시작하면 저장된 PIN이 있어도 잠긴 상태로 시작한다`() = runTest {
        val store = FakePinStore()
        LockRepositoryImpl(store).setPin("1234")

        val restarted = LockRepositoryImpl(store)
        val state = restarted.observeLockState().first()

        assertTrue(state.isPinSet)
        assertFalse(state.isUnlocked)
    }

    @Test
    fun `오입력 5회면 잠금된다`() = runTest {
        val store = FakePinStore()
        val repo = LockRepositoryImpl(store)
        repo.setPin("1234")

        repeat(5) {
            repo.verifyPin("0000")
        }

        val state = repo.observeLockState().first()
        assertTrue(state.lockedUntilEpochMs != null)
        assertFalse(state.isUnlocked)
    }

    @Test
    fun `잠금 만료 후 올바른 PIN이면 다시 통과한다`() = runTest {
        val store = FakePinStore()
        val repo = LockRepositoryImpl(store)
        repo.setPin("1234")
        store.updateFailedAttempts(
            failedAttempts = 5,
            lockedUntilEpochMs = System.currentTimeMillis() - 1_000
        )

        val result = repo.verifyPin("1234")

        assertTrue(result.getOrThrow())
        assertEquals(0, store.read().failedAttempts)
    }

    @Test
    fun `PIN 해제 시 저장 PIN이 삭제된다`() = runTest {
        val store = FakePinStore()
        val repo = LockRepositoryImpl(store)
        repo.setPin("1234")

        repo.removePin().getOrThrow()

        val stored = store.read()
        assertNull(stored.pinHash)
        assertNull(stored.pinSalt)
        assertFalse(repo.observeLockState().first().isPinSet)
    }
}

private class FakePinStore : PinStoreDataSource {
    private val state = MutableStateFlow(PinStoredState())

    override fun observe(): Flow<PinStoredState> = state

    override suspend fun read(): PinStoredState = state.value

    override suspend fun savePin(pinHash: String, pinSalt: String) {
        state.value = PinStoredState(pinHash = pinHash, pinSalt = pinSalt)
    }

    override suspend fun updateFailedAttempts(failedAttempts: Int, lockedUntilEpochMs: Long?) {
        state.value = state.value.copy(
            failedAttempts = failedAttempts,
            lockedUntilEpochMs = lockedUntilEpochMs
        )
    }

    override suspend fun clearFailedAttempts() {
        state.value = state.value.copy(failedAttempts = 0, lockedUntilEpochMs = null)
    }

    override suspend fun clear() {
        state.value = PinStoredState()
    }
}
