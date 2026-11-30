# Contract: `VpnConsentGate`

File: `app/src/main/java/com/safeguard/parentalcontrol/util/VpnConsentGate.kt` (new).

## API

```kotlin
object VpnConsentGate {
    /** True only if the VPN may start now. Never throws. Logs and may notify on false. */
    fun allowStart(context: Context, caller: String): Boolean

    /** Pure, unit-tested. */
    internal fun decide(monitoring: Boolean, accepted: Boolean): Boolean
    internal fun shouldNotify(now: Long, lastNotifiedAt: Long): Boolean  // now - last >= 24 h
}
```

Behaviour:

1. Resolve `PreferencesManager` via a Hilt `@EntryPoint` from `context.applicationContext`.
2. If `shouldRunVpn` → return `true`, log nothing (hot path, no noise).
3. Else → `Timber.tag("VpnConsent").w("start_blocked_no_consent caller=%s monitoring=%s accepted=%s filtering=%s", …)`.
4. If `isContentFilteringEnabled` and `now - vpnApprovalNotifiedAt >= 24h` and notifications are
   permitted → post approval notification, set `vpnApprovalNotifiedAt = now`, log
   `approval_notification_posted caller=…`; otherwise log `approval_notification_throttled` or
   `approval_notification_not_permitted`.
5. Return `false`.
6. Any exception in 1–4 → `Timber.tag("VpnConsent").e(e, "gate_error caller=%s")`, return `false`.

## Call sites (each is a single added line or condition)

| Caller string | File | Placement |
|---|---|---|
| `PermissionsSetupViewModel` | `presentation/setup/PermissionsSetupViewModel.kt` | first line of `startVpnService()` |
| `VpnDisclosureViewModel` | `presentation/setup/VpnDisclosureViewModel.kt` | before its service start |
| `SyncWorker` | `worker/SyncWorker.kt` | first line of `startVpnService()` (covers both callers) |
| `BootReceiver` | `receiver/BootReceiver.kt` | condition before `startContentFilterVpnService` |
| `BootServiceStartWorker` | `receiver/BootServiceStartWorker.kt` | condition of the content-filtering `if` |
| `ServiceRestartReceiver` | `receiver/ServiceRestartReceiver.kt` | appended to the VPN restart condition |
| `ContentFilterVpnService` | `service/ContentFilterVpnService.kt` | replaces `shouldRunMonitoring` in the `onStartCommand` gate |
| `ContentFilterVpnService.onTimeout` | same | before the self-restart |

Invariant (checked in review): `grep -rn "ContentFilterVpnService::class.java" app/src/main` shows
no start (`startService`/`startForegroundService`) without a preceding gate call in the same
function, except:

- `ACTION_STOP` intents (stop only), including `SettingsViewModel.kt:354`;
- `DeviceTeardownOps.kt:61-63` (stop only);
- `SettingsViewModel.kt:327` (`enableContentFiltering`) and `SettingsViewModel.kt:408`
  (companion `startContentFilteringService`): ungated but **unreachable**, left untouched by the
  owner guardrail. Allowed only while T049 proves no caller exists for
  `toggleContentFiltering`, `tryStartVpnForChild`, `onVpnPermissionResult` (outside
  `SettingsScreen`'s own launcher) and `startContentFilteringService`. If any caller appears,
  stop and raise it to the owner.

## Log format (tag `VpnConsent`)

| Event | Level | Fields | Emitted by |
|---|---|---|---|
| `disclosure_shown` | D | `origin` | `VpnDisclosureViewModel` |
| `accepted` | D | `origin`, `first=true/false` | `VpnDisclosureViewModel` |
| `declined` | D | `origin` | `VpnDisclosureViewModel` |
| `vpn_dialog_result` | D | `granted` | `VpnDisclosureViewModel` |
| `vpn_consent_missing_on_open` | W | — | `MainActivity` |
| `start_blocked_no_consent` | W | `caller`, `monitoring`, `accepted`, `filtering` | `VpnConsentGate` |
| `approval_notification_posted` / `_throttled` / `_not_permitted` | D | `caller` | `VpnConsentGate` |
| `gate_error` | E | `caller`, throwable | `VpnConsentGate` |

Levels follow the constitution's logging rule (`Timber.d/w/e` only).

Search: `adb logcat -s VpnConsent`.

## Approval notification

| Property | Value |
|---|---|
| Channel | existing `CHANNEL_MONITORING_SERVICE` (not the VPN-active `safeguard_vpn_channel`) |
| Small icon | an existing drawable other than `ic_launcher_foreground` (the VPN-active notification's icon, `ContentFilterVpnService.kt:244`); pick from `res/drawable` (e.g. a shield/warning icon), no new asset required (FR-020) |
| Id | `Constants.NOTIFICATION_ID_VPN_APPROVAL` (fixed → at most one) |
| Title / text | `vpn_approval_notif_title` / `vpn_approval_notif_text` |
| Tap | `MainActivity`, `EXTRA_NAV_TARGET = NAV_TARGET_VPN_DISCLOSURE`, `FLAG_IMMUTABLE` |
| Ongoing | no; `autoCancel = true` |
| Cancelled when | `vpnDisclosureAccepted` set (`VpnDisclosureViewModel.onAgree()`) |
