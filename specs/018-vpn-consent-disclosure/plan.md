# Implementation Plan: Dedicated Safe Browsing (VPN) Disclosure and Consent

**Branch**: `018-vpn-consent-disclosure` (not yet created; work currently sits on `017-app-lock-enforcement`) | **Date**: 2026-11-16 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/018-vpn-consent-disclosure/spec.md`, plus the owner's
phase plan and guardrails (`/speckit.plan` input, 2026-11-16). Every file:line below was re-verified
against the working tree on 2026-11-16; implementation MUST re-verify again before each edit.

## Summary

Android's VPN dialog and the VPN service can today be reached on the strength of the general
monitoring consent alone. This feature adds a second, VPN-only consent flag, a dedicated
full-screen disclosure that is the only way to set it, and a single gate helper that every VPN
start path calls before starting the service. Without the flag, nothing starts, the attempt is
logged loudly under `VpnConsent`, and (when the parent's policy wants filtering) the child device
shows one "Safe Browsing needs approval" notification that opens the disclosure.

One sentence per change:

1. **State**: `PreferencesManager.vpnDisclosureAccepted` (default false, encrypted store, wiped by
   `clearAll()`, never set by the monitoring-consent migration) and
   `shouldRunVpn = shouldRunMonitoring && vpnDisclosureAccepted`.
2. **Disclosure**: new `VpnDisclosureScreen` + `VpnDisclosureViewModel`, one new route
   `vpn_disclosure/{origin}`, verbatim text, EN + AR strings, truthful VPN card text.
3. **UI gate**: the VPN card on Permissions Setup opens the disclosure whenever Safe Browsing is
   off; the system VPN dialog is launched only from the disclosure's "Agree & continue". Settings
   and Dashboard already reach the VPN only through Permissions Setup
   (`NavGraph.kt:368`, `:393`), so they are covered by the same change.
4. **Start gate**: one helper, `VpnConsentGate.allowStart(context, caller)`, called as a one-line
   guard at each of the 7 start sites and at the service's own `onStartCommand` gate.
5. **Existing installs + US5**: disclosure on every cold app open until accepted; Cancel/Back on
   the monitoring consent shows an in-screen "not set up" state instead of popping an empty stack.
6. **Truthfulness**: stale class comment, VPN card text, the consent "Web activity" line, and
   privacy-policy section 11 (bundled HTML; owner republishes the hosted copy).

## Technical Context

**Language/Version**: Kotlin 2.0.21, JDK 21, `jvmTarget = 17`

**Primary Dependencies**: Jetpack Compose + Material 3, Hilt 2.51.1, Navigation Compose,
Timber 5.0.1, AndroidX Security (`EncryptedSharedPreferences` via existing `PreferencesManager`).
All already present. **No new dependency, no Gradle change, no DI module change.**

**Storage**: two new keys in the existing encrypted `safeguard_prefs` store via
`PreferencesManager` (`vpn_disclosure_accepted`, `vpn_approval_notified_at`). No Room change.

**Testing**: JUnit + MockK under `app/src/test` for the pure gate decision and the 24 h
notification throttle (research R7). Manual device verification per [quickstart.md](./quickstart.md).

**Target Platform**: Android child devices, minSdk/targetSdk unchanged.

**Project Type**: single-module Android app (`app/`).

**Performance Goals**: none new; the gate is a few encrypted-prefs reads on paths that already do
the same.

**Constraints**: owner guardrails (below) are binding; only the listed edits in workers, receivers
and `ContentFilterVpnService`.

**Scale/Scope**: 3 new Kotlin files, ~13 modified files, 2 string files, 1 bundled HTML.

## Owner Guardrails (binding)

Do **not** touch: DNS/packet logic and blocklist code in `ContentFilterVpnService` (allowed there:
the class comment at `:37-45`, the gate at `:287-292`, a guard before the restart at `:1906`),
`AlertRepository` and alert payloads, ML pipeline, `TextMonitoringAccessibilityService`, tamper
detection logic, `TamperAlertWorker`, DI modules, Gradle dependencies, the unreachable
`SettingsViewModel` VPN code, any route not listed here. In workers and receivers the **only**
allowed change is a one-line guard. `./gradlew assembleDebug` after each phase; stop on failure.

## Constitution Check

*GATE: passes before Phase 0; re-checked after Phase 1 design (result: still passes).*

| Rule / Principle | Status | Note |
|---|---|---|
| I. Child Safety & Privacy | Pass | No new data leaves the device; consent flag is local. Data-flow note in spec. |
| II. MVVM state invariants (NON-NEGOTIABLE) | Pass | `VpnDisclosureViewModel` exposes one `StateFlow<VpnDisclosureUiState>` (`data class`, private `MutableStateFlow`, `asStateFlow()`, `update { copy() }`), collected with `collectAsStateWithLifecycle()`; one-shot effects in a separate `SharedFlow`. US5's `declined` flag is purely visual, screen-local state in `ConsentScreen` (no business logic, no repository call). |
| III. Two-role architecture | Pass | Child-side only; gate is local, works offline. |
| IV. Permission hygiene | Pass | VPN still requested only via `VpnService.prepare()` system dialog, now behind the disclosure. No manifest change. |
| V. Secrets | Pass | Nothing secret added. Hosted-policy publish uses feature 007's out-of-band credentials, run by the owner. |
| Rule 1 (feature sub-package with VM/UiState/Screen) | **Deviation** | Disclosure lives in `presentation/setup/` next to `ConsentScreen`; `VpnDisclosureUiState` is declared inside `VpnDisclosureViewModel.kt`, not its own file. See Complexity Tracking. |
| Rule 2 (`@HiltViewModel`) | Pass | `VpnDisclosureViewModel` is `@HiltViewModel`. |
| Rule 3 (`@Singleton` repos) | Pass | No repository added. |
| Rule 4 (API call chain) | N/A | No API call. |
| Rule 5 (tokens) | Pass | Not touched. |
| Rule 6 (special permissions via system routing) | Pass | Unchanged: system VPN dialog. |
| Rule 7 (services delegate) | **Deviation** | No logic is added to the service, workers or receivers, but they delegate to `VpnConsentGate`, a util `object` reached via `@EntryPoint`, not to an injected repository. See Complexity Tracking. |
| Rule 8 (workers) | Pass | No worker added. |
| Rule 9 (`NetworkResult`) | N/A | |
| Rule 10 (Snackbar for errors) | Pass | No error dialogs; disclosure is a screen, not an `AlertDialog`. |
| Rule 11 (ProGuard for new components) | Pass | No new Service/Receiver/Worker. `@EntryPoint` interface is kept by Hilt's own rules. |
| Rule 12 (`noCompress "tflite"`) | Pass | Untouched. |
| Logging rule (Timber in non-service code) | Pass | `Timber.tag("VpnConsent")` with `d`/`w`/`e` levels only; Timber is planted in `Application.onCreate`, before any receiver runs. |

## Project Structure

### Documentation (this feature)

```text
specs/018-vpn-consent-disclosure/
├── spec.md
├── plan.md              # this file
├── research.md          # Phase 0
├── data-model.md        # Phase 1
├── quickstart.md        # Phase 1 (manual verification)
├── contracts/
│   ├── vpn-consent-gate.md      # gate helper + call-site contract + log format
│   └── vpn-disclosure-route.md  # route, origins, results, notification intent
└── checklists/requirements.md
```

### Source Code (repository root)

```text
app/src/main/java/com/safeguard/parentalcontrol/
├── util/
│   ├── PreferencesManager.kt         MODIFY  flag, shouldRunVpn, notified-at
│   ├── Constants.kt                  MODIFY  keys, nav target, notification id
│   └── VpnConsentGate.kt             CREATE  gate + log + approval notification + @EntryPoint
├── presentation/
│   ├── setup/
│   │   ├── VpnDisclosureScreen.kt    CREATE
│   │   ├── VpnDisclosureViewModel.kt CREATE
│   │   ├── ConsentScreen.kt          MODIFY  DisclosureItem -> internal; US5 declined state
│   │   ├── PermissionsSetupScreen.kt MODIFY  VPN card opens disclosure, off text, isRequired=false
│   │   └── PermissionsSetupViewModel.kt MODIFY  Safe Browsing state, guard in startVpnService
│   ├── navigation/NavGraph.kt        MODIFY  new route, Splash branch, consent back
│   └── MainActivity.kt               MODIFY  reset session flag on fresh onCreate, pass needsVpnDisclosure, handle notification target
├── service/ContentFilterVpnService.kt MODIFY comment :37-45, gate :287-292, guard :1906
├── worker/SyncWorker.kt              MODIFY  one-line guard (in startVpnService, :270)
└── receiver/
    ├── BootReceiver.kt               MODIFY  one-line guard (:72)
    ├── BootServiceStartWorker.kt     MODIFY  one-line guard (:49)
    └── ServiceRestartReceiver.kt     MODIFY  one-line guard (:74)
app/src/main/res/values/strings.xml, values-ar/strings.xml   MODIFY
app/src/main/assets/websites/privacy-policy/index.html       MODIFY  section 11
```

**Structure Decision**: single Android module, existing layout. No new package.

## Files to CREATE vs MODIFY, per phase

Each phase ends with `./gradlew assembleDebug`. Stop on failure.

### Phase 1 — Consent state

CREATE: none. MODIFY: `util/PreferencesManager.kt`, `util/Constants.kt`.

- `Constants.kt`: `KEY_VPN_DISCLOSURE_ACCEPTED = "vpn_disclosure_accepted"`,
  `KEY_VPN_APPROVAL_NOTIFIED_AT = "vpn_approval_notified_at"`.
- `PreferencesManager.kt`: after `monitoringConsentGranted` (`:136-140`) add
  `var vpnDisclosureAccepted: Boolean` (encrypted, default false) with the same "Cleared on logout
  by clearAll()" comment; after `shouldRunMonitoring` (`:148-149`) add
  `val shouldRunVpn get() = shouldRunMonitoring && vpnDisclosureAccepted`; add
  `var vpnApprovalNotifiedAt: Long`. `migrateMonitoringConsentIfNeeded()` (`:285-288`) is **not**
  changed and MUST NOT set the new flag (research R2).
- Logout / account deletion / unpair: covered by `clearAll()` (`:370-372`, callers
  `AuthRepository.kt:170`, `AccountTeardownManager.kt:82`), which clears the whole encrypted store.

### Phase 2 — Disclosure UI

CREATE: `presentation/setup/VpnDisclosureScreen.kt`, `presentation/setup/VpnDisclosureViewModel.kt`.
MODIFY: `presentation/setup/ConsentScreen.kt` (`DisclosureItem` `:165` `private` → `internal`),
`presentation/navigation/NavGraph.kt` (route `vpn_disclosure/{origin}`), `res/values/strings.xml`,
`res/values-ar/strings.xml`.

- Screen: same `Scaffold`/theme/spacing as `ConsentScreen`; title, intro, five `DisclosureItem`
  rows, primary `Button` "Agree & continue", `TextButton` "Not now". System Back = "Not now".
  Fully scrollable; RTL via existing `LocaleHelper`.
- ViewModel: exposes `StateFlow<VpnDisclosureUiState>` (`origin`, `alreadyAccepted`,
  `isLaunchingVpnDialog`; data class declared in the same file) plus a `SharedFlow` of one-shot
  events. `onShown()` logs `disclosure_shown origin=…`; `onAgree()` sets the flag, cancels the
  approval notification, logs `accepted`, then emits either `LaunchVpnDialog(prepareIntent)` or,
  if `prepare()` is already null, starts the VPN; `onVpnDialogResult(granted)` starts the VPN and
  sets `isContentFilteringEnabled = true` when granted; `onNotNow()` logs `declined`, sets
  `VpnDisclosureSession.dismissed`. Contract: [contracts/vpn-disclosure-route.md](./contracts/vpn-disclosure-route.md).
- Strings: `vpn_disclosure_*` (title, intro, 5 bullets, 2 buttons), `permissions_vpn_desc`
  replaced (EN `:196`, AR `:188`), new `permissions_vpn_off`, `consent_web_detail` replaced (EN
  `:176`, AR `:168`), US5 strings, notification strings. AR text is the spec's proposed text,
  pending owner approval before release.

### Phase 3 — Gate the UI

CREATE: none. MODIFY: `PermissionsSetupScreen.kt`, `PermissionsSetupViewModel.kt`, `NavGraph.kt`.

- `PermissionsSetupViewModel.checkPermissions()` (`:154`): new
  `safeBrowsingOn = vpnDisclosureAccepted && hasVpnPermission() && ContentFilterVpnService.isVpnRunning(context)`
  (spec Key Entity "on") drives `vpnPermissionGranted` in UI state and the progress count. A
  legacy install that holds the OS permission but no consent now shows **off**.
- `allRequired` (`:176-182`): **remove** the VPN term (FR-009: Safe Browsing off must not block
  setup or trigger the red `permissions_incomplete_notice`). The VPN card's `isRequired`
  (`PermissionsSetupScreen.kt:331`) becomes `false` so its badge matches.
- Auto-start (`:215-221`): condition becomes `!isParent && vpnDisclosureAccepted && hasVpnPermission() && isContentFilteringEnabled && !vpnAutoStartAttempted`.
- `requestVpnPermission()` (`:236-246`): no longer called from the card; kept for nothing else →
  removed if unused after the change (only caller is the card at `PermissionsSetupScreen.kt:333`).
- `startVpnService()` (`:261`): one-line guard
  `if (!VpnConsentGate.allowStart(context, "PermissionsSetupViewModel")) return`.
- `PermissionsSetupScreen.kt:325-334`: description = on ? `permissions_vpn_desc` :
  `permissions_vpn_off`; `onRequestPermission` → new callback `onOpenVpnDisclosure()`.
- `NavGraph.kt` Permissions Setup composable (`:321-341`): pass
  `onOpenVpnDisclosure = { navController.navigate(VpnDisclosure.createRoute("setup")) }`.
- Return from disclosure: the ViewModel's existing permission polling
  (`startPermissionPolling()`, `PermissionsSetupViewModel.kt:142-149`, calls `checkPermissions()`
  every `PERMISSION_CHECK_INTERVAL_MS`) refreshes the card; no new hook needed.

**Deviation from owner's phase-3 wording (spec wins)**: the card opens the disclosure whenever
Safe Browsing is off, not only when the flag is false. Spec FR-004 and the edge case "agreed then
cancelled the system dialog" require the disclosure to precede *every* system VPN dialog. With
the flag already true, "Agree & continue" goes straight on to the dialog without re-logging
`accepted`.

**Implementation note (2026-11-16)**: `PermissionsSetupScreen` auto-navigates to Dashboard
500 ms after `allRequiredPermissionsGranted` turns true during the setup flow. With the VPN term
removed from `allRequired`, that would skip the VPN card as soon as every other permission is
granted. Auto-navigation therefore now also requires Safe Browsing on; after a decline the
manual "Continue" button is shown (FR-009 holds). The VPN card's "Active" button does nothing
while on (there is nothing left to request).

### Phase 4 — Gate every start path

CREATE: `util/VpnConsentGate.kt`. MODIFY: `ContentFilterVpnService.kt`, `SyncWorker.kt`,
`BootReceiver.kt`, `BootServiceStartWorker.kt`, `ServiceRestartReceiver.kt`.

| Site | Verified line | One-line change |
|---|---|---|
| `PermissionsSetupViewModel.startVpnService` | `:261` | done in phase 3 |
| `SyncWorker.startVpnService` | `:270` (callers `:218`, `:238`) | `if (!VpnConsentGate.allowStart(applicationContext, "SyncWorker")) return` as first line, covering both callers |
| `BootReceiver` | `:72` | `if (contentFilteringEnabled && VpnConsentGate.allowStart(context, "BootReceiver"))` |
| `BootServiceStartWorker` | `:49` | `if (preferencesManager.isContentFilteringEnabled && VpnConsentGate.allowStart(appContext, "BootServiceStartWorker"))` |
| `ServiceRestartReceiver` | `:74` | `&& VpnConsentGate.allowStart(context, "ServiceRestartReceiver")` appended to the condition |
| `ContentFilterVpnService.onStartCommand` | `:287-292` | `if (!preferencesManager.shouldRunMonitoring)` → `if (!VpnConsentGate.allowStart(this, "ContentFilterVpnService"))`; existing `stopSelf()`/`START_NOT_STICKY` kept |
| `ContentFilterVpnService.onTimeout` | `:1906` | `if (!VpnConsentGate.allowStart(applicationContext, "ContentFilterVpnService.onTimeout")) { super.onTimeout(startId, fgsType); return }` — single statement placed before the `try` |

`startForeground` ordering in `onStartCommand` (`:270-282`) stays as is (Android requires it
within 5 s of `startForegroundService`). Residual consequence: see research R5.

`VpnConsentGate` contract: [contracts/vpn-consent-gate.md](./contracts/vpn-consent-gate.md).

### Phase 5 — Existing installs (US4), approval notification (FR-019), monitoring-consent Cancel (US5)

CREATE: none. MODIFY: `MainActivity.kt`, `NavGraph.kt`, `ConsentScreen.kt`, `Constants.kt`.

- **US4 / FR-015**: `MainActivity` computes
  `needsVpnDisclosure = !isParent && shouldRunMonitoring && !vpnDisclosureAccepted` and passes it
  to `NavGraph`, the same way it passes `isLoggedIn`. Splash `onFinished` (`NavGraph.kt:198-203`)
  navigates to `vpn_disclosure/app_start` (popping Splash) when it is true, the session has not
  dismissed it and no notification request is pending, else to the existing target. Agree or
  "Not now" from `app_start` → Dashboard, popping the disclosure. "Session" = one fresh UI launch:
  `MainActivity.onCreate` resets `VpnDisclosureSession.dismissed` when `savedInstanceState == null`,
  because the always-on `MonitoringService` keeps the process alive (research R4).
- **FR-019 tap target**: `Constants.NAV_TARGET_VPN_DISCLOSURE`; `MainActivity.handleDeepLinkIntent`
  (`:149`) recognises it, sets `VpnDisclosureSession.notificationRequestPending`, and asks
  `NavGraph` to open `vpn_disclosure/notification` (it bypasses the session-dismissed flag because
  the user asked for it). On a cold start this request wins over the `app_start` check, so only
  one disclosure is shown.
- **US5 / FR-017**: `ConsentScreen` gets a local `declined` state. Cancel (`:157`) and a
  `BackHandler` set it; in that state the screen shows the "Monitoring is not set up" title, body
  and "Review consent" button, which clears the state. `NavGraph.kt:315`
  (`onNavigateBack = popBackStack()`) is no longer called from Cancel; no new route.

### Phase 6 — Truthfulness and verification

MODIFY: `ContentFilterVpnService.kt:37-45` (comment only: "Only DNS queries are routed through the
VPN… allowed lookups are forwarded to public DNS (Google, Cloudflare)… blocked lookups get
0.0.0.0" — the current "All traffic is routed through the VPN" line is the stale claim; exact
wording re-derived from `startVpn()` routes before editing), `assets/websites/privacy-policy/index.html`
section 11 (`:313-333`), and the corresponding paragraph in `app/src/main/assets/privacy_policy.docx`
source if the site is regenerated via `tools/legal-sites/build_sites.py` (research R8).

Then: full string sweep in both locales (spec audit list), `./gradlew assembleDebug`, unit tests,
manual verification ([quickstart.md](./quickstart.md)).

## Logging

One tag, `VpnConsent`, `Timber.tag("VpnConsent")`, levels `d`/`w`/`e` only. Events and fields
in [contracts/vpn-consent-gate.md](./contracts/vpn-consent-gate.md) (that table is authoritative):
`disclosure_shown origin=…`, `accepted origin=… first=…`, `declined origin=…`,
`vpn_dialog_result granted=…`, `vpn_consent_missing_on_open` (warning),
`start_blocked_no_consent caller=… monitoring=… accepted=… filtering=…` (warning),
`approval_notification_posted|_throttled|_not_permitted caller=…`, `gate_error caller=…` (error).

## Risks surfaced by the re-verification

1. **False tamper alert on the service's own gate** (R5). If anything starts
   `ContentFilterVpnService` without consent (e.g. Android "Always-on VPN" set to Haris by hand),
   `onStartCommand` shows the VPN-active notification for a moment, `stopSelf()`s, and
   `onDestroy` (`:1950-1975`) sends the parent a "VPN disconnected" tamper alert (cooldown-limited),
   because it keys on `isContentFilteringEnabled`, not consent. Fixing it means touching tamper
   logic, which is out of bounds. All app-initiated paths are guarded upstream, so this is limited
   to system-initiated starts (spec E10, recorded as a known FR-005 residual). **Owner decision
   tracked in T054.**
1b. **One "protection disabled" alert after update** (R5b). On an updated install that had the VPN
   running, `ProtectionMonitorWorker` sees VPN go from on to off and alerts the parent once. This
   is the result the spec edge case asked the plan to record. Accurate, no change; owner informed
   via T054.
1c. **Ungated but unreachable starts in `SettingsViewModel`** (`:327`, `:408`). Guardrail forbids
   touching the file; the static invariant lists them as exceptions conditional on T049 proving
   they have no caller.
2. **`ServiceRestartReceiver` is effectively dead** (R6). It reads the encrypted `safeguard_prefs`
   file with plain `getSharedPreferences` (`:44-47`), so `is_logged_in` is never found and it
   returns early every time. The guard is still added; the receiver is not fixed (out of scope).
3. **Legacy installs lose filtering until someone agrees.** Intended (US4), mitigated by the
   every-open disclosure and the approval notification.

## Complexity Tracking

| Violation | Why needed | Simpler alternative rejected because |
|---|---|---|
| Rule 1: disclosure in `presentation/setup/`; `VpnDisclosureUiState` declared inside `VpnDisclosureViewModel.kt` instead of its own file | It is a step of the existing setup flow, beside `ConsentScreen`/`ConsentViewModel` (same precedent); the UiState is three fields. Principle II itself is fully met (StateFlow of a data class) | A new `presentation/vpndisclosure/` package with a three-field UiState file splits the two consent screens apart for no gain |
| Rule 7 / Principle II service-layer delegation: service, workers and receivers delegate to `VpnConsentGate` (util `object`), not an injected repository | The owner guardrail allows only one-line guards in workers/receivers; a repository would need injected fields (and `@AndroidEntryPoint` in `ServiceRestartReceiver`). The gate holds no network or Room access, only a prefs read, a log and a local notification | Injecting a `@Singleton` gate/repository into each site breaks the one-line guardrail; precedent: the service already reads `PreferencesManager.shouldRunMonitoring` directly |
| `@EntryPoint` interface inside `VpnConsentGate.kt` | `ServiceRestartReceiver` is not Hilt-injected; a one-line guard there needs `PreferencesManager` without adding fields or an `@AndroidEntryPoint` | Adding `@AndroidEntryPoint` + `@Inject` field to the receiver breaks the "one-line guard only" guardrail; precedent: `TextMonitoringAccessibilityService.kt:48` |
| Splash `onFinished` edited (route not in owner's list) | US4/FR-015 needs a decision point on cold app open; Splash is the only cold-launch destination | Checking in Dashboard would flash the dashboard first and duplicate logic for parent/child |
