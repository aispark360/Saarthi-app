package com.bairwamatrimony.app.ui.signin

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bairwamatrimony.app.R
import com.bairwamatrimony.app.data.GoogleAuthManager
import com.bairwamatrimony.app.data.SignInResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SignInViewModel : ViewModel() {

    sealed interface UiState {
        data object Idle : UiState
        data object Loading : UiState
        data class Error(@StringRes val message: Int) : UiState
    }

    private val authManager = GoogleAuthManager()
    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** [activityContext] must be an Activity context (Credential Manager shows a bottom sheet). */
    fun signIn(activityContext: Context) {
        if (_state.value is UiState.Loading) return
        _state.value = UiState.Loading
        viewModelScope.launch {
            _state.value = when (val result = authManager.signIn(activityContext)) {
                // On success the session flow in AppRoot switches screens by itself.
                SignInResult.Success, SignInResult.Cancelled -> UiState.Idle
                is SignInResult.Failure -> UiState.Error(
                    when (result.kind) {
                        SignInResult.Failure.Kind.NO_ACCOUNT -> R.string.error_no_account
                        SignInResult.Failure.Kind.NETWORK -> R.string.error_network
                        SignInResult.Failure.Kind.CONFIG -> R.string.error_config
                        SignInResult.Failure.Kind.UNKNOWN -> R.string.error_unknown
                    }
                )
            }
        }
    }
}
