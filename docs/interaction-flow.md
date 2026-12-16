# TVXueTang English — Interaction Hierarchy

This document describes the end-to-end interaction after the redesign: **who sees what, where; what happens when something is tapped; and where the Back key goes**. It covers the TV / mobile app, the Parent app, the browser-based parent console, and the first-time delivery flow (USB drive).

---

## 0. Overview: one main path

```
Install the TV edition from a USB drive → first launch shows the Welcome page
   ├─ [Scan QR with phone] Download and install the Parent app
   │      └─ Parent app → enable permissions on the TV (one-tap wireless ADB) → tap "Always allow" on the TV dialog
   ├─ [Set up permissions on this TV] → permission guide → finish (opens Parent Settings / start learning)
   ├─ [Start Learning] → pure study mode (no permissions, no password)
   └─ [Exit to TV Home] → exit (next launch still shows the Welcome page)

Later launches → straight to the study screen (Welcome page is not shown again)
```

Core principles:

1. **The Welcome page appears only on first launch**: `welcome_seen=true` is written only when the user truly leaves the guide (tapped "Start Learning" and entered, or finished on the permission guide page). Exiting directly keeps the QR page for next time.
2. **Admin password is optional**: viewing questions, reviewing flashcards and watching lessons never needs a password; only entering **Parent Settings / the LAN parent console** does.
3. **The Parent app only grants permissions, it never installs APKs**: it no longer pushes installers to the TV; it only enables system permissions over wireless ADB.
4. **One hidden entry everywhere**: on the study screen, press **↑ five times at the very top** on the TV, or **tap the top-left title five times** on a phone, to reopen Parent Settings.

---

## 1. TV edition (TV / phone & tablet)

### 1.1 Launch decision (MainActivity)

| Condition | Destination |
|---|---|
| `welcome_seen == false` (first launch) | Welcome page `WelcomeActivity` (`#/welcome`) |
| `welcome_seen == true` | Normal study screen (`#/quiz`, or the Study Hub `#/hub` when available) |

Launch no longer checks whether an admin password exists, and never jumps straight to the password setup page.

### 1.2 L1 Welcome page (WelcomeActivity · `#/welcome`)

Layout:

- **Left**: the headline "Welcome to TVXueTang", explanatory copy, three action buttons, and a bottom note (where the hidden entry is).
- **Right**: the Parent app download QR card (rendered by `qrcode.min.js`; the content comes from `AppLinks.PARENT_APK_URL`), followed by three steps and the full download URL text.
- The top bar and update banner are hidden on this page for a fully immersive screen.

Actions and results:

| Action | Call | Result |
|---|---|---|
| Start Learning (primary button, default focus) | `welcomeStartStudy()` | Writes `welcome_seen/onboarded`; saves `supervisionEnabled=false`; dismisses the control layer; enters the study screen |
| Set Up Permissions on This TV | `welcomePermissions()` | Opens the permission guide (`from_welcome=true`) |
| Exit to TV Home | `welcomeExit()` | Finishes the activity and returns to the launcher (**does not** write `welcome_seen`; the Welcome page shows again next launch) |
| Remote Back key | `window.TV.back` → `welcomeExit()` | Same as "Exit to TV Home" |

Remote: arrow keys move focus (up/down between buttons), OK confirms, Back exits.

### 1.3 L2 Permission guide (OnboardingActivity)

Entry points:
- "Set Up Permissions on This TV" on the Welcome page (`EXTRA_FROM_WELCOME=true`);
- Existing users coming from Parent Settings / a system notification (normal mode).

Layout: title, current status and action buttons on the left; a permission checklist on the right (each row shows "Enabled / Go enable"; refreshed automatically when returning from system settings). Two columns on wide screens, a single column on phones.

Permission checklist (by priority):

| Permission | Required | Purpose |
|---|---|---|
| Display over other apps | Required | Show the study page on top of other apps when time is up |
| Accessibility service | Optional | Detect app switches (not supported on some TVs) |
| Notification access | Optional | Revive after being cleaned up; notification content is never read |
| Usage access | Optional | Measure time spent in other apps |
| Run in background | Optional | Disable battery optimisation |
| Anti-uninstall | Optional | Device admin app; parents can turn it off at any time |
| Open system settings | Entry | Fallback when a brand hides the stock settings app |
| Notifications (non-TV, Android 13+ only) | Optional | Persistent notification |

Buttons:

| Button | When entered from Welcome | When entered normally | Result |
|---|---|---|---|
| Done, open Parent Settings (primary) | Shown | Shown | `supervisionEnabled=true`; starts the guard service; writes `welcome_seen/onboarded`; returns `RESULT_OK`; opens Parent Settings |
| Start Learning first | Shown | Shown | Same as above, but enters the study screen |
| Quiz & flashcards only (no permissions) | Hidden | Shown | `supervisionEnabled=false`; enters the study screen directly without permissions |
| Back to guide / Back | Returns to Welcome | Goes back | Finishes the page; Welcome receives a cancel result and stays on the Welcome page |

Back key: same as the "Back" button. Only "Done", "Start Learning first" and "Quiz & flashcards only" write `welcome_seen`; going back does not.

### 1.4 L3 Parent Settings (ParentActivity)

Entry: Welcome page → permission guide → Done opens Parent Settings; or the hidden entry on the study screen.

State machine:

1. **No password set**: shows the "Set admin password" form.
   - The subtitle explains "there is no default password";
   - Enter a 6–64 character password and confirm → save → treated as verified for 2 minutes → opens the connection page;
   - **"Skip for now and start learning"**: skips the password and goes to the study screen; the hidden entry can reopen password setup at any time.
2. **Password set and verified within the last 2 minutes**: opens the connection page directly.
3. **Password set but more than 2 minutes ago / cold start**: shows the "Parent verification" password prompt; five consecutive wrong entries trigger a cooldown: 60 s at 5 failures, 120 s at 10, 300 s every 5 failures from 15 onward.
4. Staying on the connection page for more than 60 s and returning to the foreground requires verification again.

Connection page (`#/pair`, WebView):

| Element | Behaviour |
|---|---|
| LAN address QR code | Scan with a phone to open `http://<TV IP>:<port>/admin/` |
| Open the console on this device | Only on phones / tablets: opens `/admin/` directly; hidden on TV (many TV system WebViews are too old to render the React console reliably, so TVs always use the phone QR code) |
| Copy address | Copies the LAN console address |
| Back to quiz | Returns to the study screen |
| Permission settings | Opens the permission guide (OnboardingActivity) |
| Change password | Opens the password change form (Cancel returns to the connection page) |

Transitions and first frame:

- The TV `WebShell` User-Agent contains `TVXueTang-TV`; an inline script in `index.html` adds the `tv-device` class and the theme before styles apply, avoiding a white flash of the phone light theme on first paint;
- When verification passes / the connection page opens, `ParentActivity` first shows a loading overlay in the current theme colour ("Opening parent console…"); the WebView renders behind it and fades out 180 ms after the page reports `pageReady` or `onPageFinished`, avoiding a white flash after password entry.

### 1.5 L4 Study screen

- **Study Hub `#/hub`**: available in pure study mode or during free time; offers Today's Review, wrong-answer review first, flashcard review and quiz rounds.
- **Quiz page `#/quiz`**: single choice, true/false, multiple choice, fill-in-the-blank, handwritten / voice answers; right/wrong feedback; remote key hints along the bottom.
- **Lock page `#/lock`**: time is up / outside allowed hours / rounds used up / rest period / restricted app; shows the matching message and available actions (start quiz, go home, parent unlock, etc.).

Back key behaviour (`window.TV.back`):

1. A numeric PIN dialog is open → close the dialog;
2. On the Welcome page → exit to the launcher;
3. On the connection page → back to quiz;
4. On the quiz page or a non-settings lock page and the Hub is available → return to the Study Hub;
5. Pure study mode or exit allowed → return to the launcher / previous task;
6. Otherwise → show a "not available" hint (controlled state).

Hidden entry:

| Device | Action | Result |
|---|---|---|
| TV | Press remote ↑ five times at the very top of the study screen | Opens Parent Settings |
| Phone / tablet | Tap the top-left brand title five times | Opens Parent Settings |

### 1.6 Parent console in the browser (`/admin/`)

- Same Wi-Fi as the TV: scan the QR code or open `http://<TV IP>:<port>/admin/`.
- If no admin password is set: login explicitly says the TV has no admin password yet and asks you to create one in Parent Settings on the TV first.
- If a password is set: log in to manage time rules, question banks, grading, devices, learning records and more.

---

## 2. Parent app (Parent)

Minimal permissions: only `INTERNET` + `ACCESS_NETWORK_STATE`, no sensitive permissions.

### 2.1 L1 Home (ParentHomeActivity)

- Top bar: "TVXueTang + version", network status, and "Add device" on the right (opens the permission wizard).
- Automatically scans the LAN and lists TVs / tablets running TVXueTang (online / offline, TV vs phone/tablet, version, question count).
- Pull down to rescan; an empty list lets you enter an IP manually.
- Tapping a device row opens the device console.
- The language switch button has been removed (English-only edition).

### 2.2 L2 Enable-TV-permissions wizard (AdbWizardActivity)

1. **Brand guide card**: per-brand, 3-step ADB debugging cheat sheet (switch brands horizontally).
2. **Target device card**: enter an IP or `IP:port`, or tap "Scan devices" to probe port 5555 across the LAN and fill in a candidate.
3. **Enable permissions card**: explanation + primary button "Start enabling permissions".
4. **Progress card**: live status for connect, authorise and each permission step (running / done / attention / failed); when the TV shows the authorisation dialog it highlights "tap 'Always allow' on the device"; when finished you can "Open console".

Note: this wizard **only enables permissions**; it never downloads, installs or replaces apps on the TV (install the TV edition first from a USB drive).

### 2.3 L3 Device console (DeviceConsoleActivity)

- Embeds the device's `/admin/` console (requires that device's admin password).
- When the device is offline or permissions are missing, quick actions appear: reconnect, one-tap enable permissions (opens the ADB wizard prefilled with the IP).
- The top menu keeps only "Enable permissions / Pin to top / Refresh / Copy address"; the old "Install app" entry is gone.

### 2.4 Update check

- Only reads `update.json` from the `main` branch of this repository (no third-party distribution API is called).
- When a new version is found, an update card appears at the top of the home screen linking to this repository's Releases for a manual download and install.

---

## 3. QR codes and address map

| Location | Content | Code |
|---|---|---|
| TV Welcome page QR | Fixed Release direct link to `TVXueTang-English-Parent.apk` | `AppLinks.PARENT_APK_URL` |
| TV connection page QR | LAN console address `http://<ip>:<port>/admin/` | Generated at runtime in `#/pair` |
| TV update manifest | `main/update.json` | `Updater.OWNER_REPO` |
| Parent app update manifest | `main/update.json` | `ParentLinks.RAW_UPDATE_JSON` |
| Parent app fallback download page | This repository's Releases | `ParentLinks.RELEASES_URL` |
| Parent app download URL | `TVXueTang-English-Parent.apk` | `AppLinks.PARENT_APK_URL` |

Fixed Release tag: `en-build` (overwritten by `.github/workflows/build-apk.yml` on every build). The parent APK is also mirrored on Gitee at `https://gitee.com/jelly-mulberry/tvxuetang-en-apk/releases/download/en-build/TVXueTang-English-Parent.apk`.

---

## 4. States and edge cases

| Situation | Behaviour |
|---|---|
| Power unplugged / exited right after first open | `welcome_seen` is not written; next launch shows the Welcome page and QR code again |
| Back pressed after entering the permission page from Welcome | Returns to Welcome; the QR code can be scanned again or "Start Learning" chosen |
| Permission page finished but password setup skipped | Goes straight to learning; the console login will remind you to set a password on the TV first |
| Repository visibility | The repository is public, so Release assets and `update.json` can be downloaded anonymously; making it private breaks QR downloads and in-app updates |
| TV system WebView missing | The Welcome page shows a fallback ("Cannot open the welcome page: system WebView missing") with Retry and Exit |
| Parent app cannot find the device | Enter the IP manually or rescan from the device card; make sure the phone and TV share the same Wi-Fi and network debugging is enabled on the TV |
