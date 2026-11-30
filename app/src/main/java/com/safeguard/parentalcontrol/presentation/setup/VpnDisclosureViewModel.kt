package com.safeguard.parentalcontrol.presentation.setup

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safeguard.parentalcontrol.service.ContentFilterVpnService
import com.safeguard.parentalcontrol.util.PreferencesManager
import com.safeguard.parentalcontrol.util.VpnConsentGate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * UI state of the Safe Browsing (VPN) disclosure.
 *
 * Declared here rather than in its own file: three fields, one screen (plan.md Complexity Tracking).
 */
data class VpnDisclosureUiState(
    /** Where the disclosure was opened from: setup, app_start or notification. */
    val origin: String = "",
    /** The VPN consent flag was already true when the screen opened. */
    val alreadyAccepted: Boolean = false,
    /** Android's VPN dialog is up; both buttons are disabled meanwhile. */
    val isLaunchingVpnDialog: Boolean = false
)

/** One-shot effects the screen must perform. */
sealed class VpnDisclosureEvent {
    /** Show Android's system VPN dialog (the intent from [VpnService.prepare]). */
    data class LaunchVpnDialog(val intent: Intent) : VpnDisclosureEvent()

    /** The disclosure is finished; leave the screen. */
    data object Done : VpnDisclosureEvent()
}

/**
 * In-memory state of the disclosure for the current UI session (research R4).
 *
 * [dismissed]: "Not now" was tapped since the app's UI was last opened fresh. It suppresses the
 * app-open disclosure until the next fresh launch; `MainActivity.onCreate` resets it when
 * `savedInstanceState == null`, because the monitoring service keeps the process alive.
 *
 * [notificationRequestPending]: an approval-notification tap is waiting to open the disclosure, so
 * the Splash app-open branch must not open a second copy.
 */
object VpnDisclosureSession {
    @Volatile
    var dismissed: Boolean = false

    /**
     * One-shot request raised by `MainActivity` when the approval notification is tapped, and
     * consumed (reset to false) by the nav graph once it has opened the disclosure.
     */
    val notificationRequest = MutableStateFlow(false)

    val notificationRequestPending: Boolean
        get() = notificationRequest.value
}

/**
 * ViewModel of the dedicated Safe Browsing (VPN) disclosure (feature 018).
 *
 * The only place that sets [PreferencesManager.vpnDisclosureAccepted] and the only place that may
 * launch Android's VPN dialog. Contract: specs/018-vpn-consent-disclosure/contracts/vpn-disclosure-route.md
 */
@HiltViewModel
class VpnDisclosureViewModel @Inject constructor(
    application: Application,
    private val preferencesManager: PreferencesManager
) : AndroidViewModel(application) {

    private companion object {
        const val LOG_TAG = "VpnConsent"
    }

    private val _uiState = MutableStateFlow(VpnDisclosureUiState())
    val uiState: StateFlow<VpnDisclosureUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VpnDisclosureEvent>()
    val events: SharedFlow<VpnDisclosureEvent> = _events.asSharedFlow()

    private val context: Context
        get() = getApplication<Application>().applicationContext

    /** Logged once per screen entry (the ViewModel lives as long as the back-stack entry). */
    private var shownLogged = false

    fun onShown(origin: String) {
        _uiState.update {
            it.copy(origin = origin, alreadyAccepted = preferencesManager.vpnDisclosureAccepted)
        }
        if (!shownLogged) {
            shownLogged = true
            Timber.tag(LOG_TAG).d("disclosure_shown origin=%s", origin)
        }
    }

    fun onAgree(origin: String) {
        if (_uiState.value.isLaunchingVpnDialog) return
        val first = !preferencesManager.vpnDisclosureAccepted
        if (first) {
            preferencesManager.vpnDisclosureAccepted = true
        }
        Timber.tag(LOG_TAG).d("accepted origin=%s first=%s", origin, first)
        VpnConsentGate.cancelApprovalNotification(context)

        val prepareIntent = try {
            VpnService.prepare(context)
        } catch (e: Exception) {
            Timber.tag(LOG_TAG).e(e, "vpn_prepare_failed origin=%s", origin)
            emit(VpnDisclosureEvent.Done)
            return
        }
        if (prepareIntent != null) {
            _uiState.update { it.copy(isLaunchingVpnDialog = true) }
            emit(VpnDisclosureEvent.LaunchVpnDialog(prepareIntent))
        } else {
            // OS permission already held: no system dialog needed.
            startVpn()
            emit(VpnDisclosureEvent.Done)
        }
    }

    fun onVpnDialogResult(granted: Boolean) {
        _uiState.update { it.copy(isLaunchingVpnDialog = false) }
        Timber.tag(LOG_TAG).d("vpn_dialog_result granted=%s", granted)
        if (granted) {
            startVpn()
        }
        emit(VpnDisclosureEvent.Done)
    }

    fun onNotNow(origin: String) {
        if (_uiState.value.isLaunchingVpnDialog) return
        Timber.tag(LOG_TAG).d("declined origin=%s", origin)
        VpnDisclosureSession.dismissed = true
        emit(VpnDisclosureEvent.Done)
    }

    /** Mirrors PermissionsSetupViewModel.startVpnService, behind the consent gate. */
    private fun startVpn() {
        if (!VpnConsentGate.allowStart(context, "VpnDisclosureViewModel")) return
        try {
            val intent = Intent(context, ContentFilterVpnService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            preferencesManager.isContentFilteringEnabled = true
            Timber.tag(LOG_TAG).d("vpn_started caller=VpnDisclosureViewModel")
        } catch (e: Exception) {
            Timber.tag(LOG_TAG).e(e, "vpn_start_failed caller=VpnDisclosureViewModel")
        }
    }

    private fun emit(event: VpnDisclosureEvent) {
        viewModelScope.launch { _events.emit(event) }
    }
}
