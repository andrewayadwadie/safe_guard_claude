# Research: Dedicated Safe Browsing (VPN) Disclosure and Consent

All findings verified against the working tree on 2026-11-16. No NEEDS CLARIFICATION remained in
Technical Context; items below record decisions and verified facts the plan depends on.

## R1 — Where the consent flag lives

- **Decision**: `PreferencesManager.vpnDisclosureAccepted`, encrypted `safeguard_prefs`, key
  `vpn_disclosure_accepted`, default false.
- **Rationale**: same store and lifecycle as `monitoringConsentGranted` (`PreferencesManager.kt:136-140`).
  `clearAll()` (`:370-372`) wipes the whole store, and it is called on logout
  (`AuthRepository.kt:170`) and account/device teardown (`AccountTeardownManager.kt:82`), so FR-003
  needs no extra clearing code.
- **Alternatives**: DataStore (new store for one boolean, separate lifecycle to clear); server-side
  consent (backend out of scope).

## R2 — No migration for existing installs

- **Decision**: `migrateMonitoringConsentIfNeeded()` (`:285-288`, called from
  `SafeGuardApplication.kt:46`) is left unchanged and never touches the new key.
- **Rationale**: FR-002 forbids inferring VPN consent from earlier state. Absent key = false = no
  consent, which is exactly the US4 starting state.
- **Alternatives**: grant to devices whose VPN was running (rejected by FR-002 and by the store's
  requirement for explicit consent).

## R3 — One gate helper, one-line guards

- **Decision**: `util/VpnConsentGate.kt`, an `object` with
  `allowStart(context: Context, caller: String): Boolean`. It resolves `PreferencesManager` through
  a Hilt `@EntryPoint` (`EntryPointAccessors.fromApplication`), returns `shouldRunVpn`, and on
  `false` logs `start_blocked_no_consent` and, if filtering is enabled, posts the approval
  notification (throttled). Any exception → logs and returns `false` (fail closed).
- **Rationale**: keeps every worker/receiver edit to a single line (owner guardrail) while logging
  and FR-019 live in one place. Works in `ServiceRestartReceiver`, which is not Hilt-injected.
  Precedent for `@EntryPoint`: `TextMonitoringAccessibilityService.kt:48`. An `@EntryPoint`
  interface is not a DI module; no module file changes.
- **Testability**: the decision and the throttle are two pure internal functions,
  `decide(monitoring, accepted): Boolean` and `shouldNotify(now, lastNotifiedAt): Boolean`,
  unit-tested with JUnit.
- **Constitution note**: the gate is a util `object`, not an injected repository. Rule 7 /
  Principle II ask services, workers and receivers to delegate logic to injected repositories;
  this is recorded as a deviation in plan.md Complexity Tracking (precedent: the service already
  reads `PreferencesManager.shouldRunMonitoring` directly).
- **Alternatives**: inject a `@Singleton` gate class into each site (adds fields, breaks
  one-line rule); put logging in `PreferencesManager` (mixes notification posting into storage).

## R4 — "App open" for FR-015

- **Fact**: on a child device `MonitoringService` is an always-on foreground service
  (`stopWithTask="false"`), so the app process normally outlives the UI. A process-scoped flag
  would therefore survive the parent closing the app and relaunching it from the launcher, and
  the disclosure would never come back: that breaks FR-015.
- **Decision**: decision point is Splash `onFinished` (the NavGraph start destination,
  `NavGraph.kt:176`, `:196-203`). "Dismissed this session" is an in-memory flag
  (`VpnDisclosureSession.dismissed`, an `object` in `VpnDisclosureViewModel.kt`) that
  `MainActivity.onCreate` **resets to false when `savedInstanceState == null`**, i.e. on every
  fresh UI launch (cold start, or launcher relaunch after the activity was finished), whether or
  not the process survived. Configuration changes and restoration from recents
  (`savedInstanceState != null`) keep it, and warm resumes do not call `onCreate` at all, so
  "Not now" is not undone by switching apps. A notification tap (FR-019) forces the disclosure
  regardless of the flag.
- **Alternatives**: process lifetime only (fails FR-015 because of the foreground service, see
  Fact); every `onStart` of `MainActivity` (re-shows after each app switch, too aggressive); a
  timestamp (adds state for no stated requirement).

## R5 — Service-side gate keeps `startForeground` first; residual tamper alert

- **Fact**: `onStartCommand` calls `startForeground(... buildNotification() ...)` (`:270-282`)
  before the consent gate (`:287-292`). On block it calls `stopSelf()`. `onDestroy` (`:1950-1975`)
  sends a `vpn_disconnected` tamper alert whenever `isContentFilteringEnabled && !isParent`
  and not revoked by a foreign VPN, with a cooldown.
- **Decision**: keep the order (Android requires `startForeground` within 5 s of
  `startForegroundService`, or the app crashes). Prevent the situation upstream: every
  app-initiated start is guarded before `startForegroundService` is called.
- **Residual**: a start the app did not initiate (user sets "Always-on VPN" to Haris in system
  settings, or a sticky restart in an unforeseen state) flashes the VPN-active notification and
  can produce one false "VPN disconnected" alert. Fixing it needs a change in `onDestroy`'s tamper
  condition, which the guardrails forbid. Flagged for the owner.
- **Alternatives**: `startForeground` with a neutral notification when consent is missing (changes
  notification-building code; still a visible notification); gate before `startForeground`
  (crash risk `ForegroundServiceDidNotStartInTimeException`).

- **Owner decision**: tracked in tasks.md T054 (accept the residual for system-initiated
  starts, or authorise a follow-up feature that touches tamper logic).

## R5b — Parent alert when an updated install loses its VPN (spec edge case)

- **Fact**: the update itself goes `MY_PACKAGE_REPLACED` → `TamperDetectionReceiver.kt:97-146` →
  `BootServiceStartWorker` (guarded by T023, so the VPN does not start). The service's own
  `onDestroy` tamper path is not reached on this path because the service is never started.
  However, `ProtectionMonitorWorker.kt:158-195` evaluates VPN status whenever
  `isContentFilteringEnabled` is true (it stays true on an updated install), using
  `ProtectionStatusHelper.isVpnConnected()` = `ContentFilterVpnService.isActive`
  (`ProtectionStatusHelper.kt:336-343`). Its saved baseline from before the update says VPN on;
  now it reads off, so it treats VPN as *newly disabled* and calls
  `alertParentProtectionDisabled` (HIGH severity, existing cooldown).
- **Result (recorded per spec)**: yes, an updated install that had the VPN running is expected to
  send the parent **one** "protection disabled" alert for the VPN after the update, until Safe
  Browsing consent is given. No `vpn_disconnected` tamper alert is expected from the service.
  The same alert fires once if a consented VPN is later stopped for any reason (existing
  behaviour).
- **Decision**: no change (tamper/protection logic is out of scope). The alert is accurate
  (filtering really is off) and supports FR-009's "reported as off". Recorded in quickstart B10
  and put to the owner in T054.

## R6 — `ServiceRestartReceiver` reads the encrypted store as plain prefs

- **Fact**: `ServiceRestartReceiver.kt:44-47` opens `safeguard_prefs` with
  `getSharedPreferences`, but `PreferencesManager` writes it through `EncryptedSharedPreferences`
  with AES256-SIV-encrypted keys (`PreferencesManager.kt:34-42`). Plain lookups of
  `is_logged_in` never match, so the receiver returns at its first check every time. Same pattern
  in `BootReceiver.checkLoginStatusDirect` (fallback only).
- **Decision**: add the guard anyway (fail-closed, cheap, future-proof); do not repair the
  receiver (not in scope, and repairing it would start services that do not start today).

## R7 — Approval notification (FR-019)

- **Decision**: posted from `VpnConsentGate` on a blocked start when `isContentFilteringEnabled`
  is true; fixed notification id `NOTIFICATION_ID_VPN_APPROVAL`; reuse the existing low-importance
  `CHANNEL_MONITORING_SERVICE` channel (`SafeGuardApplication.kt:~90`); tap → `MainActivity` with
  `EXTRA_NAV_TARGET = NAV_TARGET_VPN_DISCLOSURE`; `autoCancel = true`; throttled by
  `vpnApprovalNotifiedAt` to one post per 24 h; cancelled by `VpnDisclosureViewModel.onAgree()`.
  Skipped silently-but-logged when `POST_NOTIFICATIONS` is not granted.
- **Rationale**: fixed id gives "at most one" for free; reusing a channel avoids touching channel
  setup; low importance avoids a noisy pop-up on a child's phone while still sitting in the shade.
- **Alternatives**: `CHANNEL_ALERTS` (high importance with sound; wrong tone for a setup nudge);
  new channel (extra setup code, extra user-visible setting).

## R8 — Privacy policy source of truth

- **Fact**: the bundled page is `app/src/main/assets/websites/privacy-policy/index.html`
  (section 11 at `:313-333`), generated by `tools/legal-sites/build_sites.py` from
  `app/src/main/assets/privacy_policy.docx`; `tools/legal-sites/publish.ps1` publishes the hosted
  copy with out-of-band credentials (feature 007).
- **Decision**: edit section 11 in the HTML, and the same paragraph in the source used by the
  generator, so a regeneration does not revert it. The owner approves the legal wording and runs
  the publish step; nothing is deployed by the implementer.

## R9 — Wording gap in the approved disclosure (owner to confirm)

- **Fact**: the VPN routes 30+ public resolver addresses (`ContentFilterVpnService.kt:364-410`:
  Google, Cloudflare, Quad9, OpenDNS, Comodo, Level3, Verisign, AdGuard, CleanBrowsing) and sets
  the system resolvers to Google `8.8.8.8` and Cloudflare `1.1.1.1` (`:418-419`). Allowed queries
  are forwarded to the server they were addressed to (`forwardDnsQueryAsync`, `:1487`). Normal
  system lookups therefore go to Google/Cloudflare, but an app that sends DNS directly to, say,
  Quad9 has its allowed lookups answered by Quad9.
- **Decision**: keep the owner's verbatim text in the build (it is accurate for the device's own
  lookups). Raise to the owner: consider "public DNS services such as Google and Cloudflare".
  Changing DNS behaviour is out of scope.

## R10 — Stale class comment

- **Fact**: `ContentFilterVpnService.kt:37-45` says "All traffic is routed through the VPN". The
  builder routes only DNS resolver addresses (`:364-410`); other traffic never enters the tunnel.
- **Decision**: comment-only rewrite in phase 6 describing DNS-only routing, block → 0.0.0.0,
  allowed → forwarded to the addressed public resolver.
