package com.bairwamatrimony.app.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bairwamatrimony.app.R
import com.bairwamatrimony.app.data.MyProfile
import com.bairwamatrimony.app.data.ProfileRepository
import com.bairwamatrimony.app.data.Supa
import com.bairwamatrimony.app.ui.signin.SignInScreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Top-level router:
 *   not signed in            -> SignInScreen
 *   signed in, no profile    -> onboarding (chat-style, built in the next step)
 *   draft / rejected         -> onboarding (resume)
 *   pending                  -> "under review"
 *   approved                 -> home feed (later)
 */
@Composable
fun AppRoot() {
    if (!Supa.isConfigured) {
        InfoScreen(title = "Setup needed", body = stringResource(R.string.config_missing), showSignOut = false)
        return
    }

    val status by Supa.client.auth.sessionStatus.collectAsStateWithLifecycle()
    when (status) {
        is SessionStatus.Initializing -> LoadingScreen()
        is SessionStatus.Authenticated -> PostLoginGate()
        else -> SignInScreen()   // NotAuthenticated (and any refresh failure) -> sign in again
    }
}

private sealed interface GateState {
    data object Loading : GateState
    data object Error : GateState
    data class Loaded(val profile: MyProfile?) : GateState
}

@Composable
private fun PostLoginGate() {
    var state by remember { mutableStateOf<GateState>(GateState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        state = GateState.Loading
        state = try {
            GateState.Loaded(ProfileRepository.loadMine())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Gate", "Failed to load profile", e)
            GateState.Error
        }
    }

    when (val s = state) {
        GateState.Loading -> LoadingScreen()
        GateState.Error -> InfoScreen(
            title = stringResource(R.string.load_error_title),
            body = stringResource(R.string.error_network),
            primaryActionLabel = stringResource(R.string.retry),
            onPrimaryAction = { attempt++ }
        )
        is GateState.Loaded -> when (s.profile?.status) {
            null, "draft", "rejected" -> WelcomePlaceholder()
            "pending" -> InfoScreen(
                title = stringResource(R.string.under_review_title),
                body = stringResource(R.string.under_review_body)
            )
            "approved" -> InfoScreen(
                title = stringResource(R.string.home_placeholder_title),
                body = stringResource(R.string.home_placeholder_body)
            )
            else -> InfoScreen(
                title = stringResource(R.string.profile_hidden_title),
                body = stringResource(R.string.profile_hidden_body)
            )
        }
    }
}

/** Proves we captured the Google name + email. Replaced by the chat onboarding next. */
@Composable
private fun WelcomePlaceholder() {
    val name = ProfileRepository.googleDisplayName() ?: ""
    val email = ProfileRepository.email() ?: ""
    InfoScreen(
        title = stringResource(R.string.welcome_title, name),
        body = stringResource(R.string.welcome_body, email)
    )
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun InfoScreen(
    title: String,
    body: String,
    showSignOut: Boolean = true,
    primaryActionLabel: String? = null,
    onPrimaryAction: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        LanguageToggle(Modifier.align(Alignment.TopEnd))
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            if (primaryActionLabel != null) {
                Button(onClick = onPrimaryAction) { Text(primaryActionLabel) }
            }
            if (showSignOut) {
                OutlinedButton(onClick = { scope.launch { ProfileRepository.signOut() } }) {
                    Text(stringResource(R.string.sign_out))
                }
            }
        }
    }
}
