package com.tako.app.feature.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tako.app.data.local.SecureSessionStore
import com.tako.app.data.remote.AuthApi
import com.tako.app.data.remote.AuthApiException
import com.tako.app.data.remote.AuthUser
import com.tako.app.data.remote.RegistrationResult
import com.tako.app.data.remote.PushRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

 data class AuthUiState(
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val user: AuthUser? = null,
    val accessToken: String? = null,
    val verificationEmail: String? = null,
    val loginIdentifier: String? = null,
    val notice: String? = null,
    val error: String? = null
)

class AuthViewModel(
    private val api: AuthApi,
    private val sessions: SecureSessionStore,
    private val appContext: Context
) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    init { viewModelScope.launch { restoreSession() } }

    fun signIn(identifier: String, password: String) = submit {
        try {
            val session = api.login(identifier.trim(), password)
            establish(session.accessToken, session.refreshToken, session.user)
        } catch (error: AuthApiException) {
            if (error.statusCode == 403 && error.message?.contains("Confirme o e-mail", ignoreCase = true) == true) {
                val enteredEmail = identifier.trim().takeIf { it.contains('@') }.orEmpty()
                _state.value = AuthUiState(
                    isLoading = false,
                    verificationEmail = enteredEmail,
                    notice = if (enteredEmail.isEmpty()) "Sua conta precisa confirmar o e-mail. Informe o e-mail usado no cadastro e o código recebido." else "Sua conta ainda precisa confirmar o e-mail. Digite o código que enviamos para este endereço."
                )
            } else throw error
        }
    }

    fun register(name: String, handle: String, email: String, password: String) = submit {
        when (val result = api.register(name.trim(), handle.trim(), email.trim(), password)) {
            is RegistrationResult.Session -> establish(result.value.accessToken, result.value.refreshToken, result.value.user)
            RegistrationResult.NeedsEmailVerification -> _state.value = AuthUiState(
                isLoading = false,
                verificationEmail = email.trim(),
                notice = "Enviamos um código para seu e-mail. Digite-o abaixo para ativar sua conta."
            )
        }
    }

    fun verifyEmail(email: String, code: String) = submit {
        val address = email.trim().ifBlank { _state.value.verificationEmail.orEmpty() }
        if (address.isBlank()) throw IllegalArgumentException("Informe o e-mail usado no cadastro.")
        api.verifyEmail(address, code)
        _state.value = AuthUiState(isLoading = false, loginIdentifier = address, notice = "E-mail confirmado. Agora entre com sua senha.")
    }

    fun resendVerification(email: String) = submit {
        val address = email.trim().ifBlank { _state.value.verificationEmail.orEmpty() }
        if (address.isBlank()) throw IllegalArgumentException("Informe o e-mail usado no cadastro.")
        api.resendVerification(address)
        _state.value = _state.value.copy(isSubmitting = false, notice = "Se a conta ainda aguarda confirmação, enviamos um novo código.", error = null)
    }

    fun logout() {
        if (_state.value.user == null) return
        viewModelScope.launch {
            val tokens = withContext(Dispatchers.IO) { sessions.read() }
            if (tokens != null) {
                runCatching { PushRegistration.unregister(appContext) }
                runCatching { api.logout(tokens.accessToken) }
            }
            withContext(Dispatchers.IO) { sessions.clear() }
            _state.value = AuthUiState(isLoading = false)
        }
    }

    private fun submit(action: suspend () -> Unit) {
        if (_state.value.isSubmitting) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isSubmitting = true, error = null)
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(isSubmitting = false, error = error.toUserMessage())
            }
        }
    }

    private suspend fun establish(accessToken: String, refreshToken: String, user: AuthUser) {
        val saved = withContext(Dispatchers.IO) { sessions.save(accessToken, refreshToken) }
        if (!saved) throw IllegalStateException("Não foi possível salvar a sessão com segurança neste aparelho.")
        val freshProfile = runCatching { api.me(accessToken) }.getOrNull()
        val currentUser = freshProfile?.let(user::mergePartial) ?: user
        _state.value = AuthUiState(isLoading = false, user = currentUser, accessToken = accessToken)
        viewModelScope.launch(Dispatchers.IO) { runCatching { PushRegistration.refresh(appContext, accessToken) } }
    }

    private suspend fun restoreSession() {
        val tokens = withContext(Dispatchers.IO) { sessions.read() }
        if (tokens == null) {
            _state.value = AuthUiState(isLoading = false)
            return
        }
        try {
            _state.value = AuthUiState(isLoading = true)
            var activeAccessToken = tokens.accessToken
            val user = try {
                api.me(tokens.accessToken)
            } catch (expired: AuthApiException) {
                if (expired.statusCode != 401) throw expired
                val refreshed = api.refresh(tokens.refreshToken)
                val saved = withContext(Dispatchers.IO) { sessions.save(refreshed.accessToken, refreshed.refreshToken) }
                if (!saved) throw IllegalStateException("Não foi possível renovar a sessão neste aparelho.")
                activeAccessToken = refreshed.accessToken
                refreshed.user
            }
            _state.value = AuthUiState(isLoading = false, user = user, accessToken = activeAccessToken)
            viewModelScope.launch(Dispatchers.IO) { runCatching { PushRegistration.refresh(appContext, activeAccessToken) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (error is AuthApiException && error.statusCode == 401) {
                withContext(Dispatchers.IO) { sessions.clear() }
                _state.value = AuthUiState(isLoading = false, error = "Sua sessão expirou. Entre novamente.")
            } else {
                _state.value = AuthUiState(isLoading = false, error = error.toUserMessage())
            }
        }
    }

    override fun onCleared() {
        api.close()
        super.onCleared()
    }

    private fun Exception.toUserMessage(): String = when (this) {
        is AuthApiException -> message ?: "Não foi possível autenticar."
        else -> "Não foi possível conectar à API do TAKO. Verifique a conexão e tente novamente."
    }

    class Factory(private val api: AuthApi, private val sessions: SecureSessionStore, private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AuthViewModel::class.java))
            return AuthViewModel(api, sessions, context.applicationContext) as T
        }
    }
}
