package com.safeguard.parentalcontrol.presentation.alerts

import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.data.model.Alert

/**
 * What an alert is *called*, as opposed to what `alert_type` it travels under.
 *
 * `alert_type` is a transport category, not a label, and the backend reuses one type for several
 * unrelated events: `device_admin_disabled` carries auto-start being turned off, a foreign VPN
 * holding the VPN slot, accessibility monitoring being switched off, and a device being claimed
 * by another account. Labelling from the type alone is how an "Auto-Start Disabled" alert came to
 * display its type as "Device Admin Disabled" - accurate about the envelope, wrong about the
 * contents, and misleading to the parent reading it.
 *
 * Resolution order, most specific first:
 *  1. a known `metadata.reason` - a server-defined, stable discriminator;
 *  2. a known `metadata.protection_type` / `metadata.tamper_type` - what this app's own tamper
 *     alerts put there;
 *  3. the server's `title`, which is already written for a person to read;
 *  4. the humanized `alert_type`, which is where this started and remains the backstop so an
 *     unrecognised reason renders something rather than nothing.
 */
object AlertLabels {

    /**
     * Reasons that get a localized label of their own.
     *
     * Deliberately a small map rather than an enum: these values are coined by the backend, and
     * an unknown one must fall through to the title rather than fail to parse.
     */
    private val reasonLabels: Map<String, Int> = mapOf(
        "device_claimed_by_other_account" to R.string.alert_reason_device_claimed_by_other_account
    )

    /**
     * The string resource for this alert's label, or null when no mapped reason applies and the
     * caller should fall back to [fallbackLabel].
     */
    fun labelResFor(alert: Alert): Int? = reasonKeys(alert)
        .firstNotNullOfOrNull { reasonLabels[it] }

    /**
     * The label to show when no mapped reason matched: the server's own title if it has one,
     * otherwise the humanized alert type.
     *
     * The title is preferred over the type because the backend writes it for the reader - it is
     * what says "Auto-Start Disabled" where the type only says "device_admin_disabled".
     */
    fun fallbackLabel(alert: Alert): String =
        alert.title.takeIf { it.isNotBlank() } ?: humanize(alert.alertType.name)

    /**
     * The discriminators this alert carries, in the order they should be trusted.
     *
     * Values are lowercased because `metadata.reason` arrives from the server in snake_case while
     * this app's own `protection_type` is an enum name in SCREAMING_CASE.
     */
    private fun reasonKeys(alert: Alert): List<String> {
        val metadata = alert.metadata ?: return emptyList()
        return listOfNotNull(
            metadata["reason"],
            metadata["protection_type"],
            metadata["tamper_type"]
        ).map { it.toString().lowercase() }
    }

    /** `INAPPROPRIATE_TEXT` / `package_name` -> `Inappropriate Text` / `Package Name`. */
    fun humanize(raw: String): String =
        raw.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
}
