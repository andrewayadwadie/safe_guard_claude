package com.safeguard.parentalcontrol.util

/**
 * Application-wide constants
 */
object Constants {
    // Preferences Keys
    const val PREFS_NAME = "safeguard_prefs"
    const val KEY_ACCESS_TOKEN = "access_token"
    const val KEY_REFRESH_TOKEN = "refresh_token"
    const val KEY_USER_ID = "user_id"
    const val KEY_USER_EMAIL = "user_email"
    const val KEY_USER_ROLE = "user_role"
    const val KEY_DEVICE_ID = "device_id"
    const val KEY_DEVICE_DB_ID = "device_db_id"
    const val KEY_DEVICE_TOKEN = "device_token"
    const val KEY_DEVICE_NAME = "device_name"
    const val KEY_IS_LOGGED_IN = "is_logged_in"
    const val KEY_IS_DEVICE_REGISTERED = "is_device_registered"
    // Set when the backend has told this install its device row is deactivated and
    // re-registering it did not succeed. Nothing device-authenticated can be delivered
    // until the child signs in again. Cleared by a successful registration and by
    // clearAll() on logout.
    const val KEY_DEVICE_NEEDS_REREGISTRATION = "device_needs_reregistration"
    // Set once the backend confirms this child account has at least one linked parent
    // (family link). Gates whether child monitoring may start; refreshed from
    // GET /family/parents at service start. Cleared on logout by clearAll().
    const val KEY_HAS_LINKED_PARENT = "has_linked_parent"
    // Set once the parent acknowledges the in-app monitoring disclosure. Gates every
    // monitoring service start (Google Play Prominent Disclosure & Consent).
    const val KEY_MONITORING_CONSENT_GRANTED = "monitoring_consent_granted"
    // Set only when the parent taps "Agree & continue" on the dedicated Safe Browsing (VPN)
    // disclosure. Separate from the monitoring consent; gates every VPN start (Google Play
    // VpnService policy). Never set automatically. Cleared on logout by clearAll().
    const val KEY_VPN_DISCLOSURE_ACCEPTED = "vpn_disclosure_accepted"
    // Epoch ms of the last "Safe Browsing needs approval" notification (24 h throttle).
    const val KEY_VPN_APPROVAL_NOTIFIED_AT = "vpn_approval_notified_at"
    // Salted SHA-256 of the parent's review PIN (+ its salt). Gates the on-device
    // flagged-photo / flagged-text review so the child cannot open them. Never leaves
    // the device; cleared on logout by clearAll().
    const val KEY_PARENT_PIN_HASH = "parent_pin_hash"
    const val KEY_PARENT_PIN_SALT = "parent_pin_salt"
    // On-device-only log of flagged text phrases for parent review (JSON). Stored in
    // EncryptedSharedPreferences, never transmitted, auto-purged after a retention window.
    const val KEY_FLAGGED_TEXT_EVENTS = "flagged_text_events"
    const val KEY_LAST_SYNC_TIME = "last_sync_time"
    const val KEY_LAST_IMAGE_SCAN_TIME = "last_image_scan_time"
    const val KEY_CONTENT_FILTERING_ENABLED = "content_filtering_enabled"
    // Maximum Protection: when true, detected image violations are blurred in the gallery
    // in addition to being backed up for parent review; when false (default) violations are
    // only backed up (copy-only). Written only after parent-PIN verification (enforced at the
    // UI layer). Read fresh on every violation. Cleared on logout by clearAll().
    const val KEY_MAXIMUM_PROTECTION_ENABLED = "maximum_protection_enabled"

    // Gallery (MediaStore) image scanning: MediaFileObserver + ImageScanWorker, and the setup,
    // consent and settings UI that only exists for it. Off because the app no longer declares
    // READ_MEDIA_IMAGES (Google Play photo/video permission policy). Turning this back on also
    // needs the permission re-declared in the manifest and an approved Play declaration.
    const val GALLERY_SCAN_ENABLED = false
    // Signed-in user's display name, captured at login/registration. Attached to every alert
    // this device reports so the parent's notification can name the child. Cleared on logout.
    const val KEY_USER_FULL_NAME = "user_full_name"
    const val KEY_PUBLISHED_FCM_TOKEN_HASH = "published_fcm_token_hash"
    // Parent dismissed the "notifications are disabled" banner. Purely informational; the
    // banner never blocks any functionality. Cleared on logout by clearAll().
    const val KEY_NOTIFICATION_BANNER_DISMISSED = "notification_banner_dismissed"
    // Names of the picture-folder grant targets the parent has completed the system picker for.
    // NOT a mirror of the grants themselves — the platform's persisted-permission list is the only
    // authority on what the app may write, and a stale copy would make the app claim access it does
    // not have. This records only what was asked and answered, so a folder whose grant has since
    // been revoked can be described as "access was turned off" rather than "never set up".
    // Cleared on logout by clearAll().
    const val KEY_COMPLETED_FOLDER_GRANTS = "completed_folder_grants"
    // The parent has been shown, once, the notice that images saved to the Download folder cannot
    // be blurred in place (the platform refuses to grant that folder from Android 11 onward).
    // Informational and shown once; never repeated per alert. Cleared on logout by clearAll().
    const val KEY_DOWNLOAD_BLUR_NOTICE_SHOWN = "download_blur_notice_shown"

    // Deep link (violation notification -> Alerts screen). Carried as MainActivity intent
    // extras; consumed once by the nav graph so screen recreation does not re-navigate.
    const val EXTRA_NAV_TARGET = "nav_target"
    const val EXTRA_DEVICE_ID = "nav_device_id"
    const val EXTRA_DEVICE_NAME = "nav_device_name"
    const val EXTRA_ALERT_ID = "nav_alert_id"
    const val NAV_TARGET_ALERTS = "alerts"
    const val NAV_TARGET_VPN_DISCLOSURE = "vpn_disclosure"

    // Sync Intervals (milliseconds)
    const val SYNC_INTERVAL_MINUTES = 5L // Reduced for testing (production: 15L)
    const val SYNC_INTERVAL_MS = SYNC_INTERVAL_MINUTES * 60 * 1000
    const val IMAGE_SCAN_INTERVAL_MINUTES = 30L

    // Rate Limiting
    const val MAX_REQUESTS_PER_MINUTE = 60
    const val MAX_DEVICE_REQUESTS_PER_MINUTE = 100

    // Token Configuration
    const val ACCESS_TOKEN_EXPIRY_BUFFER_MS = 5 * 60 * 1000 // Refresh 5 minutes before expiry

    // Notification IDs
    const val NOTIFICATION_ID_MONITORING_SERVICE = 1001
    const val NOTIFICATION_ID_ALERT = 2000
    const val NOTIFICATION_ID_SCREEN_TIME = 3000
    const val NOTIFICATION_ID_SYNC = 4000
    const val NOTIFICATION_ID_LIMIT_EXCEEDED = 5000
    const val NOTIFICATION_ID_LIMIT_WARNING = 5001
    const val NOTIFICATION_ID_BEDTIME = 5002
    const val NOTIFICATION_ID_APP_BLOCKED = 5003
    const val NOTIFICATION_ID_ACCESSIBILITY_DISABLED = 5004
    const val NOTIFICATION_ID_VPN_APPROVAL = 5005

    // Request Codes
    const val REQUEST_CODE_USAGE_ACCESS = 100
    const val REQUEST_CODE_ACCESSIBILITY_SERVICE = 101
    const val REQUEST_CODE_VPN_SERVICE = 102
    const val REQUEST_CODE_NOTIFICATION_PERMISSION = 103
    const val REQUEST_CODE_STORAGE_PERMISSION = 104

    // WorkManager Tags
    const val WORK_TAG_SYNC = "sync_work"
    const val WORK_TAG_SCREEN_TIME = "screen_time_work"
    const val WORK_TAG_IMAGE_SCAN = "image_scan_work"
    const val WORK_TAG_ACCESSIBILITY_MONITOR = "accessibility_monitor_work"
    const val WORK_TAG_TAMPER_ALERT = "tamper_alert_work"
    const val WORK_PENDING_ALERT_DELIVERY = "pending_alert_delivery"
    const val WORK_PUSH_TOKEN_SYNC = "push_token_sync"

    // Protection Monitor Interval (reduced from 15 to 5 for faster detection)
    const val ACCESSIBILITY_MONITOR_INTERVAL_MINUTES = 5L

    // Preference keys for tamper detection (used in BroadcastReceiver without Hilt)
    const val PREF_IS_PARENT = "is_parent"
    const val PREF_ACCESS_TOKEN = "access_token"

    // Database
    const val DATABASE_NAME = "safeguard_database"
    const val DATABASE_VERSION = 1

    // Network
    const val CONNECT_TIMEOUT_SECONDS = 30L
    const val READ_TIMEOUT_SECONDS = 30L
    const val WRITE_TIMEOUT_SECONDS = 30L

    // Security - Certificate Pinning
    // API_HOST, CERTIFICATE_PIN_PRIMARY and CERTIFICATE_PIN_BACKUP were removed here.
    // Pin configuration now comes from BuildConfig, populated from the untracked
    // secrets.properties, so it can differ per environment without a code change.
    // See di/NetworkModule.provideCertificatePinner().

    // DNS Cache
    const val DNS_CACHE_SIZE = 500
    const val DNS_CACHE_TTL_MS = 5 * 60 * 1000L // 5 minutes

    // Screen Time
    const val DEFAULT_DAILY_LIMIT_HOURS = 2
    const val DEFAULT_DAILY_LIMIT_SECONDS = DEFAULT_DAILY_LIMIT_HOURS * 60 * 60

    // Image Analysis
    const val NSFW_CONFIDENCE_THRESHOLD = 0.6f
    const val IMAGE_SIZE_FOR_ANALYSIS = 224

    // VPN
    const val VPN_MTU = 1500
    const val VPN_ADDRESS = "10.0.0.2"
    const val VPN_ROUTE = "0.0.0.0"
    const val VPN_DNS_PRIMARY = "8.8.8.8"
    const val VPN_DNS_SECONDARY = "8.8.4.4"
}

/**
 * Alert types matching backend enum
 */
object AlertTypes {
    const val CONTENT_BLOCK = "content_block"
    const val SCREEN_TIME_LIMIT = "screen_time_limit"
    const val APP_BLOCKED = "app_blocked"
    const val INAPPROPRIATE_IMAGE = "inappropriate_image"
    const val INAPPROPRIATE_TEXT = "inappropriate_text"
    const val SCREENSHOT_CAPTURED = "screenshot_captured"
    const val DEVICE_ADMIN_DISABLED = "device_admin_disabled"
}

/**
 * Alert severity levels matching backend enum
 */
object AlertSeverity {
    const val LOW = "low"
    const val MEDIUM = "medium"
    const val HIGH = "high"
    const val CRITICAL = "critical"
}

/**
 * Device status matching backend enum
 */
object DeviceStatus {
    const val ACTIVE = "active"
    const val INACTIVE = "inactive"
    const val SUSPENDED = "suspended"
}

/**
 * User roles matching backend enum
 */
object UserRoles {
    const val PARENT = "parent"
    const val CHILD = "child"
}
