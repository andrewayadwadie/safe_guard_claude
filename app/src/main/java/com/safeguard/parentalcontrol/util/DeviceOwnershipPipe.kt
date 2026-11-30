package com.safeguard.parentalcontrol.util

import timber.log.Timber

/**
 * One logcat tag for everything about which device record this install owns.
 *
 * A handset's device row is not permanent. Signing a second child into the same phone makes
 * the backend issue a brand new row and a brand new `device_token` while deactivating the
 * previous one; signing the first child back in returns them to their original row. Every
 * device-authenticated call then either works or answers `403 Device is inactive`, and the
 * difference between "this install must re-register" and "this install is suspended and must
 * keep enforcing" decides whether a child goes unmonitored. That question spans the
 * registration call, the token store, the alert pipeline and the word-list sync, so all of it
 * logs here instead of under four different tags:
 *
 * ```
 * adb logcat -s DeviceOwnership:V
 * ```
 *
 * Privacy: metadata only, the same contract [AppLockPipe] and [AlertPipe] carry. Device row
 * ids, HTTP status codes, the backend's own `detail` strings, attempt counts and timings are
 * all fine. The `device_token` itself, bearer tokens, the account's email address and any
 * monitored content must never reach these functions - [com.safeguard.parentalcontrol.di.NetworkModule]
 * redacts `X-Device-Token` from the HTTP log for exactly this reason, and a log line here that
 * printed it would undo that.
 */
object DeviceOwnershipPipe {

    const val TAG = "DeviceOwnership"

    fun d(message: String) = Timber.tag(TAG).d(message)

    fun i(message: String) = Timber.tag(TAG).i(message)

    fun w(message: String) = Timber.tag(TAG).w(message)

    fun e(message: String) = Timber.tag(TAG).e(message)

    fun e(throwable: Throwable?, message: String) = Timber.tag(TAG).e(throwable, message)
}
