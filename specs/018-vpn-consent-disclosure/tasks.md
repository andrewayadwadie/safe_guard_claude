---

description: "Task list for feature 018: Dedicated Safe Browsing (VPN) Disclosure and Consent"
---

# Tasks: Dedicated Safe Browsing (VPN) Disclosure and Consent

**Input**: Design documents from `/specs/018-vpn-consent-disclosure/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/vpn-consent-gate.md, contracts/vpn-disclosure-route.md, quickstart.md

**Tests**: Unit tests only for the pure gate decision and 24 h throttle (plan Technical Context, research R3/R7). Everything else is verified manually per quickstart.md.

**Organization**: Grouped by user story. Owner rule: run `./gradlew assembleDebug` at the end of every phase and **stop on failure**. Before each phase, list the files to CREATE vs MODIFY (plan.md "Files to CREATE vs MODIFY"). Re-verify every file:line before editing; lines below were verified 2026-11-16.

**Guardrails (binding, from plan.md)**: do not touch DNS/packet/blocklist code in `ContentFilterVpnService` (only the class comment, the `onStartCommand` gate and the `onTimeout` guard), `AlertRepository`/alert payloads, ML pipeline, `TextMonitoringAccessibilityService`, tamper detection logic, `TamperAlertWorker`, DI modules, Gradle dependencies, unreachable `SettingsViewModel` VPN code, any route not listed in plan.md. In workers and receivers the ONLY change is a one-line guard.

**Base path**: `app/src/main/java/com/safeguard/parentalcontrol/` is abbreviated `…/` below.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: US1–US5 from spec.md

---

## Phase 1: Setup

**Purpose**: Isolate the work on its own branch.

- [X] T001 Create and switch to branch `018-vpn-consent-disclosure` from the current HEAD (`git switch -c 018-vpn-consent-disclosure`); confirm `git status` is clean apart from `specs/018-vpn-consent-disclosure/`, `.specify/feature.json` and `CLAUDE.md`; then refresh the agent context (`/speckit-agent-context-update`) so `CLAUDE.md` names feature 018 instead of 017

---

## Phase 2: Foundational (Blocking Prerequisites) — owner phase 1 + gate core

**Purpose**: Consent state and the single start gate every story depends on.

**⚠️ CRITICAL**: No user story work can begin until this phase builds.

- [X] T002 [P] Add `KEY_VPN_DISCLOSURE_ACCEPTED = "vpn_disclosure_accepted"`, `KEY_VPN_APPROVAL_NOTIFIED_AT = "vpn_approval_notified_at"`, `NAV_TARGET_VPN_DISCLOSURE = "vpn_disclosure"` and `NOTIFICATION_ID_VPN_APPROVAL` (e.g. `5005`; `Constants.kt:88-96` uses 1001-5004 — grep the whole tree for the chosen value first) to `…/util/Constants.kt`, next to `KEY_MONITORING_CONSENT_GRANTED` (`:31`) and the existing `NAV_TARGET_ALERTS`
- [X] T003 In `…/util/PreferencesManager.kt` add, directly after `monitoringConsentGranted` (`:136-140`), `var vpnDisclosureAccepted: Boolean` (encryptedPrefs, default `false`) with a KDoc comment "Set only by the Safe Browsing disclosure's Agree action. Cleared on logout by clearAll(). Never set by migrateMonitoringConsentIfNeeded()."; add `var vpnApprovalNotifiedAt: Long` (default `0L`); after `shouldRunMonitoring` (`:148-149`) add `val shouldRunVpn: Boolean get() = shouldRunMonitoring && vpnDisclosureAccepted`. Do NOT modify `migrateMonitoringConsentIfNeeded()` (`:285-288`) or `clearAll()` (`:370-372`)
- [X] T004 Create `…/util/VpnConsentGate.kt` per contracts/vpn-consent-gate.md: `object VpnConsentGate` with a nested `@EntryPoint @InstallIn(SingletonComponent::class) interface GateEntryPoint { fun preferencesManager(): PreferencesManager }` (pattern: `…/service/TextMonitoringAccessibilityService.kt:48`); `internal fun decide(monitoring: Boolean, accepted: Boolean): Boolean`; `fun allowStart(context: Context, caller: String): Boolean` that returns `decide(prefs.shouldRunMonitoring, prefs.vpnDisclosureAccepted)` (equal to `shouldRunVpn`), on `false` logs `Timber.tag("VpnConsent").w("start_blocked_no_consent caller=%s monitoring=%s accepted=%s filtering=%s", …)` and returns `false`, and on any exception logs `gate_error caller=…` at error level and returns `false`. Leave a clearly named private hook `maybePostApprovalNotification(context, prefs, caller)` as a no-op for T028
- [X] T005 [P] Create `app/src/test/java/com/safeguard/parentalcontrol/util/VpnConsentGateTest.kt` (JUnit) covering `decide`: false/false, true/false, false/true → false; true/true → true
- [X] T006 Phase checkpoint: `./gradlew assembleDebug` and `./gradlew testDebugUnitTest --tests "*VpnConsentGateTest*"`; stop on failure

**Checkpoint**: flag exists, defaults to false, gate compiles and is unit-tested; app behaviour unchanged.

---

## Phase 3: User Story 1 — Dedicated disclosure before the system VPN dialog (Priority: P1) 🎯 MVP — owner phase 2 + agree half of phase 3

**Goal**: Tapping the VPN card shows the dedicated disclosure; only "Agree & continue" leads to Android's VPN dialog; approving turns Safe Browsing on.

**Independent Test**: quickstart.md A1 and A4: fresh child setup → tap VPN card → disclosure (no Android dialog) → Agree → Android dialog → OK → key icon; logcat `disclosure_shown origin=setup`, `accepted origin=setup first=true`.

- [X] T007 [P] [US1] Add English strings to `app/src/main/res/values/strings.xml` in a new `<!-- Safe Browsing (VPN) disclosure -->` block after the consent block (`:165-180`): `vpn_disclosure_title`, `vpn_disclosure_intro`, `vpn_disclosure_point_local`, `vpn_disclosure_point_dns_only`, `vpn_disclosure_point_blocked_alert`, `vpn_disclosure_point_public_dns`, `vpn_disclosure_point_no_ads`, `vpn_disclosure_agree` ("Agree &amp; continue"), `vpn_disclosure_not_now`, using the spec's "Approved Text" verbatim (escape `'` as `\'`, `&` as `&amp;`)
- [X] T008 [P] [US1] Add the same keys to `app/src/main/res/values-ar/strings.xml` after the consent block (`:158-172`) with the Arabic from spec "Text Pending Approval" (mark the block with `<!-- 018: pending owner approval -->`)
- [X] T009 [P] [US1] In `…/presentation/setup/ConsentScreen.kt` change `private fun DisclosureItem(` (`:165`) to `internal fun DisclosureItem(`; no other change in this task
- [X] T010 [US1] Add `data object VpnDisclosure : Screen("vpn_disclosure/{origin}") { fun createRoute(origin: String) = "vpn_disclosure/$origin" }` to the `Screen` sealed class in `…/presentation/navigation/NavGraph.kt` (after `Consent`, `:78`), plus constants `ORIGIN_SETUP = "setup"`, `ORIGIN_APP_START = "app_start"`, `ORIGIN_NOTIFICATION = "notification"` in its companion or as top-level `const val`s in the same file
- [X] T011 [US1] Create `…/presentation/setup/VpnDisclosureViewModel.kt`: `@HiltViewModel class VpnDisclosureViewModel @Inject constructor(application: Application, private val preferencesManager: PreferencesManager) : AndroidViewModel(application)`; in the same file `data class VpnDisclosureUiState(val origin: String = "", val alreadyAccepted: Boolean = false, val isLaunchingVpnDialog: Boolean = false)` exposed as `StateFlow` (private `MutableStateFlow`, public `asStateFlow()`, changes only via `_uiState.update { it.copy(...) }`, Constitution Principle II); sealed `VpnDisclosureEvent { data class LaunchVpnDialog(val intent: Intent); data object Done }` exposed as `SharedFlow`; top-level `object VpnDisclosureSession { @Volatile var dismissed = false; @Volatile var notificationRequestPending = false }` (research R4); functions `onShown(origin)`, `onAgree(origin)`, `onVpnDialogResult(granted)`, `onNotNow(origin)` exactly as contracts/vpn-disclosure-route.md "ViewModel state" and "ViewModel events"; private `startVpn()` that first calls `if (!VpnConsentGate.allowStart(context, "VpnDisclosureViewModel")) return`, then `startForegroundService`/`startService` with `Intent(context, ContentFilterVpnService::class.java)` and sets `preferencesManager.isContentFilteringEnabled = true` (mirror `PermissionsSetupViewModel.startVpnService`, `:261-274`). All logs via `Timber.tag("VpnConsent")` at `d`/`w`/`e` only. Leave a `// T030: cancel approval notification` line in `onAgree`
- [X] T012 [US1] Create `…/presentation/setup/VpnDisclosureScreen.kt`: `@Composable fun VpnDisclosureScreen(origin: String, onDone: () -> Unit, viewModel: VpnDisclosureViewModel = hiltViewModel())` reusing `ConsentScreen`'s Scaffold/TopAppBar/padding/typography; vertically scrollable column with title, intro, five `DisclosureItem`s (icons e.g. `Icons.Default.PhoneAndroid`, `Dns`, `NotificationsActive`, `Public`, `Block`), primary `Button` (agree) and `TextButton` (not now), both `enabled = !uiState.isLaunchingVpnDialog` where `val uiState by viewModel.uiState.collectAsStateWithLifecycle()`; `LaunchedEffect(Unit) { viewModel.onShown(origin) }`; `BackHandler { viewModel.onNotNow(origin) }`; `rememberLauncherForActivityResult(StartActivityForResult())` that calls `onVpnDialogResult(result.resultCode == Activity.RESULT_OK)`; collect events: `LaunchVpnDialog` → launch, `Done` → `onDone()`. No checkbox, no `AlertDialog`
- [X] T013 [US1] Register the route in `…/presentation/navigation/NavGraph.kt` with a `navArgument("origin") { type = NavType.StringType }`; `onDone` for `setup` = `navController.popBackStack()`; for `app_start` and `notification` = `navController.navigate(Screen.Dashboard.route) { popUpTo(Screen.VpnDisclosure.route) { inclusive = true } }` when nothing useful is below (use `navController.previousBackStackEntry == null`), else `popBackStack()`
- [X] T014 [US1] In `…/presentation/setup/PermissionsSetupScreen.kt` add parameter `onOpenVpnDisclosure: () -> Unit` to `PermissionsSetupScreen(` (`:47`) and change the VPN `PermissionCard`'s `onRequestPermission` (`:332-334`) from `viewModel.requestVpnPermission()` to `onOpenVpnDisclosure()`; in `NavGraph.kt` Permissions Setup composable (`:332-340`) pass `onOpenVpnDisclosure = { navController.navigate(Screen.VpnDisclosure.createRoute(ORIGIN_SETUP)) }`
- [X] T015 [US1] In `…/presentation/setup/PermissionsSetupViewModel.kt`: delete `requestVpnPermission()` (`:236-246`) if `grep -rn "requestVpnPermission" app/src/main` shows no remaining caller; delete the now-unused `RequestVpnPermission` event (`:78`), its handler in `PermissionsSetupScreen.kt` (`:100-102`), the `vpnPermissionLauncher` (`:57-61`) and `onVpnPermissionResult` (`:251-256`) only if each has no other caller (grep each first)
- [X] T016 [US1] Phase checkpoint: `./gradlew assembleDebug`; stop on failure. Manual: quickstart A1 + A4

**Checkpoint**: Disclosure is the only path from the VPN card to Android's dialog (MVP for the store's core requirement).

---

## Phase 4: User Story 2 — Decline, stay off everywhere, re-open (Priority: P1) — owner phase 3 (decline half) + phase 4

**Goal**: "Not now" leaves Safe Browsing visibly off; the same disclosure re-opens from the card; no path starts the VPN without consent; blocked starts are logged and (when the parent wants filtering) surface one approval notification.

**Independent Test**: quickstart A2, A3, B9, B12, B13, B14, B18, B20 and the D static invariant.

### UI state

- [X] T017 [P] [US2] Add `permissions_vpn_off` ("Safe Browsing is off. Tap to review and turn on.") to `app/src/main/res/values/strings.xml` and its Arabic to `app/src/main/res/values-ar/strings.xml`, next to `permissions_vpn_desc` (EN `:196`, AR `:188`)
- [X] T018 [US2] In `…/presentation/setup/PermissionsSetupViewModel.kt` `checkPermissions()` (`:154`): compute `val vpnAllowed = preferencesManager.vpnDisclosureAccepted && hasVpnPermission()` and `val safeBrowsingOn = vpnAllowed && ContentFilterVpnService.isVpnRunning(context)` (data-model.md); use `safeBrowsingOn` for the UI-state field (`:192`) and the log line (`:208`); **remove** the VPN term from `allRequired` (`:176-182`) per FR-009 and update the comment block above it (`:168-175`); change the auto-start condition (`:215`) to use `vpnAllowed` instead of `vpnPermissionGranted`
- [X] T019 [US2] In `…/presentation/setup/PermissionsSetupScreen.kt` VPN card (`:326-334`): `description = if (uiState.vpnPermissionGranted) viewModel.getVpnDescription() else stringResource(R.string.permissions_vpn_off)`; set the card's `isRequired` (`:331`) to `false` (FR-009); tapping the card while it shows granted does nothing new (existing `PermissionCard` behaviour), while off it opens the disclosure (T014). Verify the progress count (`:202-213`) still reads the same state field and that declining leaves the "Continue" button (not "Skip for now" + red notice) when every other permission is granted
- [X] T020 [US2] Guard `startVpnService()` in `…/presentation/setup/PermissionsSetupViewModel.kt` (`:261`): first line `if (!VpnConsentGate.allowStart(context, "PermissionsSetupViewModel")) return`

### Start-path guards (one line each; nothing else in these files)

- [X] T021 [P] [US2] `…/worker/SyncWorker.kt` `startVpnService()` (`:270`): first line `if (!VpnConsentGate.allowStart(applicationContext, "SyncWorker")) return` (covers callers `:218` and `:238`)
- [X] T022 [P] [US2] `…/receiver/BootReceiver.kt` `:72`: `if (contentFilteringEnabled) {` → `if (contentFilteringEnabled && VpnConsentGate.allowStart(context, "BootReceiver")) {`
- [X] T023 [P] [US2] `…/receiver/BootServiceStartWorker.kt` `:49`: `if (preferencesManager.isContentFilteringEnabled) {` → `if (preferencesManager.isContentFilteringEnabled && VpnConsentGate.allowStart(appContext, "BootServiceStartWorker")) {`
- [X] T024 [P] [US2] `…/receiver/ServiceRestartReceiver.kt` `:74`: append `&& VpnConsentGate.allowStart(context, "ServiceRestartReceiver")` to the existing condition (it is effectively dead today, research R6; do not repair it)
- [X] T025 [US2] `…/service/ContentFilterVpnService.kt` `onStartCommand` gate (`:287-292`): replace `if (!preferencesManager.shouldRunMonitoring) {` with `if (!VpnConsentGate.allowStart(this, "ContentFilterVpnService")) {`, keep `stopSelf()`/`return START_NOT_STICKY`, update the log text/comment to "VPN consent"; keep `startForeground` (`:270-282`) where it is
- [X] T026 [US2] `…/service/ContentFilterVpnService.kt` `onTimeout` (`:1901`): insert before the `try` (`:1906`) `if (!VpnConsentGate.allowStart(applicationContext, "ContentFilterVpnService.onTimeout")) { super.onTimeout(startId, fgsType); return }`. No other code edit in this file (T035 later changes the class comment only)

### Approval notification (FR-019/FR-020)

- [X] T027 [P] [US2] Add `vpn_approval_notif_title` / `vpn_approval_notif_text` (spec "Text Pending Approval") to both `strings.xml` files
- [X] T028 [US2] Implement `maybePostApprovalNotification` in `…/util/VpnConsentGate.kt`: only when `prefs.isContentFilteringEnabled`; throttle with pure `internal fun shouldNotify(now: Long, lastNotifiedAt: Long): Boolean = now - lastNotifiedAt >= 24h`; skip and log `approval_notification_not_permitted` when `NotificationManagerCompat.from(context).areNotificationsEnabled()` is false; else build on existing channel `SafeGuardApplication.CHANNEL_MONITORING_SERVICE` (`SafeGuardApplication.kt:163`) with fixed id `Constants.NOTIFICATION_ID_VPN_APPROVAL`, a small icon from existing `res/drawable` that is **not** `ic_launcher_foreground` (the VPN-active icon, `ContentFilterVpnService.kt:244`; FR-020), `setAutoCancel(true)`, not ongoing, tap `PendingIntent.getActivity(… MainActivity … putExtra(Constants.EXTRA_NAV_TARGET, Constants.NAV_TARGET_VPN_DISCLOSURE), FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT)`; set `vpnApprovalNotifiedAt = now`; log `approval_notification_posted` / `approval_notification_throttled`. Call it from `allowStart`'s blocked branch
- [X] T029 [US2] (after T028) Extend `app/src/test/java/com/safeguard/parentalcontrol/util/VpnConsentGateTest.kt` with `shouldNotify` cases: 0 → true; now−23h59m → false; now−24h → true
- [X] T030 [US2] In `…/presentation/setup/VpnDisclosureViewModel.kt` `onAgree` replace the T011 placeholder with `NotificationManagerCompat.from(context).cancel(Constants.NOTIFICATION_ID_VPN_APPROVAL)`
- [X] T031 [US2] In `…/presentation/MainActivity.kt` `handleDeepLinkIntent` (`:149`): when `intent.getStringExtra(Constants.EXTRA_NAV_TARGET) == Constants.NAV_TARGET_VPN_DISCLOSURE` and `!preferencesManager.isParent && !preferencesManager.vpnDisclosureAccepted`, set `VpnDisclosureSession.notificationRequestPending = true`, expose a one-shot request (e.g. a `MutableStateFlow<Boolean>` field passed into `NavGraph` like `deepLinkHolder`) and return; in `…/presentation/navigation/NavGraph.kt` add a `LaunchedEffect` on that flow + `isLoggedIn` that navigates to `Screen.VpnDisclosure.createRoute(ORIGIN_NOTIFICATION)`, resets the flow and sets `notificationRequestPending = false`. Do not change the Alerts deep-link branch
- [X] T032 [US2] Phase checkpoint: `./gradlew assembleDebug` + `./gradlew testDebugUnitTest --tests "*VpnConsentGateTest*"`; run quickstart D grep and confirm every VPN start is preceded by `VpnConsentGate.allowStart(`; the only allowed exceptions are those listed in contracts/vpn-consent-gate.md "Invariant" (`ACTION_STOP` intents, `…/data/account/DeviceTeardownOps.kt:61-63`, and the unreachable `…/presentation/settings/SettingsViewModel.kt:327` and `:408`, valid only if T049 passes — run T049 now); manual quickstart A2, A3, B9, B12–B14, B18, B20

**Checkpoint**: No app-initiated path can start the VPN or reach Android's VPN dialog without consent.

---

## Phase 5: User Story 3 — Every in-app sentence about the VPN is true (Priority: P1) — owner phase 2 strings + phase 6

**Goal**: The false "no data is sent to external servers" claim is gone; card, consent line, code comment and privacy-policy section 11 match the audit.

**Independent Test**: quickstart B15 and B16 in English and Arabic.

- [X] T033 [P] [US3] Replace `permissions_vpn_desc` in `app/src/main/res/values/strings.xml` (`:196`) with "Blocks inappropriate websites using a local VPN on this device. Blocked-site alerts are sent to the parent\'s Haris account." and in `app/src/main/res/values-ar/strings.xml` (`:188`) with the approved Arabic
- [X] T034 [P] [US3] Replace `consent_web_detail` (EN `:176`, AR `:168`) with the spec's proposed "Website names are checked to block inappropriate sites. Safe Browsing uses a local VPN and asks for your separate consent before it turns on." and its Arabic
- [X] T035 [P] [US3] Rewrite the class KDoc of `…/service/ContentFilterVpnService.kt` (`:36-45`) to state: only DNS resolver addresses are routed into the VPN (builder `:364-410`); other traffic never enters the tunnel; blocked lookups get 0.0.0.0; allowed lookups are forwarded to the public resolver they were addressed to (system resolvers set to Google 8.8.8.8 and Cloudflare 1.1.1.1, `:418-419`). Comment only; diff must show no code change
- [X] T036 [P] [US3] Update section 11 "Local VPN Service" of `app/src/main/assets/websites/privacy-policy/index.html` (`:313-333`) so it says blocked-site alerts (site name, time, child and device details) go to the parent's Haris account, allowed lookups are answered by public DNS providers such as Google and Cloudflare and are not stored or sent to Haris servers, and no longer implies that no browsing data leaves the device; keep the existing markup/classes
- [X] T037 [US3] Make the same section-11 change in the generator source so `tools/legal-sites/build_sites.py` does not revert it: inspect `tools/legal-sites/README.md` to find whether it reads `app/src/main/assets/privacy_policy.docx` or `tools/legal-sites/out/privacy_policy.txt`; if the source is the .docx and cannot be edited as text, record in `specs/018-vpn-consent-disclosure/quickstart.md` under a new "Owner actions" heading that the .docx must be updated before the next regeneration, and that the owner republishes via `tools/legal-sites/publish.ps1`
- [X] T038 [US3] Sweep both `strings.xml` files for every key in spec "Audit Result" (`permission_vpn_*`, `consent_web_*`, `consent_ondevice_notice`, `dashboard_vpn_active`, `devices_vpn_active`, `notif_vpn_*`, `tamper_vpn_*`, `tamper_foreign_vpn_*`) plus `grep -n -i "external server\|خوادم خارجية\|web address\|عناوين الويب" app/src/main/res/values*/strings.xml`; fix any remaining contradiction with FR-010 and list each checked key in the commit message
- [X] T039 [US3] Phase checkpoint: `./gradlew assembleDebug`; stop on failure. Manual: quickstart B15, B16

**Checkpoint**: All in-app VPN text truthful in both languages.

---

## Phase 6: User Story 4 — Devices set up before this feature (Priority: P2) — owner phase 5 (US4)

**Goal**: A set-up child device without VPN consent sees the disclosure on every cold app open until accepted; "Not now" dismisses it for the session only.

**Independent Test**: quickstart B10, B11 and B17 (upgrade from previous release with VPN running; relaunch with the process still alive).

- [X] T040 [US4] In `…/presentation/MainActivity.kt` `onCreate`: when `savedInstanceState == null`, set `VpnDisclosureSession.dismissed = false` (fresh UI launch = "app open", even if the process survived via `MonitoringService`; research R4). Where `isLoggedIn = tokenManager.isLoggedIn()` is passed (`:112`) compute `needsVpnDisclosure = !preferencesManager.isParent && preferencesManager.shouldRunMonitoring && !preferencesManager.vpnDisclosureAccepted` and pass it to the NavGraph composable as a new parameter (`NavGraph.kt:178` signature); log `Timber.tag("VpnConsent").w("vpn_consent_missing_on_open")` when true
- [X] T041 [US4] In `…/presentation/navigation/NavGraph.kt` Splash `onFinished` (`:198-203`): when `isLoggedIn && needsVpnDisclosure && !VpnDisclosureSession.dismissed && !VpnDisclosureSession.notificationRequestPending`, navigate to `Screen.VpnDisclosure.createRoute(ORIGIN_APP_START)` with `popUpTo(Screen.Splash.route) { inclusive = true }`; otherwise keep the existing branch unchanged
- [X] T042 [US4] Confirm T013's `app_start` `onDone` lands on Dashboard after both Agree (any dialog result) and "Not now", and that `onNotNow` sets `VpnDisclosureSession.dismissed = true` so leaving and returning to the app (warm, via recents) does not re-show it; closing the app (Back out of it or swipe it from recents) and relaunching from the launcher **while the process stays alive** does re-show it, as does a cold start
- [X] T043 [US4] Phase checkpoint: `./gradlew assembleDebug`; stop on failure. Manual: quickstart B10, B11, B17

**Checkpoint**: Existing installs are prompted, never silently migrated.

---

## Phase 7: User Story 5 — Declining the general monitoring consent has a defined outcome (Priority: P3) — owner phase 5 (US5)

**Goal**: Cancel/Back on the monitoring consent shows a "not set up" explanation with "Review consent"; never blank, never exit.

**Independent Test**: quickstart A8.

- [X] T044 [P] [US5] Add `consent_declined_title`, `consent_declined_body`, `consent_declined_review` (spec "Text Pending Approval") to both `strings.xml` files next to the consent block
- [X] T045 [US5] In `…/presentation/setup/ConsentScreen.kt`: add `var declined by rememberSaveable { mutableStateOf(false) }`; Cancel `TextButton` (`:157-159`) sets `declined = true` instead of calling `onNavigateBack`; add `BackHandler(enabled = !declined) { declined = true }`; when `declined`, render title/body and a primary `Button` "Review consent" that sets `declined = false` (same theme and spacing). Starts nothing, requests nothing
- [X] T046 [US5] `onNavigateBack` has no other use in `…/presentation/setup/ConsentScreen.kt` (verified: parameter `:38`, only call `:157`; no TopAppBar back icon). After T045 remove the parameter and the `onNavigateBack = { navController.popBackStack() }` argument in `…/presentation/navigation/NavGraph.kt` Consent composable (`:315`)
- [X] T047 [US5] Phase checkpoint: `./gradlew assembleDebug`; stop on failure. Manual: quickstart A8

---

## Phase 8: Polish & Cross-Cutting

- [X] T048 Grep guardrail audit: `git diff --stat` and `git diff` on `…/service/ContentFilterVpnService.kt`, `…/worker/SyncWorker.kt`, `…/receiver/*.kt` show only the allowed edits (comment, gate, onTimeout guard, one-line guards); no diff in `…/worker/TamperAlertWorker.kt`, `…/data/repository/AlertRepository.kt`, `…/service/TextMonitoringAccessibilityService.kt`, `…/di/`, `app/build.gradle`, `…/presentation/settings/SettingsViewModel.kt`
- [X] T049 Confirm `SettingsViewModel` VPN code is still unreachable (precondition for the T032 invariant exceptions): `grep -rn "startContentFilteringService\|tryStartVpnForChild" app/src` shows only the definitions in `SettingsViewModel.kt`; `grep -rn "toggleContentFiltering" app/src/main/java/com/safeguard/parentalcontrol/presentation/settings/` shows no caller of `SettingsViewModel.toggleContentFiltering` (the `DashboardViewModel`/`DevicesViewModel` functions of the same name are parent-side REST calls and do not count); `onVpnPermissionResult` is only called from `SettingsScreen`'s own launcher, which only fires on `SettingsEvent.RequestVpnPermission`, emitted only by the two unreachable functions. If any caller exists, stop and raise it to the owner
- [ ] T050 [P] RTL/Arabic visual pass on the disclosure, Permissions Setup card, consent declined state and approval notification (quickstart A7); fix truncation only via layout (no text edits without owner approval)
- [X] T051 Full `./gradlew assembleDebug` + `./gradlew testDebugUnitTest`; note the 2 known Windows-CRLF `WordPieceTokenizerTest` failures as pre-existing, not regressions
- [ ] T052 Run the complete quickstart.md (A1–A8, B9–B20; B19 after the owner publishes) on a physical child device and record results in `specs/018-vpn-consent-disclosure/quickstart.md` under a "Results" heading with date and build
- [ ] T053 Rehearse and time the store demo video (quickstart C); must be ≤ 90 s
- [ ] T054 Before release: get owner sign-off on (a) the Arabic strings, (b) the new English strings, (c) the section-11 wording, (d) research R9 (Google/Cloudflare wording), (e) research R5 / spec E10: accept the brief VPN-active notification and possible false tamper alert on a system-initiated "Always-on VPN" start, or open a follow-up feature that may touch tamper logic, (f) research R5b: one "protection disabled" parent alert per updated install that had the VPN running. After the owner republishes the hosted policy via `tools/legal-sites/publish.ps1`, open `harisfamily.com/privacy-policy/` and confirm section 11 matches the bundled copy (quickstart B19; SC-003). Record each decision in `specs/018-vpn-consent-disclosure/quickstart.md` "Results". Remove the `<!-- 018: pending owner approval -->` marker only after sign-off

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)** → **Foundational (Phase 2)** → user stories.
- **US1 (Phase 3)** needs Phase 2 (flag + gate).
- **US2 (Phase 4)** needs US1 (route, ViewModel, card wiring) for the re-open path and T030; guards T021–T026 need only Phase 2 and can start in parallel with US1.
- **US3 (Phase 5)**: string/HTML tasks (T033, T034, T036–T038) need only Phase 1 and can run any time (T033/T034 touch the same files as T007/T008/T017 — do them sequentially per file); T035 edits `ContentFilterVpnService.kt` and must follow T025/T026.
- **US4 (Phase 6)** needs US1 (route, `VpnDisclosureSession`) and T031 (`notificationRequestPending`).
- **US5 (Phase 7)** independent of the VPN stories; T045 must follow T009 (same file).
- **Polish** after all desired stories.

### Within-file ordering (no [P] across these)

- `strings.xml` (EN/AR): T007/T008 → T017 → T027 → T033/T034 → T044
- `NavGraph.kt`: T010 → T013 → T014 → T031 → T041 → T046
- `PermissionsSetupViewModel.kt`: T015 → T018 → T020
- `PermissionsSetupScreen.kt`: T014 → T015 → T019
- `VpnConsentGate.kt`: T004 → T028
- `VpnConsentGateTest.kt`: T005 → T029
- `VpnDisclosureViewModel.kt`: T011 → T030
- `ContentFilterVpnService.kt`: T025 → T026 → T035
- `MainActivity.kt`: T031 → T040
- `ConsentScreen.kt`: T009 → T045

### Parallel Opportunities

- Phase 2: T002 ∥ T005 (after T004 stub exists, T005 compiles).
- US1: T007 ∥ T008 ∥ T009, then T010 → T011 → T012 → T013 → T014 → T015.
- US2: T021 ∥ T022 ∥ T023 ∥ T024 (four different files, one line each); T027 ∥ T028; T029 after T028 (needs `shouldNotify`).
- US3: T035 ∥ T036 (different files) alongside string tasks.

### Parallel Example: User Story 2 guards

```text
Task: "T021 [US2] one-line guard in …/worker/SyncWorker.kt startVpnService()"
Task: "T022 [US2] one-line guard in …/receiver/BootReceiver.kt :72"
Task: "T023 [US2] one-line guard in …/receiver/BootServiceStartWorker.kt :49"
Task: "T024 [US2] one-line guard in …/receiver/ServiceRestartReceiver.kt :74"
```

---

## Implementation Strategy

### MVP (store's core requirement)

1. Phase 1 → Phase 2 → Phase 3 (US1) → Phase 4 (US2) → Phase 5 (US3). All three are P1; the store rejected on all three points, so the MVP for resubmission is US1+US2+US3, not US1 alone.
2. Record the demo video (T053) as soon as US1+US2 pass quickstart A1–A4.

### Incremental delivery

- After US1: disclosure exists but background paths are still ungated. **Not shippable.**
- After US2: compliant flow, honest-enough text except the card description. Shippable only with US3.
- After US3: resubmission candidate.
- US4 (P2): ship in the same release. Without it, updated devices are already compliant (T021–T026 stop the VPN for lack of consent) but lose web filtering with no prompt on the device; US4 adds the prompt.
- US5 (P3) last.

### Commits

One commit per phase checkpoint, only when the owner asks; messages end with the attribution line from the session reminder.
