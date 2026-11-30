# Feature Specification: Dedicated Safe Browsing (VPN) Disclosure and Consent

**Feature Branch**: `018-vpn-consent-disclosure`

**Created**: 2026-11-16

**Status**: Draft (clarified) — Arabic text, proposed new strings and privacy-policy section 11 wording awaiting owner approval (see "Text Pending Approval")

**Input**: User description: "Dedicated VpnService disclosure and consent for Safe Browsing (Google Play VpnService policy). Google Play rejected Haris twice over VpnService. A read-only audit confirmed the VPN itself is compliant (local, DNS-only, no remote server, no ads), but the in-app consent is not: the VPN is only one item inside the general monitoring consent, declining leads nowhere defined, the disclosure cannot be re-opened, Android's VPN dialog can be reached without it, and the VPN permission card says 'no data is sent to external servers', which is false. Play requires a VPN-specific prominent disclosure, separate from other disclosures, with explicit consent, and a <=90s video showing accept, decline and re-open." (Full description incl. user stories, verbatim disclosure text, success criteria and out-of-scope list retained in conversation and reproduced below where binding.)

## Why This Feature Exists

The store review has rejected the app twice under the VpnService policy. The VPN's behaviour is
not the problem: it is local, inspects DNS lookups only, uses no remote VPN server and is never
used for ads or traffic monetisation. The problem is the **consent around it**:

1. The VPN appears only as one line ("Web activity") inside the general monitoring consent; there
   is no VPN-specific disclosure separate from the other disclosures.
2. The general consent has a Cancel action whose destination is undefined (it pops an empty back
   stack).
3. Once accepted, the disclosure can never be shown again.
4. Android's system VPN dialog can be reached from screens and background paths that never
   showed any disclosure.
5. The VPN item in permissions setup states "no data is sent to external servers", which is
   false: blocked-site alerts go to the parent's account and allowed lookups are answered by
   public DNS providers.

The store requires a prominent, VPN-specific disclosure, separate from other disclosures, with an
explicit affirmative consent action, and a demonstration video of at most 90 seconds showing
accept, decline and re-open. This feature delivers exactly that and nothing more.

## Clarifications

### Session 2026-11-16

- Q: Should this feature fix section 11 of the privacy policy, which omits blocked-site alerts and the public DNS providers? → A: Yes: edit both the bundled in-app copy and the hosted copy; owner signs off the legal wording.
- Q: After "Not now" on a child device without Safe Browsing consent (likely the child, after an update), should the disclosure come back automatically? → A: Yes: re-show it on every app open until "Agree & continue"; "Not now" only dismisses it for the current session. Applies to all set-up child devices.
- Q: When the parent enables web filtering remotely but the child device has no Safe Browsing consent, should the child device surface it beyond logging? → A: Yes: show one dismissible "Safe Browsing needs approval" notification that opens the disclosure; removed on consent; never opens Android's VPN dialog directly.

## Audit Result (Current Entry Points That Can Start the VPN or Show the System VPN Dialog)

Read-only audit of the current tree, performed before writing this spec. Every row is an entry
point that FR-004 must gate. The plan MUST re-verify this list and add any path found later.

| # | Entry point | Shows system VPN dialog? | Starts VPN? | Location |
|---|---|---|---|---|
| E1 | Permissions setup, VPN item | yes | yes | `presentation/setup/PermissionsSetupViewModel.kt:220-263` |
| E2 | Settings, content-filter toggle | no (code present but unreachable; re-verified in plan) | no (unreachable) | `presentation/settings/SettingsViewModel.kt:244-408`, `SettingsScreen.kt:97-111`; Settings reaches the VPN only through Permissions Setup (E1) |
| E3 | Boot | no | yes | `receiver/BootReceiver.kt:192` |
| E4 | Deferred boot start | no | yes | `receiver/BootServiceStartWorker.kt:51` |
| E5 | Service restart (unlock / screen-on) | no | yes | `receiver/ServiceRestartReceiver.kt:76` |
| E6 | Background policy sync | no | yes | `worker/SyncWorker.kt:218-289` |
| E7 | VPN self-restart | no | yes | `service/ContentFilterVpnService.kt:1907` |
| E8 | Dashboard content-filter status/action | via E1 | via E1 | `presentation/dashboard/DashboardScreen.kt:1045` |
| E9 | App update (`MY_PACKAGE_REPLACED`) | no | yes, via E4 | `receiver/TamperDetectionReceiver.kt:97-146` enqueues `BootServiceStartWorker` |
| E10 | System-initiated start (user sets "Always-on VPN" to Haris in Android settings) | no | yes | `service/ContentFilterVpnService.kt` `onStartCommand`; residual behaviour in plan research R5 |

In-app text that describes the VPN or web filtering (both English and Arabic) and is in scope for
the truthfulness review (FR-010): `permissions_vpn_title`, `permissions_vpn_desc`,
`permission_vpn_title`, `permission_vpn_message`, `consent_web_title`, `consent_web_detail`,
`consent_ondevice_notice`, `dashboard_vpn_active`, `devices_vpn_active`, `notif_vpn_*`,
`tamper_vpn_*` / `tamper_foreign_vpn_*`, and section 11 "Local VPN Service" of the bundled
privacy policy (`assets/websites/privacy-policy/index.html:313-333`).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Dedicated Safe Browsing disclosure before the system VPN dialog (Priority: P1)

During child-device setup, the parent reaches the permissions screen and taps the Safe Browsing
(VPN) item. Before Android's system VPN dialog can appear, a dedicated full-screen disclosure
titled "Safe Browsing uses a VPN" explains exactly what the VPN does, with two actions: "Agree &
continue" and "Not now". Choosing "Agree & continue" records Safe Browsing consent and then shows
Android's VPN dialog; approving it turns Safe Browsing on. This consent is separate from, and
never inferred from, the general monitoring consent.

**Why this priority**: This is the store's core requirement and the direct cause of both
rejections. Without it no release can ship.

**Independent Test**: On a freshly set-up child device, tap the VPN item in permissions setup;
verify the disclosure appears first, its text matches the approved text exactly, and only "Agree &
continue" leads to the system VPN dialog; approve it and verify Safe Browsing shows as on.

**Acceptance Scenarios**:

1. **Given** a child device that has accepted the general monitoring consent but has no Safe
   Browsing consent, **When** the parent taps the VPN item, **Then** the Safe Browsing disclosure
   is shown and the system VPN dialog is not.
2. **Given** the disclosure is shown, **When** the parent taps "Agree & continue", **Then** Safe
   Browsing consent is recorded and the system VPN dialog is shown next.
3. **Given** the parent agreed and the system VPN dialog is shown, **When** the parent approves
   it, **Then** Safe Browsing turns on, the VPN item shows as enabled and the VPN-active
   notification appears.
4. **Given** the parent agreed but cancels the system VPN dialog, **Then** Safe Browsing stays
   off, the VPN item shows the "off" text, and no VPN-active notification appears.
5. **Given** the general monitoring consent has been accepted, **Then** Safe Browsing consent is
   still absent until the parent explicitly taps "Agree & continue" on the dedicated disclosure.

---

### User Story 2 - Decline, stay off everywhere, and re-open the same disclosure (Priority: P1)

The parent taps "Not now". They return to the screen they came from (in setup: permissions
setup) with Safe Browsing clearly shown as off and the text "Safe Browsing is off. Tap to review
and turn on." Tapping the VPN item again shows the identical disclosure. Without Safe Browsing
consent the VPN never starts and no VPN-active notification appears, regardless of how the start
is attempted: setup, dashboard, settings, boot, background sync, service restart or VPN
self-restart.

**Why this priority**: The store's demonstration video must show decline and re-open, and the
store requires that declining actually prevents the VPN. A disclosure that can be bypassed by a
background path is non-compliant.

**Independent Test**: Decline, then reboot, unlock, toggle screen, trigger a background policy
sync with web filtering enabled by the parent, and open settings/dashboard; verify the VPN never
starts, no system VPN dialog appears without the disclosure first, and no VPN-active notification
appears. Then tap the VPN item and verify the same disclosure re-opens.

**Acceptance Scenarios**:

1. **Given** the disclosure is shown from permissions setup, **When** the parent taps "Not now",
   **Then** they return to permissions setup, the VPN item shows "Safe Browsing is off. Tap to
   review and turn on.", and Safe Browsing is not counted as enabled.
2. **Given** Safe Browsing was declined, **When** the parent taps the VPN item, **Then** the same
   disclosure (same text, same two actions) is shown again.
3. **Given** no Safe Browsing consent, **When** the device boots, is unlocked, the screen turns on,
   a background sync requests filtering, or the VPN attempts to self-restart, **Then** the VPN
   does not start, no VPN-active notification is shown, and one clearly identifiable log entry
   per attempt records that the start was skipped for missing Safe Browsing consent.
4. **Given** no Safe Browsing consent, **When** the parent goes from settings or the dashboard to
   Permissions Setup and taps the VPN item, **Then** the Safe Browsing disclosure is shown first;
   the system VPN dialog appears only after "Agree & continue".
5. **Given** the disclosure was opened from Permissions Setup reached via settings or the
   dashboard, **When** the parent taps "Not now", **Then** they return to Permissions Setup with
   Safe Browsing shown as off, and Back from there returns to settings or the dashboard as before.

---

### User Story 3 - Every in-app sentence about the VPN is true (Priority: P1)

Every piece of in-app text that describes the VPN or web filtering matches the audited
behaviour. The false claim that no data is sent to external servers is removed. The VPN item
uses the approved description; the disclosure uses the approved text verbatim in English and the
approved Arabic translation.

**Why this priority**: A false statement in the disclosure surface is itself a policy violation
and was cited in the audit. It is cheap to fix and blocks release on its own.

**Independent Test**: In both English and Arabic, review every screen and string listed in the
audit table; verify none states or implies that no data leaves the device, that full web
addresses or page content are inspected, or anything else contradicting the audited behaviour.

**Acceptance Scenarios**:

1. **Given** the app in English, **When** the VPN item is shown with Safe Browsing on or not yet
   decided, **Then** its description reads exactly "Blocks inappropriate websites using a local
   VPN on this device. Blocked-site alerts are sent to the parent's Haris account."
2. **Given** the app in either language, **When** any screen mentioning the VPN is shown,
   **Then** no text claims that no data is sent to external servers.
3. **Given** the app in Arabic, **When** the disclosure and VPN item are shown, **Then** they show
   the owner-approved Arabic text.

---

### User Story 4 - Devices set up before this feature (Priority: P2)

A child device that completed setup before this release has general monitoring consent but no
Safe Browsing consent. After updating, the next time the app is opened on the child device the
Safe Browsing disclosure is shown. Until the parent agrees (and approves the system dialog), Safe
Browsing stays off and this state is logged prominently on every attempt to start it, never
silently.

**Why this priority**: Existing installs would otherwise either keep running the VPN without the
required consent (non-compliant) or lose web filtering silently (a child-safety regression the
parent cannot see).

**Independent Test**: Install the previous release, complete setup with the VPN on, update to this
release, open the app; verify the disclosure appears, the VPN is not running before agreement, and
the missing-consent state is logged.

**Acceptance Scenarios**:

1. **Given** an updated device with general consent but no Safe Browsing consent, **When** the app
   is opened, **Then** the Safe Browsing disclosure is shown before the dashboard is usable.
2. **Given** that state, **When** the parent taps "Agree & continue" and approves the system
   dialog, **Then** Safe Browsing turns on.
3. **Given** that state, **When** someone taps "Not now", **Then** the app continues to its
   normal screen with Safe Browsing shown as off for the rest of that session, the disclosure
   remains reachable from the VPN item, and it is shown again automatically on the next app open.
4. **Given** that state, background starts behave as in User Story 2, scenario 3.

---

### User Story 5 - Declining the general monitoring consent has a defined outcome (Priority: P3)

On the general monitoring consent, tapping Cancel (or system Back) lands on a defined screen
explaining that monitoring cannot start without the parent's consent, with an action to review
the consent again. It never shows a blank screen and never exits the app.

**Why this priority**: The audit flagged the undefined decline path; reviewers exercise it. It is
lower priority than the VPN items because it does not touch VPN consent directly.

**Independent Test**: On the general consent screen, tap Cancel and press Back; verify both land
on the explanation screen and its action returns to the consent screen.

**Acceptance Scenarios**:

1. **Given** the general monitoring consent is shown during setup, **When** the parent taps Cancel
   or presses Back, **Then** a screen explains that monitoring cannot start without consent and
   offers "Review consent".
2. **Given** that screen, **When** the parent taps "Review consent", **Then** the general
   monitoring consent screen is shown again.
3. **Given** that screen, **Then** no monitoring service, VPN or permission prompt starts.

---

### Edge Cases

- **Parent agrees, then cancels the system VPN dialog**: consent stays recorded; Safe Browsing is
  off; the VPN item shows the "off" text. Tapping it shows the disclosure again before the system
  dialog (the disclosure always precedes the system dialog, even when consent was already given).
- **System VPN permission already held from a previous install, but no Safe Browsing consent in
  this install** (e.g., update from a pre-feature version): the VPN must still not start; holding
  the OS permission is never treated as consent.
- **Another VPN app is active**: unchanged behaviour; the system dialog and existing
  foreign-VPN handling apply only after Safe Browsing consent.
- **The parent enables web filtering remotely while the child device has no Safe Browsing
  consent**: the child device does not start the VPN, logs the skip, shows Safe Browsing as off,
  and shows the "Safe Browsing needs approval" notification (FR-019); no system VPN dialog appears
  from a background path.
- **Notification permission denied on the child device**: the approval-needed notification cannot
  appear; FR-015 (disclosure on every app open) and the skip log remain the fallback.
- **App data cleared / device unpaired / account deleted**: Safe Browsing consent is cleared with
  the rest of the device's setup state; the next setup asks again.
- **Process killed while the disclosure is visible**: no consent is recorded; on next open the
  state is "no consent".
- **Language changed after consent**: consent remains valid; text re-renders in the new language.
- **Existing install whose VPN was running at the moment of update**: after update the VPN does
  not come back until consent; the plan must confirm whether this stop can produce a "VPN
  disconnected" tamper alert to the parent and record the result (tamper logic itself is out of
  scope). Result: recorded in plan research R5b (one "protection disabled" alert is expected from
  `ProtectionMonitorWorker`); owner decides in the pre-release sign-off.
- **Android "Always-on VPN" set to Haris by hand without Safe Browsing consent** (E10): the VPN
  does not stay up, but the VPN-active notification can appear briefly and a "VPN disconnected"
  alert can follow (plan research R5). This is a known exception to FR-005 pending owner
  decision in the pre-release sign-off; app-initiated starts are fully gated.
- **Notification tap on a cold start**: the disclosure is shown once, not twice; the notification
  request takes precedence over the app-open check.

## Requirements *(mandatory)*

### Functional Requirements

**Disclosure and consent**

- **FR-001**: The child device MUST provide a dedicated Safe Browsing disclosure, shown as its own
  full screen (not a section of, or dialog over, another disclosure), containing exactly the
  approved title, intro, five bullet points and two actions listed under "Approved Text".
- **FR-002**: The system MUST record Safe Browsing consent only when the parent taps "Agree &
  continue" on that disclosure. It MUST NOT be granted automatically, inferred from the general
  monitoring consent, inferred from an already-held OS VPN permission, or migrated from any
  earlier state.
- **FR-003**: Safe Browsing consent MUST persist on the device across app restarts, reboots and
  updates, and MUST be cleared together with the rest of the device's setup state on unpair,
  account deletion or app-data clear.
- **FR-004**: The system VPN dialog MUST be shown only immediately after the parent taps "Agree &
  continue" on the disclosure in the same interaction. No screen may show it directly.
- **FR-005**: The VPN MUST NOT start, and the VPN-active notification MUST NOT be shown, unless
  Safe Browsing consent is recorded. This applies to every entry point in the audit table (E1–E10)
  and any entry point found during planning; E10 (system-initiated) has the known residual
  described under Edge Cases, pending owner decision.
- **FR-006**: Each skipped start due to missing Safe Browsing consent MUST produce a single
  warning-level log entry under one dedicated, searchable log tag that names the entry point and
  the reason. Missing consent MUST never be handled silently.

**Decline and re-open**

- **FR-007**: "Not now" MUST record no consent, MUST NOT show the system VPN dialog, and MUST
  return the parent to the screen that opened the disclosure: Permissions Setup (also when
  reached from settings or the dashboard), or the app's normal start screen when shown on app
  open (FR-015) or from the approval notification (FR-019) with nothing below it.
- **FR-008**: While Safe Browsing is off (declined, never decided, or system dialog cancelled), the
  VPN item MUST show "Safe Browsing is off. Tap to review and turn on." and tapping it MUST open
  the same disclosure.
- **FR-009**: Safe Browsing being off MUST NOT block completion of permissions setup or use of the
  rest of the app: it is not counted among the permissions required to finish setup, and setup
  does not show the "incomplete" warning because of it alone. It is reported as off wherever
  protection status is shown on the child device (Permissions Setup VPN item, child dashboard VPN
  status); on the parent side it relies on existing protection-status reporting only (no backend
  change).

**Truthful text**

- **FR-010**: Every in-app string and bundled document describing the VPN or web filtering, in
  English and Arabic, MUST be consistent with the audited behaviour: local VPN, no remote VPN
  server, IP and location unchanged, website names (DNS lookups) only, blocked-site alerts sent to
  the parent's account with site name, time, child and device details, allowed lookups answered by
  public DNS providers (Google and Cloudflare) and not stored or sent to Haris servers, never used
  for ads, redirection or monetisation.
- **FR-011**: The statement that no data is sent to external servers MUST be removed in both
  languages.
- **FR-012**: The VPN item description MUST read "Blocks inappropriate websites using a local VPN
  on this device. Blocked-site alerts are sent to the parent's Haris account." (and approved
  Arabic).
- **FR-013**: The general monitoring consent's web item MUST NOT describe itself as consent to the
  VPN and MUST state that Safe Browsing's VPN is asked for separately (proposed text under "Text
  Pending Approval").
- **FR-014**: Section 11 "Local VPN Service" of the privacy policy MUST be brought into line with
  FR-010 in both the bundled in-app copy and the hosted copy (`harisfamily.com/privacy-policy/`,
  feature 007): it MUST state that blocked-site alerts (site name, time, child and device details)
  are sent to the parent's Haris account, that allowed lookups are answered by public DNS
  providers (Google and Cloudflare) and not stored or sent to Haris servers, and MUST NOT claim
  that no browsing data at all leaves the device. The new wording requires owner sign-off before
  release; publishing the hosted copy uses the out-of-band credentials from feature 007 and is
  performed by the owner.

**Existing installs**

- **FR-015**: On every app open, a set-up child device without Safe Browsing consent (whether set
  up before or after this feature) MUST show the disclosure before the normal start screen is
  usable. "Not now" dismisses it only until the app is next opened; it remains reachable via the
  VPN item in the meantime (FR-008). This repeats until "Agree & continue" is tapped. A single
  "Not now" MUST NOT permanently suppress the disclosure.
- **FR-016**: (Cross-reference only.) FR-005 and FR-006 cover such devices; no extra behaviour.

**Approval-needed notification**

- **FR-019**: When a VPN start is skipped for missing Safe Browsing consent while web filtering is
  enabled on the device (the device's local copy of the parent's policy, kept in sync by
  background policy sync), the child device MUST show a standard, dismissible
  notification "Safe Browsing needs approval" whose tap opens the Safe Browsing disclosure (never
  Android's VPN dialog directly). At most one such notification may exist at a time; it MUST be
  removed as soon as consent is recorded. If dismissed, it MAY be shown again on a later skipped
  start, but no more than once per 24 hours.
- **FR-020**: The notification MUST NOT be shown when web filtering is disabled by the parent's
  policy, and MUST NOT be the VPN-active notification or resemble it (different channel, title
  and small icon).

**General consent decline**

- **FR-017**: Cancel and system Back on the general monitoring consent MUST navigate to a defined
  screen that explains monitoring cannot start without consent and offers "Review consent", which
  returns to the general consent. The app MUST NOT exit or show a blank screen.

**Demonstration**

- **FR-018**: The flow MUST allow agree, decline and re-open to be demonstrated end to end on one
  device in a single recording of at most 90 seconds, with no hidden step (e.g., no developer
  setting or data wipe) needed between them.

### Key Entities

- **Safe Browsing Consent**: Per-device record that the parent explicitly agreed to the Safe
  Browsing disclosure. Attributes: granted (yes/no), time granted. Independent of the general
  monitoring consent; lives and dies with the device's setup state.
- **Safe Browsing State** (as shown to the user): one of *on* (consent + OS permission + VPN
  running), *off – not decided*, *off – declined*, *off – system dialog cancelled*. The last three
  share the "off" text.
- **Disclosure Origin**: what opened the disclosure, used to return the parent there on "Not now":
  `setup` (Permissions Setup, including when reached from settings or the dashboard),
  `app_start` (FR-015), `notification` (FR-019).

## Approved Text (English — verbatim, binding)

**Disclosure**

- Title: Safe Browsing uses a VPN
- Intro: Haris uses Android's VpnService to block harmful and adult websites on this device.
- Haris creates a local VPN on this device. There is no remote VPN server, and your IP address and
  location do not change.
- It checks only the names of websites this device looks up (DNS). It does not read web pages,
  messages or other apps.
- When a website is blocked, an alert with the website name, the time, and this child's and
  device's details is sent to the parent's Haris account.
- Lookups for allowed websites are answered by public DNS services (Google and Cloudflare). Haris
  does not store them or send them to its servers.
- Haris never uses the VPN for ads or to redirect or monetize traffic.
- Buttons: Agree & continue / Not now

**VPN item**

- Description: Blocks inappropriate websites using a local VPN on this device. Blocked-site alerts
  are sent to the parent's Haris account.
- When off: Safe Browsing is off. Tap to review and turn on.

## Text Pending Approval

### Arabic translation (Modern Standard Arabic, matching the tone of existing Arabic strings)

| English | Arabic (proposed) |
|---|---|
| Safe Browsing uses a VPN | التصفح الآمن يستخدم شبكة VPN |
| Haris uses Android's VpnService to block harmful and adult websites on this device. | يستخدم حارس خدمة VpnService في نظام أندرويد لحظر المواقع الضارة ومواقع البالغين على هذا الجهاز. |
| Haris creates a local VPN on this device. There is no remote VPN server, and your IP address and location do not change. | ينشئ حارس شبكة VPN محلية على هذا الجهاز. لا يوجد خادم VPN بعيد، ولا يتغير عنوان IP الخاص بك أو موقعك. |
| It checks only the names of websites this device looks up (DNS). It does not read web pages, messages or other apps. | يفحص فقط أسماء المواقع التي يستعلم عنها هذا الجهاز (DNS). ولا يقرأ صفحات الويب أو الرسائل أو التطبيقات الأخرى. |
| When a website is blocked, an alert with the website name, the time, and this child's and device's details is sent to the parent's Haris account. | عند حظر موقع، يُرسل تنبيه يتضمن اسم الموقع والوقت وبيانات هذا الطفل وهذا الجهاز إلى حساب ولي الأمر في حارس. |
| Lookups for allowed websites are answered by public DNS services (Google and Cloudflare). Haris does not store them or send them to its servers. | تتم الإجابة عن استعلامات المواقع المسموح بها عبر خدمات DNS عامة (Google وCloudflare). ولا يخزّنها حارس ولا يرسلها إلى خوادمه. |
| Haris never uses the VPN for ads or to redirect or monetize traffic. | لا يستخدم حارس شبكة VPN أبداً للإعلانات أو لإعادة توجيه حركة الإنترنت أو تحقيق الربح منها. |
| Agree & continue | أوافق وأتابع |
| Not now | ليس الآن |
| Blocks inappropriate websites using a local VPN on this device. Blocked-site alerts are sent to the parent's Haris account. | يحظر المواقع غير اللائقة باستخدام شبكة VPN محلية على هذا الجهاز. تُرسل تنبيهات المواقع المحظورة إلى حساب ولي الأمر في حارس. |
| Safe Browsing is off. Tap to review and turn on. | التصفح الآمن متوقف. اضغط للمراجعة والتفعيل. |

### New English strings not supplied in the request (proposed)

| Where | Proposed English | Proposed Arabic |
|---|---|---|
| General consent, web item detail (FR-013; replaces "Web addresses are filtered to block inappropriate sites. A local VPN does this on-device.") | Website names are checked to block inappropriate sites. Safe Browsing uses a local VPN and asks for your separate consent before it turns on. | يتم فحص أسماء المواقع لحظر المواقع غير اللائقة. يستخدم التصفح الآمن شبكة VPN محلية ويطلب موافقتك بشكل منفصل قبل تفعيله. |
| Consent-declined screen title (FR-017) | Monitoring is not set up | لم يتم إعداد المراقبة |
| Consent-declined screen body | Haris cannot protect this device until a parent or guardian reviews and accepts the monitoring consent. | لا يستطيع حارس حماية هذا الجهاز حتى يراجع ولي الأمر أو الوصي الموافقة على المراقبة ويقبلها. |
| Consent-declined screen action | Review consent | مراجعة الموافقة |
| Approval-needed notification title (FR-019) | Safe Browsing needs approval | التصفح الآمن بحاجة إلى موافقة |
| Approval-needed notification text | A parent turned on Safe Browsing. Tap to review and turn it on. | فعّل ولي الأمر التصفح الآمن. اضغط للمراجعة والتفعيل. |

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Agree, decline and re-open can be recorded end to end on one child device in a single
  video of 90 seconds or less.
- **SC-002**: Across all entry points E1–E10 (and any added during planning), 0 paths start the VPN
  or show the system VPN dialog without recorded Safe Browsing consent, verified per entry point
  (E10: the VPN does not stay up; the brief notification is the owner-decided residual).
- **SC-003**: 0 in-app strings or bundled documents, in English or Arabic, and 0 statements in the
  hosted privacy policy's section 11, contradict the audited VPN behaviour, verified by a full
  review of every item in the audit list.
- **SC-004**: 100% of skipped VPN starts due to missing consent produce a log entry under the
  dedicated tag; 0 such skips are silent.
- **SC-005**: On an updated pre-feature install, the disclosure appears on the first app open in
  100% of test runs, and the VPN is not running before the parent agrees.
- **SC-006**: Cancelling or backing out of the general monitoring consent results in a defined
  explanation screen in 100% of attempts (no blank screen, no app exit).
- **SC-007**: The next store submission is not rejected under the VpnService policy.

## Data-Flow Note (Constitution Principle I)

This feature adds no new data collection or transmission. It adds one on-device record (Safe
Browsing consent, yes/no plus time) that never leaves the device. VPN data flows are unchanged and
are described, not altered, by the disclosure.

## Permission Justification (Constitution Principles IV/V)

No permission is added or removed. The existing VPN permission maps to the named enforcement
feature "Safe Browsing (local DNS web filtering)". It continues to be requested only through
Android's system VPN dialog, never through runtime permission requests; this feature only adds a
mandatory disclosure and consent gate in front of that dialog and in front of every VPN start.

## Assumptions

- The disclosure is shown on the child device; the "parent" is the adult setting up or managing
  that device, as in the existing general consent.
- "App open" for FR-015 means the app's UI being opened fresh (cold start or relaunch from the
  launcher after the app's screen was closed), even while Haris's background services keep the
  app process alive; it does not include returning to a still-open app from recents or another
  app. The plan defines the exact trigger.
- The disclosure is shown before the system dialog every time, even if consent was given earlier
  and only the system dialog was cancelled; this keeps the order demonstrable and unambiguous.
- Parent-side display of Safe Browsing being off relies on existing protection-status reporting;
  no backend change is made.
- No separate "withdraw Safe Browsing consent" action is added; when the parent turns web
  filtering off (remotely, applied by background sync) the VPN stops but consent is not
  withdrawn. The child-side settings toggle is unreachable today and stays so.
- The current branch already exists for feature 017; branch creation for this feature is left to
  the owner (no branch hook is configured).

## Out of Scope

DNS filtering behaviour, blocklists, alert payloads, ML pipelines, AccessibilityService, tamper
detection logic, backend, 16 KB page-size work, and the store listing.
