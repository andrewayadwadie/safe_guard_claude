# Data Model: Dedicated Safe Browsing (VPN) Disclosure and Consent

All state is local to the child device, in the existing encrypted `safeguard_prefs` store via
`PreferencesManager`, except the session flag, which is in memory.

## Persisted fields

| Field | Key | Type | Default | Written by | Cleared by |
|---|---|---|---|---|---|
| `vpnDisclosureAccepted` | `vpn_disclosure_accepted` | Boolean | `false` | `VpnDisclosureViewModel.onAgree()` only | `clearAll()` (logout, account deletion, device teardown); app-data clear |
| `vpnApprovalNotifiedAt` | `vpn_approval_notified_at` | Long (epoch ms) | `0` | `VpnConsentGate` when it posts the approval notification | `clearAll()` |

Validation rules:
- `vpnDisclosureAccepted` MUST NOT be written by `migrateMonitoringConsentIfNeeded()`, by any
  worker, receiver or service, or because `VpnService.prepare()` returns null (FR-002).
- No code path sets it back to `false` except `clearAll()` (no in-app withdrawal; spec assumption).

## Derived values

| Name | Definition | Used by |
|---|---|---|
| `shouldRunVpn` | `shouldRunMonitoring && vpnDisclosureAccepted` (where `shouldRunMonitoring = isLoggedIn && isDeviceRegistered && monitoringConsentGranted`) | `VpnConsentGate` |
| `safeBrowsingOn` (UI) | `vpnDisclosureAccepted && VpnService.prepare(context) == null && ContentFilterVpnService.isVpnRunning(context)` (spec Key Entity: consent + OS permission + VPN running) | Permissions Setup card text and progress count. **Not** part of `allRequired` (FR-009) |
| `vpnStartAllowedForAutoStart` | `vpnDisclosureAccepted && VpnService.prepare(context) == null` | Permissions Setup auto-start condition only |
| `needsVpnDisclosure` (app open) | `!isParent && shouldRunMonitoring && !vpnDisclosureAccepted` | `MainActivity` → Splash branch |

## In-memory state

| Name | Scope | Meaning |
|---|---|---|
| `VpnDisclosureSession.dismissed` | UI session: reset by `MainActivity.onCreate` when `savedInstanceState == null` (research R4) | "Not now" was tapped since the UI was last opened fresh; suppresses the app-open disclosure until the next fresh launch, even if the process stays alive. Not consulted for the VPN card or the notification tap. |
| `VpnDisclosureSession.notificationRequestPending` | process | An approval-notification tap is waiting to open the disclosure; Splash skips its `app_start` branch while true (one disclosure only). |
| `VpnDisclosureUiState` | ViewModel | `origin`, `alreadyAccepted`, `isLaunchingVpnDialog` (contracts/vpn-disclosure-route.md) |

## Safe Browsing state (as displayed)

```text
            ┌──────────────── Agree & continue ────────────────┐
            │                                                   ▼
 [off: not decided] ──Not now──▶ [off: declined] ──Agree──▶ [consented, dialog pending]
                                                                │          │
                                                    dialog OK   │          │ dialog cancelled
                                                                ▼          ▼
                                                             [on]   [off: dialog cancelled]
                                                                           │
                                                                     card tap → disclosure → Agree → dialog
```

- "off" states all show `permissions_vpn_off`; "on" shows `permissions_vpn_desc`.
- `[consented, dialog pending]` and `[off: dialog cancelled]` have `vpnDisclosureAccepted = true`
  but no OS permission. Background paths may then pass the consent gate and still fail the
  existing `VpnService.prepare()` / `establish()` checks, exactly as today.
- Logout from any state → `[off: not decided]` on next login.
