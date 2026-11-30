# Quickstart: Verify the Safe Browsing disclosure and consent

## Prerequisites

- Debug build: `./gradlew assembleDebug` then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- A child test device (physical preferred; emulator OK for steps 1-4, 6-8) and a parent account.
- Log window: `adb logcat -s VpnConsent`
- Unit tests: `./gradlew testDebugUnitTest --tests "*VpnConsentGate*"`

## A. Fresh install, child role (owner's checklist)

| # | Action | Expected | Log |
|---|---|---|---|
| 1 | Set up child device → monitoring consent → Permissions Setup → tap VPN card | Disclosure screen, **no** Android VPN dialog | `disclosure_shown origin=setup` |
| 2 | Tap "Not now" | Back on Permissions Setup; card reads "Safe Browsing is off. Tap to review and turn on."; no key icon in status bar; no "Haris VPN Active" notification | `declined origin=setup` |
| 3 | Reboot | Still no VPN, no VPN-active notification; if parent policy has filtering on, one "Safe Browsing needs approval" notification | if filtering is on: `start_blocked_no_consent caller=BootReceiver …`; if off: no gate log (no start is attempted) |
| 4 | Tap VPN card → "Agree & continue" → approve Android dialog | Key icon appears; card shows the new description | `accepted origin=setup first=true`, `vpn_dialog_result granted=true` |
| 5 | Open a blocked site; then reboot | Site blocked and parent receives the alert; after reboot VPN returns with no prompt | no `start_blocked_no_consent` |
| 6 | Log out, log back in, reach Permissions Setup | Card shows off; tapping it shows the disclosure again | `disclosure_shown` |
| 7 | Device language Arabic, repeat 1 | Disclosure fully Arabic, right-to-left, nothing truncated | — |
| 8 | Monitoring consent → Cancel (and separately system Back) | "Monitoring is not set up" state with "Review consent"; tapping it returns to the consent; app does not exit | — |

## B. Additional spec checks

| # | Scenario | Expected |
|---|---|---|
| 9 | Agree, then **cancel** Android dialog | Card off; tap card → disclosure again (FR-004); `accepted first=false` on second Agree |
| 10 | Upgrade from previous release with VPN running → open app | Disclosure on Splash exit (`origin=app_start`); VPN not running before Agree; `start_blocked_no_consent caller=BootServiceStartWorker` (update path E9); parent receives **one** "protection disabled" alert for the VPN from `ProtectionMonitorWorker` (expected, research R5b) and no `vpn_disconnected` tamper alert |
| 11 | On 10, tap "Not now"; switch apps and back | Not re-shown; force-stop and reopen → shown again |
| 12 | Parent toggles filtering on remotely, child has no consent; trigger sync | No VPN; one approval notification; tap → disclosure (`origin=notification`) |
| 13 | Dismiss approval notification; trigger more blocked starts within 24 h | No new notification; log `approval_notification_throttled` |
| 14 | Agree from notification | Notification cleared |
| 15 | Search all VPN-related strings in EN and AR (spec audit list) | No "no data is sent to external servers"; nothing contradicts the disclosure |
| 16 | Open in-app Privacy Policy, section 11 | Mentions blocked-site alerts to parent and Google/Cloudflare DNS |
| 17 | On 10, tap "Not now"; confirm `MonitoringService` is running (`adb shell dumpsys activity services com.safeguard.parentalcontrol`); press Back out of the app (or swipe it from recents) and relaunch from the launcher **without** force-stop | Disclosure shown again (FR-015: process stayed alive, UI was opened fresh) |
| 18 | Fresh setup: decline Safe Browsing, grant every other permission | Permissions Setup shows "Continue" (no red incomplete notice, FR-009); child dashboard shows VPN/web filtering as off; record what the parent's device view shows (existing reporting, no change expected) |
| 19 | After the owner republishes, open `harisfamily.com/privacy-policy/` section 11 | Same wording as the bundled copy (SC-003) |
| 20 | Child has no consent, approval notification present; force-stop app; tap the notification | Exactly one disclosure (`origin=notification`), one `disclosure_shown` log; no `origin=app_start` |

## C. Store demo video (SC-001, ≤ 90 s)

Fresh install with setup pre-done up to Permissions Setup (record from there):
tap VPN card (disclosure) → Not now (card off) → tap VPN card (same disclosure re-opens) →
Agree & continue → Android dialog → OK → key icon. Target ≈ 45 s.

## Owner actions

- **Privacy policy source (T037)**: `tools/legal-sites/build_sites.py` regenerates
  `app/src/main/assets/websites/privacy-policy/index.html` from `app/src/main/assets/privacy_policy.docx`
  (see `tools/legal-sites/README.md`). Feature 018 edited section 11 of the generated HTML only;
  the .docx was not edited (binary Word source, owner-controlled legal text). **Before the next
  regeneration, update section 11 of `privacy_policy.docx` to match the HTML**, or the build will
  revert it. Then republish with `tools/legal-sites/publish.ps1` (credentials out-of-band) and run
  check B19.

## D. Static invariant

```bash
grep -rn "ContentFilterVpnService::class.java" app/src/main/java
```

Every `startService`/`startForegroundService` with that intent is preceded in the same function by
`VpnConsentGate.allowStart(`; the only exceptions are listed in
[contracts/vpn-consent-gate.md](./contracts/vpn-consent-gate.md) "Invariant": `ACTION_STOP`
intents, `DeviceTeardownOps`, and the unreachable `SettingsViewModel.kt:327` / `:408` (valid only
while tasks.md T049 passes).
