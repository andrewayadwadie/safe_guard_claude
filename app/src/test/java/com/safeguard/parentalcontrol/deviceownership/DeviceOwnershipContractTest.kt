package com.safeguard.parentalcontrol.deviceownership

import com.google.gson.Gson
import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.data.model.Alert
import com.safeguard.parentalcontrol.data.model.AlertSeverity
import com.safeguard.parentalcontrol.data.model.AlertType
import com.safeguard.parentalcontrol.data.model.ScreenTimeRuleUpdateRequest
import com.safeguard.parentalcontrol.data.remote.DeviceTokenRejection
import com.safeguard.parentalcontrol.presentation.alerts.AlertLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/**
 * The backend's device-ownership contract, as the client is required to read it.
 *
 * Signing a second child into one handset makes the backend issue a new device row and a new
 * `device_token` and deactivate the previous row. Everything below is a rule the client has to
 * follow for that to be survivable: tell the three 403 reasons apart, transmit an emptied
 * collection as an empty collection, and label an alert by what happened rather than by the
 * `alert_type` it shares with three other events.
 */
class DeviceOwnershipContractTest {

    // ===================== 403 on a device-token route =====================

    @Test
    fun `a deactivated device row is recognised from the detail string`() {
        assertEquals(
            DeviceTokenRejection.INACTIVE,
            DeviceTokenRejection.classify(403, "Device is inactive")
        )
    }

    @Test
    fun `a suspended device is recognised and is not the same as a deactivated one`() {
        // The distinction decides whether the client re-registers. Getting it wrong hands a
        // suspended device a fresh token and undoes a parent's decision.
        assertEquals(
            DeviceTokenRejection.SUSPENDED,
            DeviceTokenRejection.classify(403, "Device is suspended")
        )
    }

    @Test
    fun `wording changes around the detail do not defeat the classification`() {
        assertEquals(
            DeviceTokenRejection.INACTIVE,
            DeviceTokenRejection.classify(403, "Device is inactive.")
        )
        assertEquals(
            DeviceTokenRejection.SUSPENDED,
            DeviceTokenRejection.classify(403, "DEVICE IS SUSPENDED")
        )
    }

    @Test
    fun `any other 403 is left to record reconciliation`() {
        assertEquals(
            DeviceTokenRejection.OTHER,
            DeviceTokenRejection.classify(403, "Access denied to this device")
        )
        assertEquals(DeviceTokenRejection.OTHER, DeviceTokenRejection.classify(403, null))
    }

    @Test
    fun `a status that is not 403 classifies as nothing at all`() {
        // So callers can wire this in without disturbing their existing handling of 401, 404,
        // 409 or a 500.
        assertNull(DeviceTokenRejection.classify(401, "Not authenticated"))
        assertNull(DeviceTokenRejection.classify(404, "Not found"))
        assertNull(DeviceTokenRejection.classify(409, "Conflict"))
        assertNull(DeviceTokenRejection.classify(500, "Device is inactive"))
        assertNull(DeviceTokenRejection.classify(null, null))
    }

    // ===================== PUT /screen-time-rules semantics =====================

    /** The app's Gson is built without `serializeNulls`, exactly as NetworkModule provides it. */
    private val gson = Gson()

    @Test
    fun `clearing every blocked app sends an empty array, not an absent key`() {
        val json = gson.toJson(ScreenTimeRuleUpdateRequest(blockedApps = emptyList()))

        // An omitted key means "leave unchanged" on this backend, which would make the final
        // unlock unrepresentable: the child would keep enforcing a lock the parent removed.
        assertTrue(json, json.contains("\"blocked_apps\":[]"))
    }

    @Test
    fun `clearing every app limit sends an empty object`() {
        val json = gson.toJson(ScreenTimeRuleUpdateRequest(appLimits = emptyMap()))

        assertTrue(json, json.contains("\"app_limits\":{}"))
    }

    @Test
    fun `a field that is not being changed is omitted entirely`() {
        val json = gson.toJson(ScreenTimeRuleUpdateRequest(blockedApps = listOf("com.whatsapp")))

        assertTrue(json, json.contains("\"blocked_apps\":[\"com.whatsapp\"]"))
        // Everything untouched must stay untouched on the server, which requires absence -
        // an explicit null would be read as a value by some of these fields.
        assertFalse(json, json.contains("app_limits"))
        assertFalse(json, json.contains("daily_limit"))
        assertFalse(json, json.contains("is_active"))
        assertFalse(json, json.contains("null"))
    }

    @Test
    fun `an empty collection survives a round trip through the serializer`() {
        val restored = gson.fromJson(
            gson.toJson(ScreenTimeRuleUpdateRequest(blockedApps = emptyList(), appLimits = emptyMap())),
            ScreenTimeRuleUpdateRequest::class.java
        )

        // Guards the other half of the hazard: a mapper or adapter turning empty into null.
        assertEquals(emptyList<String>(), restored.blockedApps)
        assertEquals(emptyMap<String, Int>(), restored.appLimits)
    }

    // ===================== Alert labelling =====================

    @Test
    fun `a device claimed by another account is labelled by its reason`() {
        val alert = alert(
            title = "Device signed in to another account",
            metadata = mapOf("reason" to "device_claimed_by_other_account")
        )

        assertEquals(
            R.string.alert_reason_device_claimed_by_other_account,
            AlertLabels.labelResFor(alert)
        )
    }

    @Test
    fun `the auto-start alert is not labelled device admin disabled`() {
        // The reported mismatch: this alert travels as DEVICE_ADMIN_DISABLED, and labelling it
        // from the alert type told the parent the wrong thing about what happened.
        val alert = alert(
            title = "Auto-Start Disabled",
            metadata = mapOf("protection_type" to "AUTO_START")
        )

        assertEquals("Auto-Start Disabled", AlertLabels.fallbackLabel(alert))
        assertFalse(AlertLabels.fallbackLabel(alert).contains("Device Admin"))
    }

    @Test
    fun `an unknown reason falls back to the server title rather than failing`() {
        val alert = alert(
            title = "Something New Happened",
            metadata = mapOf("reason" to "a_reason_this_build_has_never_heard_of")
        )

        assertNull(AlertLabels.labelResFor(alert))
        assertEquals("Something New Happened", AlertLabels.fallbackLabel(alert))
    }

    @Test
    fun `an alert with no metadata at all still labels`() {
        assertNull(AlertLabels.labelResFor(alert(title = "Protection Disabled", metadata = null)))
        assertEquals(
            "Protection Disabled",
            AlertLabels.fallbackLabel(alert(title = "Protection Disabled", metadata = null))
        )
    }

    @Test
    fun `a titleless alert falls all the way back to the humanized type`() {
        assertEquals(
            "Device Admin Disabled",
            AlertLabels.fallbackLabel(alert(title = "", metadata = null))
        )
    }

    private fun alert(title: String, metadata: Map<String, Any>?) = Alert(
        id = 1,
        userId = 1,
        deviceId = 54,
        alertType = AlertType.DEVICE_ADMIN_DISABLED,
        severity = AlertSeverity.HIGH,
        title = title,
        message = "message",
        metadata = metadata,
        isRead = false,
        isDismissed = false,
        createdAt = Date(0)
    )
}
