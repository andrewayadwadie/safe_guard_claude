package com.safeguard.parentalcontrol.data.repository

import android.content.Context
import android.os.Build
import com.safeguard.parentalcontrol.BuildConfig
import com.safeguard.parentalcontrol.data.model.*
import com.safeguard.parentalcontrol.data.remote.ApiService
import com.safeguard.parentalcontrol.data.remote.DeviceTokenRejection
import com.safeguard.parentalcontrol.data.remote.NetworkResult
import com.safeguard.parentalcontrol.data.remote.safeApiCall
import com.safeguard.parentalcontrol.util.AppLockPipe
import com.safeguard.parentalcontrol.util.DeviceOwnershipNotifier
import com.safeguard.parentalcontrol.util.DeviceOwnershipPipe
import com.safeguard.parentalcontrol.util.FcmTokenProvider
import com.safeguard.parentalcontrol.util.PreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for device management operations
 */
@Singleton
class DeviceRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiService: ApiService,
    private val preferencesManager: PreferencesManager,
    private val fcmTokenProvider: FcmTokenProvider,
    private val deviceOwnershipNotifier: DeviceOwnershipNotifier
) {
    /** Serialises token recovery so a burst of alerts cannot re-register the device N times. */
    private val deviceTokenMutex = Mutex()

    /** Serialises record reconciliation so a burst of 403s cannot re-register N times. */
    private val deviceRecordMutex = Mutex()

    /**
     * When [reconcileDeviceRecord] last ran. A backend that denies this install for a reason
     * reconciliation cannot mend must not turn every enforcement tick into two more requests.
     */
    private var lastReconcileAtMs = 0L
    private val reconcileCooldownMs = 60 * 1000L

    /**
     * When the last "403 Device is inactive" re-registration ran. A device the backend will not
     * re-register must not turn every queued alert into another `POST /devices`.
     */
    private var lastInactiveRecoveryAtMs = 0L
    private val inactiveRecoveryCooldownMs = 60 * 1000L

    /**
     * True while a recovery registration is in flight.
     *
     * Both recovery paths end in `registerDevice`, so a 403 raised by one of them must not be
     * able to start the other. The mutexes alone would not prevent that - they serialise
     * callers, they do not stop reentry from a different path - hence an explicit flag.
     */
    @Volatile
    private var recoveryInProgress = false

    /**
     * Register this device with the backend
     */
    suspend fun registerDevice(
        deviceName: String,
        fcmToken: String? = null
    ): NetworkResult<Device> = withContext(Dispatchers.IO) {
        val deviceId = preferencesManager.getOrCreateDeviceId()

        Timber.i("DEVICE REGISTRATION: Starting registration...")
        Timber.i("  - deviceUuid (local): $deviceId")
        Timber.i("  - deviceName: $deviceName")
        Timber.i("  - deviceModel: ${Build.MANUFACTURER} ${Build.MODEL}")

        val request = DeviceRegisterRequest(
            deviceId = deviceId,
            deviceName = deviceName,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = Build.VERSION.RELEASE,
            appVersion = BuildConfig.VERSION_NAME,
            deviceInfo = mapOf(
                "manufacturer" to Build.MANUFACTURER,
                "model" to Build.MODEL,
                "build" to Build.DISPLAY,
                "sdk_version" to Build.VERSION.SDK_INT.toString()
            ),
            fcmToken = fcmToken
        )

        val result = registerWithConflictRetry(request)

        result.onSuccess { device ->
            val previousDbId = preferencesManager.deviceDbId
            if (previousDbId != -1 && previousDbId != device.id) {
                // The backend issued a different row for this handset. That is the documented
                // answer to a device_id another account already registered: a new row with a new
                // token, the previous one deactivated. Worth a line of its own because every
                // later "403 Device is inactive" traces back to this moment.
                DeviceOwnershipPipe.w(
                    "token swap deviceId=$previousDbId -> ${device.id} " +
                        "newToken=${if (device.deviceToken.isNullOrBlank()) "ABSENT" else "issued"}"
                )
            }
            DeviceOwnershipPipe.i(
                "register ok newDeviceId=${device.id} status=${device.status.name.lowercase()} " +
                    "token=${if (device.deviceToken.isNullOrBlank()) "absent" else "stored"}"
            )
            // saveDeviceInfo also enables content filtering for child devices
            preferencesManager.saveDeviceInfo(
                deviceId = deviceId,
                deviceDbId = device.id,
                deviceName = deviceName,
                // The credential every device-authenticated call needs. Captured here because
                // this response is the only place the backend hands it over.
                deviceToken = device.deviceToken
            )
            Timber.i("DEVICE REGISTRATION: SUCCESS!")
            Timber.i("  - Backend deviceDbId: ${device.id}")
            Timber.i("  - Device name: ${device.deviceName}")
            Timber.i("  - Stored deviceUuid: $deviceId")
            Timber.i("  - Stored deviceDbId: ${device.id}")
            // Presence only — the token itself is a live credential and never goes to logcat.
            Timber.i("  - device_token: ${if (device.deviceToken.isNullOrBlank()) "MISSING (device-auth calls will fail)" else "stored"}")
        }

        result.onError { message, code ->
            Timber.e("DEVICE REGISTRATION: FAILED!")
            Timber.e("  - Error code: $code")
            Timber.e("  - Error message: $message")
            DeviceOwnershipPipe.e("register FAILED http=${code ?: -1} detail=$message")
        }

        result
    }

    /**
     * `POST /devices`, retrying the one status that means "try again".
     *
     * 409 is the backend's answer to two registrations for the same account and the same handset
     * arriving at once - this app can produce that, since a sign-in and a service start can both
     * reach registration within the same second. The second one simply needs to run again, by
     * which time the first has committed and the backend serves that row. Every other status is
     * returned as-is: a 500 or a 422 will not improve on a second attempt, and re-sending it
     * would only delay the error the caller has to surface.
     *
     * Deliberately bounded. Three attempts with a short backoff, then the 409 is returned as the
     * failure it is, logged loudly - a registration that silently never completes is the shape of
     * bug that leaves a child unmonitored with nobody aware.
     */
    private suspend fun registerWithConflictRetry(
        request: DeviceRegisterRequest
    ): NetworkResult<Device> {
        var attempt = 1
        while (true) {
            val result = safeApiCall { apiService.registerDevice(request) }
            val code = (result as? NetworkResult.Error)?.code
            if (code != HTTP_CONFLICT) {
                return result
            }

            if (attempt >= REGISTER_CONFLICT_MAX_ATTEMPTS) {
                DeviceOwnershipPipe.e(
                    "register 409 after $attempt attempts - giving up, device stays unregistered"
                )
                return result
            }

            val backoffMs = REGISTER_CONFLICT_BACKOFF_MS * attempt
            DeviceOwnershipPipe.w(
                "register 409 attempt=$attempt/$REGISTER_CONFLICT_MAX_ATTEMPTS " +
                    "retrying in ${backoffMs}ms (concurrent registration for this device)"
            )
            delay(backoffMs)
            attempt++
        }
    }

    /**
     * The `device_token` for this device, recovering it from the backend when it is missing.
     *
     * Callers of the device-authenticated endpoints (`POST /alerts`, `GET /word-lists/sync`)
     * go through here rather than reading preferences directly, because the token can be
     * absent on a device that registered before it was persisted at all: that install has a
     * valid device record and a signed-in user, but nothing to put in `X-Device-Token`, and
     * every alert it raised was rejected. Recovery order:
     *
     * 1. the stored token;
     * 2. `GET /devices/{id}` — cheap, and does not touch any other device field;
     * 3. re-registering the same `device_id`, which the backend upserts and answers with the
     *    existing record plus its token. The current FCM token travels with that request so
     *    re-registration cannot blank out the device's push registration.
     *
     * @return null when the device is not registered or the backend never supplied a token —
     *   the caller reports that rather than sending a request that is certain to be rejected.
     */
    suspend fun ensureDeviceToken(): String? = deviceTokenMutex.withLock {
        preferencesManager.deviceToken?.takeIf { it.isNotBlank() }?.let { return@withLock it }

        if (!preferencesManager.isDeviceRegistered) {
            Timber.w("DEVICE TOKEN: no token and device is not registered")
            return@withLock null
        }

        val dbId = preferencesManager.deviceDbId
        if (dbId != -1) {
            val fetched = (safeApiCall { apiService.getDevice(dbId) } as? NetworkResult.Success)
                ?.data?.deviceToken?.takeIf { it.isNotBlank() }
            if (fetched != null) {
                preferencesManager.deviceToken = fetched
                Timber.i("DEVICE TOKEN: recovered from GET /devices/$dbId")
                return@withLock fetched
            }
        }

        // GET did not carry the token; re-register to have the backend re-issue it.
        val deviceName = preferencesManager.deviceName ?: Build.MODEL
        val result = registerDevice(deviceName, fcmTokenProvider.currentToken())
        val recovered = (result as? NetworkResult.Success)?.data?.deviceToken?.takeIf { it.isNotBlank() }

        if (recovered == null) {
            Timber.e("DEVICE TOKEN: recovery failed — device-authenticated calls cannot be made")
        } else {
            Timber.i("DEVICE TOKEN: recovered by re-registering device")
        }
        recovered
    }

    /**
     * Re-point this install at the device record the backend will actually serve.
     *
     * A stored [PreferencesManager.deviceDbId] can outlive the record it names: the record was
     * deleted, the child was unlinked and re-paired, or it was created under a previous sign-in
     * on this same handset - `device_id` is derived from ANDROID_ID, so it survives a change of
     * account while the row it once mapped to does not. Every device-scoped call then answers
     * `403 Access denied to this device` for as long as the install lives: rules never arrive,
     * so nothing is ever enforced; the heartbeat never lands, so the parent reads the child as
     * offline; usage never uploads, so the parent's app list stays empty. One stale integer,
     * three silent symptoms, and nothing in the app noticed.
     *
     * Resolution, cheapest first:
     *  1. `GET /devices` and adopt the record carrying this install's `device_id`.
     *  2. re-register that same `device_id`, which the backend upserts, carrying the current
     *     push token so recovery cannot blank out this device's registration.
     *
     * @return the device id now stored, or null when neither step produced one (including a
     *   call inside the cooldown window, which is a deliberate no-op).
     */
    suspend fun reconcileDeviceRecord(): Int? = deviceRecordMutex.withLock {
        val staleId = preferencesManager.deviceDbId
        val uuid = preferencesManager.getOrCreateDeviceId()

        val now = System.currentTimeMillis()
        val sinceLast = now - lastReconcileAtMs
        if (sinceLast < reconcileCooldownMs) {
            AppLockPipe.d("RECONCILE skipped: last attempt ${sinceLast / 1000}s ago")
            return@withLock null
        }
        lastReconcileAtMs = now

        AppLockPipe.w("RECONCILE start: stored deviceDbId=$staleId is not being served")

        // Every record this account owns. On a child account those are this handset's own rows.
        val listed = (safeApiCall { apiService.getDevices() } as? NetworkResult.Success)?.data
        val match = listed?.firstOrNull { it.deviceId == uuid }
        if (match != null) {
            if (match.id == staleId) {
                // Listed but not served: reconciliation cannot mend this one.
                AppLockPipe.e(
                    "RECONCILE inconclusive: list still names deviceDbId=$staleId for this install"
                )
            } else {
                preferencesManager.saveDeviceInfo(
                    deviceId = uuid,
                    deviceDbId = match.id,
                    deviceName = match.deviceName,
                    deviceToken = match.deviceToken
                )
                AppLockPipe.i(
                    "RECONCILE adopted deviceDbId=${match.id} (was $staleId) from device list"
                )
            }
            return@withLock match.id
        }

        AppLockPipe.w(
            "RECONCILE: account lists ${listed?.size ?: -1} device(s), none is this install"
        )

        // A child account owns only its own handset's records, so a single record that does not
        // carry this install's device_id is still this child's phone under an id that has since
        // drifted: ANDROID_ID changes on a factory reset, and an emulator or a restored backup
        // gets a fresh one. That record is the one the parent is editing, so adopt it rather than
        // enforce nothing. Only when it is unambiguous - exactly one record to choose from.
        val sole = listed?.singleOrNull()
        if (sole != null && sole.id != staleId) {
            preferencesManager.saveDeviceInfo(
                deviceId = sole.deviceId,
                deviceDbId = sole.id,
                deviceName = sole.deviceName,
                deviceToken = sole.deviceToken
            )
            AppLockPipe.i(
                "RECONCILE adopted the account's only record deviceDbId=${sole.id} (was $staleId)"
            )
            return@withLock sole.id
        }

        val name = preferencesManager.deviceName ?: Build.MODEL
        val registered = (
            registerDevice(name, fcmTokenProvider.currentToken()) as? NetworkResult.Success
            )?.data
        if (registered == null) {
            AppLockPipe.e("RECONCILE failed: re-registration returned no record")
            return@withLock null
        }
        AppLockPipe.i("RECONCILE re-registered deviceDbId=${registered.id} (was $staleId)")
        registered.id
    }

    /**
     * React to a 403 from a device-authenticated route (`POST /alerts`, `GET /word-lists/sync`).
     *
     * The status code is not enough to decide anything here, so the backend's `detail` string
     * does it - see [DeviceTokenRejection]. The three outcomes are deliberately different:
     *
     *  - **inactive**: this token's row was deactivated, which is what happens to the previous
     *    row when another child account signs in on the same handset. Drop the dead token and
     *    register once. Retrying the call with the old token could never succeed, and retrying
     *    the *registration* on a loop would hammer the backend for a condition a person has to
     *    resolve, so one attempt is all this does per cooldown window.
     *  - **suspended**: the row is correct and the parent switched it off. Nothing is
     *    re-registered: issuing this install a fresh token would quietly undo that decision.
     *    Enforcement carries on from the cached rules.
     *  - **other**: left to the existing [reconcileDeviceRecord] path, which is about the device
     *    id in the URL rather than the token in the header.
     *
     * @return true when the caller may retry its request, i.e. a new token is now stored.
     */
    suspend fun handleDeviceTokenRejection(code: Int?, message: String?): Boolean {
        val rejection = DeviceTokenRejection.classify(code, message) ?: return false

        return when (rejection) {
            DeviceTokenRejection.SUSPENDED -> {
                // Loud, and nothing else. Not an error the client can mend, and not a reason to
                // stop enforcing: a suspended device that stopped applying its rules would be a
                // server-side switch that unlocks a child's phone.
                DeviceOwnershipPipe.e(
                    "403 suspended deviceId=${preferencesManager.deviceDbId} - " +
                        "not re-registering, still enforcing cached rules"
                )
                false
            }
            DeviceTokenRejection.INACTIVE -> recoverFromInactiveDeviceToken()
            DeviceTokenRejection.OTHER -> {
                DeviceOwnershipPipe.w(
                    "403 other deviceId=${preferencesManager.deviceDbId} detail=$message - " +
                        "left to record reconciliation"
                )
                false
            }
        }
    }

    /**
     * Replace a deactivated device row with the one the backend will serve now.
     *
     * Shares [deviceTokenMutex] with [ensureDeviceToken] so a burst of alerts hitting the same
     * dead token produces one registration rather than one each, and holds
     * [recoveryInProgress] for the duration: [reconcileDeviceRecord] and this method both end
     * in `registerDevice`, and without the flag a 403 raised *by* one of those registrations
     * could send the pair round in circles.
     *
     * @return true when a usable token is stored afterwards.
     */
    private suspend fun recoverFromInactiveDeviceToken(): Boolean = deviceTokenMutex.withLock {
        if (recoveryInProgress) {
            DeviceOwnershipPipe.d("403 inactive: recovery already running, not starting another")
            return@withLock false
        }

        val staleId = preferencesManager.deviceDbId
        val now = System.currentTimeMillis()
        val sinceLast = now - lastInactiveRecoveryAtMs
        if (sinceLast < inactiveRecoveryCooldownMs) {
            DeviceOwnershipPipe.w(
                "403 inactive deviceId=$staleId: last re-registration ${sinceLast / 1000}s ago, " +
                    "within cooldown - not retrying"
            )
            return@withLock false
        }
        lastInactiveRecoveryAtMs = now

        DeviceOwnershipPipe.w("403 inactive deviceId=$staleId -> clearing token, re-registering once")
        // The token is proven dead. The row id and the registered flag stay: enforcement must
        // keep running while this is sorted out.
        preferencesManager.clearDeviceToken()

        recoveryInProgress = true
        val registered = try {
            val name = preferencesManager.deviceName ?: Build.MODEL
            registerDevice(name, fcmTokenProvider.currentToken())
        } finally {
            recoveryInProgress = false
        }

        val device = (registered as? NetworkResult.Success)?.data
        val token = device?.deviceToken?.takeIf { it.isNotBlank() }

        if (token == null) {
            // Either the registration itself failed or it succeeded without issuing a token.
            // Both leave this install unable to deliver anything device-authenticated, and
            // neither is something the app can fix on its own.
            preferencesManager.deviceNeedsReRegistration = true
            DeviceOwnershipPipe.e(
                "403 inactive deviceId=$staleId: re-registration did not yield a token " +
                    "(http=${(registered as? NetworkResult.Error)?.code ?: "n/a"}) - " +
                    "child must sign in again"
            )
            deviceOwnershipNotifier.notifyReRegistrationNeeded()
            return@withLock false
        }

        // saveDeviceInfo already cleared the persisted flag; the notice is a separate surface.
        deviceOwnershipNotifier.clearReRegistrationNotice()
        DeviceOwnershipPipe.i(
            "403 inactive recovered: deviceId=$staleId -> ${device.id}, token re-issued"
        )
        true
    }

    /**
     * Get all devices (for parent users)
     */
    suspend fun getDevices(): NetworkResult<List<Device>> = withContext(Dispatchers.IO) {
        safeApiCall { apiService.getDevices() }
    }

    /**
     * Get devices for a specific child (for parent users)
     */
    suspend fun getChildDevices(childId: Int): NetworkResult<List<Device>> = withContext(Dispatchers.IO) {
        safeApiCall { apiService.getDevices(childId = childId) }
    }

    /**
     * Get specific device details
     */
    suspend fun getDevice(deviceId: Int): NetworkResult<Device> = withContext(Dispatchers.IO) {
        safeApiCall { apiService.getDevice(deviceId) }
    }

    /**
     * Update device information
     */
    suspend fun updateDevice(
        deviceId: Int,
        deviceName: String? = null,
        fcmToken: String? = null,
        appVersion: String? = null
    ): NetworkResult<Device> = withContext(Dispatchers.IO) {
        val request = DeviceUpdateRequest(
            deviceName = deviceName,
            fcmToken = fcmToken,
            appVersion = appVersion
        )
        safeApiCall { apiService.updateDevice(deviceId, request) }
    }

    /**
     * Delete device
     */
    suspend fun deleteDevice(deviceId: Int): NetworkResult<MessageResponse> = withContext(Dispatchers.IO) {
        val result = safeApiCall { apiService.deleteDevice(deviceId) }

        result.onSuccess {
            // Clear local device info if this is the current device
            if (deviceId == preferencesManager.deviceDbId) {
                preferencesManager.deviceId = null
                preferencesManager.deviceDbId = -1
                // The credential dies with the record it authenticated.
                preferencesManager.deviceToken = null
                preferencesManager.isDeviceRegistered = false
            }
        }

        result
    }

    /**
     * Sync device (update last_sync timestamp)
     */
    suspend fun syncDevice(): NetworkResult<MessageResponse> = withContext(Dispatchers.IO) {
        val deviceId = preferencesManager.deviceDbId
        if (deviceId == -1) {
            return@withContext NetworkResult.Error("Device not registered")
        }

        val result = syncDeviceRecord(deviceId)
        if (result !is NetworkResult.Error || !result.code.isStaleDeviceRecord()) {
            return@withContext result
        }

        // The heartbeat is the one call every registered device makes, so it is where a stale
        // record surfaces first and where recovering it pays for all the other callers.
        AppLockPipe.w("HEARTBEAT deviceId=$deviceId http=${result.code} -> reconcile")
        val reconciled = reconcileDeviceRecord()
        if (reconciled == null || reconciled == deviceId) {
            return@withContext result
        }
        syncDeviceRecord(reconciled)
    }

    private suspend fun syncDeviceRecord(deviceId: Int): NetworkResult<MessageResponse> {
        // Report the device's current UTC offset on every heartbeat so the backend's
        // per-device offset stays fresh even for children who don't upload app usage
        // (usage access revoked, tampering). Without this the offset only refreshed on
        // app-usage batches and could drift stale, skewing daily-limit day rollover.
        val offsetMinutes = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000
        val result = safeApiCall { apiService.syncDevice(deviceId, offsetMinutes) }

        result.onSuccess {
            preferencesManager.updateLastSyncTime()
            Timber.d("Device synced successfully (utcOffsetMinutes=$offsetMinutes)")
        }

        return result
    }

    /**
     * Suspend device (parent only)
     */
    suspend fun suspendDevice(deviceId: Int): NetworkResult<Device> = withContext(Dispatchers.IO) {
        safeApiCall { apiService.suspendDevice(deviceId) }
    }

    /**
     * Activate device (parent only)
     */
    suspend fun activateDevice(deviceId: Int): NetworkResult<Device> = withContext(Dispatchers.IO) {
        safeApiCall { apiService.activateDevice(deviceId) }
    }

    /**
     * Check if device is registered
     */
    fun isDeviceRegistered(): Boolean {
        return preferencesManager.isDeviceRegistered
    }

    /**
     * Get current device database ID
     */
    fun getCurrentDeviceId(): Int {
        return preferencesManager.deviceDbId
    }

    /**
     * Get current device unique ID
     */
    fun getDeviceUniqueId(): String {
        return preferencesManager.getOrCreateDeviceId()
    }

    /**
     * Update FCM token for current device
     */
    suspend fun updateFcmToken(token: String): NetworkResult<Device> = withContext(Dispatchers.IO) {
        val deviceId = preferencesManager.deviceDbId
        if (deviceId == -1) {
            return@withContext NetworkResult.Error("Device not registered")
        }
        updateDevice(deviceId, fcmToken = token)
    }

    private companion object {
        /**
         * The backend answers 409 on `POST /devices` only for a genuine race: two registrations
         * for the same account and the same handset at once. A cross-account registration is a
         * 201 with a new row, not a conflict.
         */
        const val HTTP_CONFLICT = 409
        const val REGISTER_CONFLICT_MAX_ATTEMPTS = 3
        const val REGISTER_CONFLICT_BACKOFF_MS = 500L
    }
}

/**
 * True when an HTTP status on a device-scoped call means "that record is not yours".
 *
 * 403 is the backend's answer for a device the signed-in account may not touch, 404 for one
 * that no longer exists. Both describe the stored id rather than the request, so both are
 * worth one [DeviceRepository.reconcileDeviceRecord] pass. 401 is deliberately absent: the
 * auth interceptor already refreshes and retries that one.
 */
internal fun Int?.isStaleDeviceRecord(): Boolean = this == 403 || this == 404
