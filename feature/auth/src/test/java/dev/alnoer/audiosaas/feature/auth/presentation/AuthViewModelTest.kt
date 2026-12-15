package dev.alnoer.audiosaas.feature.auth.presentation

import android.content.Intent
import dev.alnoer.audiosaas.feature.auth.domain.model.AuthState
import dev.alnoer.audiosaas.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AuthViewModelTest {
    @Test
    fun discoveryDisablesLoginAndRejectsDuplicateStarts() = runBlocking {
        val gate = CompletableDeferred<Intent?>()
        var calls = 0
        val repository = object : AuthRepository {
            override val authState = MutableStateFlow<AuthState>(AuthState.NotStarted)
            override suspend fun getLoginIntent(): Intent? {
                calls++
                return gate.await()
            }
            override fun onAuthResult(intent: Intent) = Unit
        }
        val model = AuthViewModel(repository)
        val discovery = async(start = CoroutineStart.UNDISPATCHED) { model.getLoginIntent() }
        assertTrue(model.loginInProgress.value)
        assertNull(model.getLoginIntent())
        assertEquals(1, calls)
        gate.complete(null)
        discovery.await()
        assertFalse(model.loginInProgress.value)
        model.processAuthResult(null)
        assertFalse(model.loginInProgress.value)
    }

    @Test
    fun cancelledDiscoveryEnablesRetry() = runBlocking {
        val gate = CompletableDeferred<Intent?>()
        val repository = object : AuthRepository {
            override val authState = MutableStateFlow<AuthState>(AuthState.NotStarted)
            override suspend fun getLoginIntent(): Intent? = gate.await()
            override fun onAuthResult(intent: Intent) = Unit
        }
        val model = AuthViewModel(repository)
        val discovery = async(start = CoroutineStart.UNDISPATCHED) { model.getLoginIntent() }
        discovery.cancel()
        discovery.join()
        assertFalse(model.loginInProgress.value)
    }
}
