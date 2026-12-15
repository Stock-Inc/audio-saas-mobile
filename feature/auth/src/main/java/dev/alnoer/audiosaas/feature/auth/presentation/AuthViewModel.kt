package dev.alnoer.audiosaas.feature.auth.presentation

import android.content.Intent
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.alnoer.audiosaas.feature.auth.domain.repository.AuthRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {
    val authState = authRepository.authState

    private val startingLogin = MutableStateFlow(false)
    val loginInProgress = startingLogin.asStateFlow()

    suspend fun getLoginIntent(): Intent? {
        if (startingLogin.value) return null
        startingLogin.value = true
        try {
            return authRepository.getLoginIntent().also {
                if (it == null) cancelLogin()
            }
        } catch (exception: Exception) {
            cancelLogin()
            throw exception
        }
    }

    fun cancelLogin() { startingLogin.value = false }

    fun processAuthResult(intent: Intent?) {
        if (intent != null) authRepository.onAuthResult(intent)
        cancelLogin()
    }
}
