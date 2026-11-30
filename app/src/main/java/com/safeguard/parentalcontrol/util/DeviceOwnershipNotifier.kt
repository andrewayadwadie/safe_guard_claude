package com.safeguard.parentalcontrol.util

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.SafeGuardApplication
import com.safeguard.parentalcontrol.presentation.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the person holding the child's phone that this install has to sign in again.
 *
 * There is exactly one situation: the backend has answered that this device's row is
 * deactivated - which is what it does to the previous row when another child account signs in
 * on the same handset - and re-registering did not produce a usable token. Until somebody signs
 * in, nothing authenticated by `X-Device-Token` can be delivered: no alert reaches the parent
 * and no word list updates.
 *
 * It has to be a local notification rather than a parent-side alert, because the very credential
 * an alert would need is the one that is dead. Enforcement of the last known rules carries on
 * underneath regardless; this is about restoring reporting, not about unlocking anything.
 *
 * Posted on the child's own device, so it says what to do and nothing about what is monitored.
 */
@Singleton
class DeviceOwnershipNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /**
     * Post (or refresh) the sign-in-again notice.
     *
     * A fixed notification id, so a condition that is rechecked on every queued alert updates
     * one notification instead of stacking a column of identical ones.
     */
    fun notifyReRegistrationNeeded() {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager == null) {
            DeviceOwnershipPipe.w("notice NOT shown: NotificationManager unavailable")
            return
        }

        val notification = NotificationCompat.Builder(context, SafeGuardApplication.CHANNEL_ALERTS)
            .setContentTitle(getString(R.string.device_reregistration_title))
            .setContentText(getString(R.string.device_reregistration_message))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(getString(R.string.device_reregistration_message))
            )
            .setSmallIcon(R.drawable.ic_shield)
            .setContentIntent(buildOpenAppIntent())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Not auto-cancelled: tapping it opens the app, but dismissing it by accident
            // should not hide a device that still cannot report anything.
            .setAutoCancel(false)
            .setOngoing(false)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
        DeviceOwnershipPipe.w("notice shown: child device must sign in again to be able to report")
    }

    /** Take the notice down once a usable device token exists again. */
    fun clearReRegistrationNotice() {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    private fun buildOpenAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getString(resId: Int): String =
        LocaleHelper.localizedContext(context).getString(resId)

    private companion object {
        /** Stable, so the notice updates in place rather than stacking. */
        const val NOTIFICATION_ID = 9_310
    }
}
