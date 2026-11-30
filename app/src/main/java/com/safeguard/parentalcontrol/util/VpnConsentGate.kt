package com.safeguard.parentalcontrol.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.SafeGuardApplication
import com.safeguard.parentalcontrol.presentation.MainActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import timber.log.Timber

/**
 * The single gate in front of every Safe Browsing (VPN) start.
 *
 * Google Play's VpnService policy requires a VPN-specific disclosure and explicit consent before
 * the VPN runs. The consent is [PreferencesManager.vpnDisclosureAccepted], set only by the
 * disclosure screen's "Agree & continue". Every code path that starts
 * `ContentFilterVpnService` (setup, sync, boot, restart, the service itself) calls
 * [allowStart] first, so no path can start the VPN without that consent.
 *
 * Reached from workers, receivers and services that are not all Hilt-injected, so it resolves
 * [PreferencesManager] through a Hilt [EntryPoint] instead of constructor injection.
 *
 * Contract: specs/018-vpn-consent-disclosure/contracts/vpn-consent-gate.md
 */
object VpnConsentGate {

    private const val TAG = "VpnConsent"
    private const val APPROVAL_THROTTLE_MS = 24L * 60 * 60 * 1000

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface GateEntryPoint {
        fun preferencesManager(): PreferencesManager
    }

    /**
     * True only if the VPN may start now (equal to [PreferencesManager.shouldRunVpn]).
     * Never throws. On false it logs `start_blocked_no_consent` with the [caller] name.
     */
    fun allowStart(context: Context, caller: String): Boolean {
        return try {
            val prefs = EntryPointAccessors
                .fromApplication(context.applicationContext, GateEntryPoint::class.java)
                .preferencesManager()
            val monitoring = prefs.shouldRunMonitoring
            val accepted = prefs.vpnDisclosureAccepted
            if (decide(monitoring, accepted)) {
                true
            } else {
                Timber.tag(TAG).w(
                    "start_blocked_no_consent caller=%s monitoring=%s accepted=%s filtering=%s",
                    caller, monitoring, accepted, prefs.isContentFilteringEnabled
                )
                maybePostApprovalNotification(context, prefs, caller)
                false
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "gate_error caller=%s", caller)
            false
        }
    }

    /** Pure decision: the VPN may run only with monitoring allowed and VPN consent given. */
    internal fun decide(monitoring: Boolean, accepted: Boolean): Boolean = monitoring && accepted

    /** Pure throttle: at most one approval notification per 24 h. */
    internal fun shouldNotify(now: Long, lastNotifiedAt: Long): Boolean =
        now - lastNotifiedAt >= APPROVAL_THROTTLE_MS

    /**
     * When the parent's policy wants Safe Browsing but this device has no VPN consent, tell the
     * person holding the device once a day with a "Safe Browsing needs approval" notification that
     * opens the disclosure (FR-019). It is never the VPN-active notification: different channel,
     * different icon, not ongoing (FR-020).
     */
    private fun maybePostApprovalNotification(
        context: Context,
        prefs: PreferencesManager,
        caller: String
    ) {
        if (!prefs.isContentFilteringEnabled) return
        val now = System.currentTimeMillis()
        if (!shouldNotify(now, prefs.vpnApprovalNotifiedAt)) {
            Timber.tag(TAG).d("approval_notification_throttled caller=%s", caller)
            return
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            Timber.tag(TAG).d("approval_notification_not_permitted caller=%s", caller)
            return
        }

        val localized = LocaleHelper.localizedContext(context)
        val text = localized.getString(R.string.vpn_approval_notif_text)
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(Constants.EXTRA_NAV_TARGET, Constants.NAV_TARGET_VPN_DISCLOSURE)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            Constants.NOTIFICATION_ID_VPN_APPROVAL,
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, SafeGuardApplication.CHANNEL_MONITORING_SERVICE)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(localized.getString(R.string.vpn_approval_notif_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOngoing(false)
            .build()

        try {
            manager.notify(Constants.NOTIFICATION_ID_VPN_APPROVAL, notification)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS revoked between the check and the post.
            Timber.tag(TAG).d("approval_notification_not_permitted caller=%s", caller)
            return
        }
        prefs.vpnApprovalNotifiedAt = now
        Timber.tag(TAG).d("approval_notification_posted caller=%s", caller)
    }

    /** Take the approval notification down (the disclosure was accepted). */
    fun cancelApprovalNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(Constants.NOTIFICATION_ID_VPN_APPROVAL)
    }
}
