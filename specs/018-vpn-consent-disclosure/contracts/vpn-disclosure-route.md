# Contract: Safe Browsing disclosure screen and route

## Route

`Screen.VpnDisclosure`: `"vpn_disclosure/{origin}"`, `createRoute(origin: String)`.

| `origin` | Opened from | "Not now" → | After Agree (+ system dialog, either result) → |
|---|---|---|---|
| `setup` | VPN card on Permissions Setup (reached also from Settings and Dashboard) | `popBackStack()` to Permissions Setup | `popBackStack()` to Permissions Setup (card refreshes on resume) |
| `app_start` | Splash `onFinished` when `needsVpnDisclosure` and not dismissed this session | Dashboard, popping the disclosure | Dashboard, popping the disclosure |
| `notification` | Approval notification tap via `MainActivity` | `popBackStack()` if something is below, else Dashboard | same as "Not now" |

Settings and Dashboard never open this route directly; they open Permissions Setup, whose VPN
card opens it with `origin=setup`.

**Cold start from the notification**: the notification request wins. `MainActivity` records the
request (`VpnDisclosureSession.notificationRequestPending = true` plus the one-shot flow from
T031). Splash `onFinished` skips the `app_start` branch while a request is pending and goes to its
normal target; the deep-link effect then opens `vpn_disclosure/notification` and clears the
pending flag. Result: exactly one disclosure and one `disclosure_shown` log.

No other screen may navigate to this route, and no screen other than this one may launch the
`VpnService.prepare()` intent. (`SettingsViewModel`'s VPN code is unreachable and left untouched;
the review checks it is still unreachable.)

## Screen content (order fixed, text from spec "Approved Text")

1. Title `vpn_disclosure_title`
2. Intro `vpn_disclosure_intro`
3. Five `DisclosureItem` rows: `vpn_disclosure_point_local`, `_point_dns_only`,
   `_point_blocked_alert`, `_point_public_dns`, `_point_no_ads`
4. Primary button `vpn_disclosure_agree` ("Agree & continue")
5. Text button `vpn_disclosure_not_now` ("Not now")

System Back behaves as "Not now". Content scrolls; buttons are always reachable. No checkbox (the
button itself is the affirmative action).

## ViewModel state (Constitution Principle II)

```kotlin
data class VpnDisclosureUiState(
    val origin: String = "",
    val alreadyAccepted: Boolean = false,   // flag was true when the screen opened
    val isLaunchingVpnDialog: Boolean = false // disables both buttons while Android's dialog is up
)
```

Declared in `VpnDisclosureViewModel.kt` (no separate file; see plan Complexity Tracking). Private
`MutableStateFlow`, public `asStateFlow()`, updated only with `_uiState.update { it.copy(...) }`,
collected in the screen with `collectAsStateWithLifecycle()`. One-shot navigation/launch effects
stay in a `SharedFlow<VpnDisclosureEvent>` (`LaunchVpnDialog(intent)`, `Done`).

## Session holder

`object VpnDisclosureSession { @Volatile var dismissed = false; @Volatile var notificationRequestPending = false }`
in `VpnDisclosureViewModel.kt`. `MainActivity.onCreate` sets `dismissed = false` when
`savedInstanceState == null` (research R4).

## ViewModel events

| Call | Effect |
|---|---|
| `onShown(origin)` | set `origin`/`alreadyAccepted` in state; log `disclosure_shown` once per composition entry |
| `onAgree(origin)` | if flag false: set it, log `accepted first=true`; else log `accepted first=false`. Cancel approval notification. If `VpnService.prepare()` returns an intent → set `isLaunchingVpnDialog = true`, emit `LaunchVpnDialog(intent)`; else start VPN (gated) and emit `Done`. |
| `onVpnDialogResult(granted)` | set `isLaunchingVpnDialog = false`; log `vpn_dialog_result`; if granted → `isContentFilteringEnabled = true`, start VPN (gated). Emit `Done`. |
| `onNotNow(origin)` | log `declined`; set `VpnDisclosureSession.dismissed = true`; emit `Done`. Writes nothing persistent. |

## Notification intent

`MainActivity.handleDeepLinkIntent`: `EXTRA_NAV_TARGET == NAV_TARGET_VPN_DISCLOSURE` → navigate to
`vpn_disclosure/notification` once logged in; ignored on parent devices and when the flag is
already true.

## Strings (EN keys; AR mirrors them)

New: `vpn_disclosure_title`, `vpn_disclosure_intro`, `vpn_disclosure_point_local`,
`vpn_disclosure_point_dns_only`, `vpn_disclosure_point_blocked_alert`,
`vpn_disclosure_point_public_dns`, `vpn_disclosure_point_no_ads`, `vpn_disclosure_agree`,
`vpn_disclosure_not_now`, `permissions_vpn_off`, `consent_declined_title`,
`consent_declined_body`, `consent_declined_review`, `vpn_approval_notif_title`,
`vpn_approval_notif_text`.

Replaced: `permissions_vpn_desc`, `consent_web_detail`.

Arabic values: spec "Text Pending Approval". Apostrophes escaped (`\'`), `&` as `&amp;`.
