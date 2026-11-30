package com.safeguard.parentalcontrol.data.remote

/**
 * Why the backend refused a device-authenticated call, as far as the client can act on it.
 *
 * `POST /alerts` and `GET /word-lists/sync` authenticate with `X-Device-Token` and answer 403
 * for three different situations that need three different responses. The status code alone
 * cannot tell them apart - only the FastAPI `detail` string can - and getting it wrong is
 * expensive in both directions: re-registering on a suspended device would hand it a fresh
 * token the parent deliberately disabled, and *not* re-registering on a deactivated one leaves
 * the child silently unable to report anything for the life of the install.
 */
enum class DeviceTokenRejection {
    /**
     * `403 Device is inactive` - this token's row was deactivated, which is what the backend
     * does to the previous row when another child account signs in on the same handset. The
     * install still has a valid user session, so it re-registers once to obtain the row and
     * token that are current. Retrying with the dead token can never succeed.
     */
    INACTIVE,

    /**
     * `403 Device is suspended` - the row is the right one and the parent switched it off.
     * Re-registering would be an attempt to undo a parental decision, so the client does not.
     * Enforcement continues from the last cached rules: a server-side refusal must never be
     * the thing that unlocks a child's phone.
     */
    SUSPENDED,

    /**
     * Any other 403 - including `Access denied to this device`, which is about the device *id*
     * in the path rather than the token, and is handled by
     * [com.safeguard.parentalcontrol.data.repository.DeviceRepository.reconcileDeviceRecord].
     */
    OTHER;

    companion object {

        /**
         * Classify a [NetworkResult.Error] from a device-token route.
         *
         * [message] is the backend's `detail` verbatim: [safeApiCall] routes a non-2xx body
         * through `parseErrorMessage`, which returns `detail` unchanged for a plain-string
         * FastAPI error. Matching is case-insensitive and substring-based rather than exact, so
         * a reworded detail ("Device is inactive." with a full stop, or one wrapped in a longer
         * sentence) still classifies instead of silently falling through to [OTHER].
         *
         * @return null when [code] is not 403, so callers can leave non-403 handling alone.
         */
        fun classify(code: Int?, message: String?): DeviceTokenRejection? {
            if (code != 403) return null
            val detail = message?.lowercase().orEmpty()
            return when {
                detail.contains("inactive") -> INACTIVE
                detail.contains("suspended") -> SUSPENDED
                else -> OTHER
            }
        }
    }
}
