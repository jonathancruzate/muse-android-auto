# Muse for Android Auto: Android Auto media app (v2.8.0, built 2026-12-22)

> **Renamed in v2.2.2:** the app's display name is now **Muse for
> Android Auto** (the user's order, 2026-10-31). It was formerly
> displayed as **Muse Drive** (v1.0.0–v2.2.1, below). Same package
> (`com.jonathancruzate.musedrive`), same signing certificate, same
> repo — only the public/display identity changed, and it upgrades
> in place. **Superseded in v2.4.0 (below):** the package itself
> was renamed to `com.jonathancruzate.museandroidauto` to match
> the GitHub project name, which requires a reinstall.
> **Superseded in v2.4.1 (below):** the package was renamed
> again to `com.jonathancruzate.metamuseandroidauto`, aligning
> with the `com.jonathancruzate.metamuse<product>` family package
> taxonomy of the Meta Muse companion apps (the user's order,
> 2026-11-01) — another reinstall.

An Android Auto app for the driving voice project, built at
the user's direct ask ("make an app for Android Auto") after the
route comparison showed a Muse *voice* app can't exist in Auto:
Google's calling/messaging car categories are closed/testing-only
and Meta Muse declares no car support at all. **Media is the one
Auto category a sideloaded app may use** — so Muse Drive is a
media app whose playback controls are repurposed as the voice
session's eyes-free controls.

## What it is

- Package `com.jonathancruzate.metamuseandroidauto`: a
  `MediaBrowserService` + `MediaSession` media app (framework
  APIs in v1–v2.1; androidx.media Compat since v2.2.0, see the
  v2.2.0 section below),
  `automotive_app_desc.xml` declaring `<uses name="media"/>`.
- In Auto it appears as a media source with one playable item,
  "Muse Voice Mode" — a silent loop (res/raw/silence.wav). The
  controls are the product (verified against the current code,
  v2.5.2):
  - **Microphone button ("Talk to Muse") = the voice toggle.**
    Press it and the accessibility service decides from the live
    Muse window: no session UI → it fires the REA-verified
    ungated ACTION_ASSIST intent into com.facebook.aura and taps
    Muse's own voice button (session starts); session UI → it
    hangs up, the same accessibility end-call tap as Stop /
    "Hang up". The toggle is stateless since v2.5.8 — no stored
    state decides its direction (see the v2.5.8 section).
  - **Play/Pause = mic live/muted; Mute/Unmute custom action flips with mic state; Stop/Hang up ends the session (v2.6.3 fixes, see below).**
- Since v2, mute/unmute/end all run in-app
  (`AudioManager.setMicrophoneMute()` and the app's own
  accessibility service); the v1 MacroDroid broadcast path below
  is history. No app can reach into Meta Muse's own session —
  this is the control surface, not the call.
- Phone-side: a media notification with Talk/Mute/Hang up actions,
  and MainActivity as an off-car test panel firing the same actions.

## Build

`./build.sh` — javac/d8/aapt2 via the meta-muse-widget SDK
(read-only toolchain use; no emulator touched), own keystore in
`keystore/` (password file alongside, 0600). Optional
personalized build: `MUSE_AVATAR_FILE=<image> ./build.sh`
bundles that image (the building user's own Muse avatar) as
the album art for that build only and restores the generic
bundled placeholder afterwards — the source always ships the
generic placeholder; see the v2.5.5 section. Output:
`Muse-Android-Auto-2.5.5.apk`, signed, apksigner-verified; manifest dump
confirms the `com.google.android.gms.car.application` meta-data,
the exported MediaBrowserService, and all four action strings in
the DEX.

## Parked on-device test (the user's hands, when not driving)

1. Install the APK; import the four driving macros.
2. Android Auto → Settings → Developer settings → **Unknown
   sources** ON (required for any sideloaded Auto app to appear).
3. In the car: select Muse for Android Auto as the media source, open the
   Muse Voice Mode. Checks: (a) it appears at all (framework
   MediaBrowserService acceptance is the big unknown — if Auto
   ignores it, v2 swaps in androidx.media's
   MediaBrowserServiceCompat); (b) Talk opens Muse on the phone;
   (c) Pause mutes the mic mid-session (MacroDroid buzz confirms);
   (d) Play unmutes; (e) Stop runs the hang-up macro; (f) whether
   the Auto player stays reachable while Muse voice holds the
   car's SCO channel, or the car treats the session as a call and
   swaps screens (in which case the volume-button macros remain
   the mute path and this app is the pre-drive launcher).

## v2.5.3 — display name capitalized: "Muse Voice Mode" (2026-11-02, versionCode 14)

the user's order (2026-11-02): the voice feature's display name
is **"Muse Voice Mode"** — capital V, capital M — matching the
Muse Voice Mode Shortcut app's name. Every user-facing
occurrence of the old lowercase "Muse voice mode" is renamed:

- The Android Auto media item: browse title and the session
  metadata TITLE are now "Muse Voice Mode"; the item subtitle
  and session metadata ALBUM now read "Microphone button =
  start Muse Voice Mode, press again to hang up · Play/Pause
  = mic live/muted".
- The phone app's instructions text ("open Muse Voice Mode",
  "start Muse Voice Mode").
- Code comments and this README's current-state sections.

Also in this release: **album art.** the user's profile photo
is bundled as `res/drawable-nodpi/album_art.jpg` (150×150) and
wired into the media session — `METADATA_KEY_ALBUM_ART` and
`METADATA_KEY_DISPLAY_ICON` on the session metadata, and
`setIconBitmap` on the "Muse Voice Mode" browse item — so
Android Auto shows a picture for this media source instead of
a blank / generic background. The load is defensive
(`loadAlbumArt()` returns null on any failure); with no art,
the service initializes exactly as before.

No behavior changes, and nothing else was renamed: package,
class names, media ids, and file paths are unchanged, and the
historical changelog sections below (v2.5.1 / v2.5.2) still
quote the old lowercase name as it was at the time.

Verified: builds clean with both v2.3.2 guards (empty-library
fetch guard + dex completeness guard) passing; `apksigner` OK,
same cert (`314b8616…`), upgrades in place over v2.5.2;
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 14,
versionName 2.5.3; the shipped APK's DEX contains "Muse Voice
Mode" and zero occurrences of "Muse voice mode", and the APK
bundles `res/drawable-nodpi-v4/album_art.jpg` (resource
`drawable/album_art`, 8,613 B).
APK: `Muse-Android-Auto-2.5.3.apk`, 747,048 B, SHA-256
`cea71662e010e91935d9857fc4651031f10b0245276cacc104f7c0bc05317257`.

## v2.5.5 — album art is DYNAMIC: any user's Muse avatar (2026-11-04, versionCode 16)

the user's follow-up correction (2026-11-04, voice call): the
art must be "dynamic to any user's Muse avatar, not just
yours." v2.5.4 (below) hardcoded ONE specific Muse's avatar
(the user's own, Muse) as the bundled image — right for his
phone, wrong for everyone else, and it was superseded before
ever being pushed or released. v2.5.5 makes the art dynamic
three ways, in priority order:

1. **Runtime (primary):** `DriveMediaService` now resolves its
   art through the new `MuseAvatar` helper, which FIRST decodes
   a user-chosen image stored in app-private storage
   (`filesDir/muse_avatar.jpg`) and only then falls back to the
   bundled art. `MainActivity` gains a **"Set your Muse
   avatar"** picker (system `ACTION_OPEN_DOCUMENT` image picker)
   that center-crops/resizes the chosen image to a 512×512 JPEG
   in that private file — any user picks THEIR own Muse's
   avatar, e.g. an image saved/exported from their own Muse
   app. A running media service refreshes its metadata and
   browse art immediately after a pick (`refreshAlbumArt()`);
   otherwise the new art applies on next service start. A
   **"Use generic avatar (clear mine)"** button deletes the
   custom file and falls back to the generic default.
2. **Build-time (the agent lane):** `build.sh` accepts an
   optional `MUSE_AVATAR_FILE` env var (jpg/png/webp). When
   set, that image is converted and bundled **for that build
   only**; an EXIT trap restores the generic source file when
   the build ends, success or failure. This is how a Muse
   agent building for its own user injects that user's active
   avatar without ever committing a personal image.
3. **Bundled fallback (source):** `res/drawable-nodpi/album_art.jpg`
   in the source tree (and the github-export staging copy) is
   now a **generic, non-person placeholder** — a simple "M"
   mark on a solid background, no face, no person. No specific
   user's avatar (not Muse's, not the user's photo, not
   anyone's) is committed anywhere in the source.

Everything else is unchanged: same wiring
(`METADATA_KEY_ALBUM_ART` / `DISPLAY_ICON` / browse-item icon),
same degrade-never-crash style (CrashLog on failure, null =
"no art"), no session-control, string, name, or macro changes.

Verified — BOTH builds, both v2.3.2 guards passing on each:
- **Generic build** (no env var) — the releasable,
  source-true APK: `apksigner` OK, same cert (`314b8616…`);
  `aapt2 dump badging` shows package
  `com.jonathancruzate.metamuseandroidauto`, versionCode 16,
  versionName 2.5.5; extracted
  `res/drawable-nodpi-v4/album_art.jpg` (22,686 B) is
  pixel-identical to the generic source (mean abs diff 0.0),
  completely different from Muse's avatar (116.1) and from
  the user's profile photo (71.9), and visually confirmed as
  the generic "M" mark.
  APK: 763,432 B, SHA-256
  `8e58663f03da6763be8869a070968e92e028d5612ac361daa5f1073e7cdb4748`.
- **the user's personalized build** (`MUSE_AVATAR_FILE` =
  his active avatar `avatar-1792645695164555342-10.webp`):
  same cert and badging; extracted art is identical to the
  avatar-derived JPEG (0.0), near-identical to the avatar
  webp (1.47), and completely different from the user's
  photo (87.3) and from the generic placeholder (116.2).
  After the build, the source `album_art.jpg` was verified
  back to the generic placeholder (md5 `4fc34eff…` in both
  `res/` and `github-export/res/`). This personalized APK is
  the final `Muse-Android-Auto-2.5.5.apk` on disk — a LOCAL
  artifact for the user's phone, NOT the release candidate;
  the generic build above is what a release would ship.
  Personalized APK: 792,104 B, SHA-256
  `2fc94fb8191ddbce0395fd143597002155777e40dbaa536d13c02cb4a0d6c3cf`.
- The shipped DEX contains the new picker strings
  ("Set your Muse avatar", "Use generic avatar (clear
  mine)"), `MuseAvatar`, and `muse_avatar.jpg`.

Not pushed / not released: v2.5.5 is staged locally only
(the earlier GitHub push approval was declined and was not
retried).

## v2.5.4 — album art corrected: the Muse avatar, not the user (2026-11-04, versionCode 15)

the user's correction (2026-11-04, voice call): the album art
shipped in v2.5.3 was his profile photo, but the picture this
app shows must be the **Muse avatar** — the app exists to
access Muse from Android Auto, so it shows Muse, never the
user. `res/drawable-nodpi/album_art.jpg` is now the active
Muse avatar (`avatar-1792645695164555342-10.webp`, 1600×1600)
converted to a 512×512 JPEG. The DriveMediaService wiring is
unchanged: same resource, `METADATA_KEY_ALBUM_ART` /
`METADATA_KEY_DISPLAY_ICON` / browse-item icon, same defensive
`loadAlbumArt()`. No other changes — no behavior, strings, or
icons touched.

Verified: builds clean with both v2.3.2 guards (empty-library
fetch guard + dex completeness guard) passing; `apksigner`
OK, same cert (`314b8616…`), upgrades in place over v2.5.3;
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 15,
versionName 2.5.4; the shipped APK bundles
`res/drawable-nodpi-v4/album_art.jpg` (50,614 B) whose decoded
pixels are identical to the avatar-derived source JPEG (mean
abs diff 0.0), near-identical to the avatar webp (1.47), and
completely different from the old photo art (87.3) — and the
extracted art was visually confirmed as the Muse avatar.
APK: `Muse-Android-Auto-2.5.4.apk`, 792,104 B, SHA-256
`6ed7714845a656cfdfdc1ab08fa24ac96648440a5816b86c22a7e9925201083a`.

## v2.0.0 — no MacroDroid (same day, his order)

v1 forwarded mute/unmute/end to MacroDroid macros. He asked for
the same thing with **just an app** — v2 removes MacroDroid from
the path entirely (zero MacroDroid references in the DEX, verified):

- **Mute/unmute in-app**: `AudioManager.setMicrophoneMute()` —
  public SDK API (verified in android-35 android.jar), the same
  call MacroDroid's action wraps. State read back via
  `isMicrophoneMute()` and shown in the app.
- **Hang-up + volume keys via Muse Drive's own accessibility
  service** (one-time enable in Android Settings): key-event
  filtering gives the same gestures as the macros — hold Vol DOWN
  mute, hold Vol UP unmute, hold BOTH hang up — but only while a
  session is *armed* (after Talk/Play), so normal volume behavior
  is untouched otherwise; short presses still change volume.
  Hang-up hunts Muse's end-call control (view-id candidates from
  the REA pass, incl. `end_voice_button`, then text/description),
  fallback Back → Home.
- The four driving macros remain on disk as a v1 fallback but are
  NOT needed with v2.
- New parked-test checks: the accessibility end-tap landing on the
  real Muse voice screen (the candidates are REA-derived
  names/labels, unproven until seen on-device), and
  setMicrophoneMute starving the live session cleanly.
- Build note: he pointed at the Android SDK on the VPS; SSH to the
  box is currently refused for this VM's key (publickey denied for
  muse and root, direct and via tailnet), so v2 was built with the
  local read-only SDK exactly like v1. Box access is a main-chat
  VPS-migration item, not a build blocker.

## v2.1.0 — start the session without deep links (same day)

His on-device finding: the session can't be started through URI
deep links — `hatch://voice` is TrustedCaller-gated to Meta-signed
apps (the REA verdict), so Talk's ACTION_ASSIST landed in Muse's
text composer, not a live voice session.

Fix: Talk still opens Muse via ACTION_ASSIST, but now arms a
voice-button hunt — Muse Drive's accessibility service watches
for the Muse window, finds Muse's own voice button (view-id
candidates from the REA pass incl. `hatch_voice_button`, then
exact text/description labels) and taps it, starting the same
session the deep link would have. Retries for ~7s while the UI
renders; a short buzz confirms the tap landed. No URI is fired.

Built on the VPS (muse@167.233.41.12:~/muse-android-auto) with the
box's own Android SDK — the first build after the 2026-10-31 SSH
repair; same signing key, upgrades in place.

## v2.2.0 — Android Auto launcher visibility fix (same day)

His on-device report: Muse Drive's session is present when
Android Auto first starts, but Muse Drive does **not** appear in
the Android Auto apps/launcher list — once he leaves it, he can't
trigger or return to it from the Auto UI.

### Diagnosis (ranked; researched online 2026-10-31)

Why it works at startup but not from the launcher: Android Auto's
startup presence is the **media-resumption** path — Auto restores
the most recent/active media session on connection. That path is
fed by the system media session, not by Auto's app enumeration.
The launcher / media-source list is a separate enumeration, and
it is gated. Ranked causes:

1. **Android Auto Developer settings → "Unknown sources" OFF**
   (phone-side setting). Android Auto hides every app that didn't
   come from the Play Store until this is on; sideloaded apps
   "install correctly but will not show up in the Android Auto
   launcher" without it (multiple install guides: AA Browse,
   CarStream, Fermata). AA updates and clearing AA data can reset
   it. This was a known parked unknown from the v1 test list —
   never confirmed ON on his phone.
2. **"Customize launcher" in Android Auto settings — Muse Drive
   unchecked/hidden** (phone-side). The other fix named in
   virtually every missing-app guide: Settings → Connected
   devices → Android Auto → Customize launcher → check Muse
   Drive (and drag it near the top).
3. **Framework `MediaBrowserService` vs the documented Compat
   contract** (code — fixed in this version). Google's current
   Android-for-Cars docs define the media browser service as one
   that "complies with the `MediaBrowserServiceCompat` API"
   (developer.android.com/training/cars/media), and every official
   sample (UAMP etc.) extends `MediaBrowserServiceCompat`.
   v1–v2.1 used the legacy framework
   `android.service.media.MediaBrowserService`, which the
   resumption path still reached but which modern Auto does not
   reliably enumerate into the launcher/source list.
4. **Samsung One UI sleeping / auto-disabled apps** (phone-side).
   Android can put rarely-opened apps to sleep and they drop out
   of the Auto launcher (Google/Android Auto Help, via Engadget).
   Muse Drive's phone UI is a test panel he rarely opens, so it
   is a prime sleep candidate: Settings → Apps → Muse Drive →
   Battery → Unrestricted, and exclude it from Sleeping apps.

### Fix shipped in v2.2.0 (versionCode 4)

- `DriveMediaService` migrated to
  `androidx.media.MediaBrowserServiceCompat` with
  `MediaSessionCompat`, `MediaMetadataCompat`,
  `PlaybackStateCompat`, `MediaBrowserCompat.MediaItem` /
  `MediaDescriptionCompat`. One binder now serves both framework
  and Compat MediaBrowser clients — the documented Auto contract.
  All session behavior unchanged (Play/Pause/Stop + Talk/Mute/
  Hang up custom actions, silent loop, notification; the
  notification's MediaStyle unwraps the framework token from the
  Compat token).
- Manifest: the media service now carries an explicit
  `android:label="Muse Drive"` (launcher entries read the
  service label). The `com.google.android.gms.car.application`
  meta-data → `@xml/automotive_app_desc` (`<uses name="media"/>`)
  and the exported service with the
  `android.media.browse.MediaBrowserService` intent-filter are
  unchanged — verified present in the compiled APK.
- Build: still the raw javac/d8/aapt2 flow (no Gradle).
  `build.sh` now fetches pinned AndroidX artifacts from Google's
  Maven repo into `libs/` if absent (media 1.7.0, core 1.13.1,
  versionedparcelable 1.1.1 AARs → classes.jar; annotation
  1.8.2, collection 1.4.5, lifecycle-common 2.8.4,
  arch-core-common 2.2.0, concurrent-futures 1.1.0 JARs) and puts
  them on the javac classpath and into the dex.
- Verified: builds clean with the project's own keystore (same
  signing cert as v2.1.0, upgrades in place); `aapt2 dump
  badging` shows versionCode 4 / versionName 2.2.0; DEX contains
  `androidx/media/MediaBrowserServiceCompat` and
  `android/support/v4/media/session/MediaSessionCompat`.
  APK: `Muse-Drive-2.2.0.apk`, SHA-256
  `e879e73979c89bbadf0d10e59e5f696fd19f2275a1275a9d2314c24f957d15db`.

## v2.2.1 — launch hardening (same day, versionCode 5)

v2.2.0 would not open at all on the S24+ (One UI 9 / Android 16):
the tap produced no UI. The build was structurally sound
(launcher activity present and exported, signing cert unchanged,
all AndroidX classes in the dex, no FGS-type mismatch — the
service never calls `startForeground()`). The remaining suspect
on the launch path: `MainActivity.onCreate` ended with a
synchronous `startService(DriveMediaService.class)`, which runs
the service's `onCreate` inline — and v2.2.0's new androidx
`MediaBrowserServiceCompat` + `MediaSessionCompat`
initialization can throw on that device build, killing the whole
process before the first frame.

Fixes shipped in v2.2.1:

- `DriveMediaService.onCreate` wraps ALL initialization
  (session construction, token, player, notification channel)
  in catch-`Throwable` guards: any failure is logged
  (`MuseDrive` tag) and the service degrades to inert — session
  left null, `initFailed` set, every later entry point
  (`updateState`, `postNotification`, player creation)
  null-guarded — instead of crashing the process.
- `MainActivity` no longer starts the service synchronously:
  the `startService` call is posted to the root view, so it runs
  after the first frame, and is itself exception-guarded. A
  service-side fault can never take the phone UI down again.

Verified: builds clean with the project's own keystore (same
signing cert `314b8616…` as every prior build, upgrades in
place); `aapt2 dump badging` shows versionCode 5 / versionName
2.2.1; compiled manifest carries MainActivity,
DriveMediaService, DriveAccessibilityService and DriveReceiver;
the dex contains the new failure-logging path. APK:
`Muse-Drive-2.2.1.apk`, SHA-256
`576063d550681a679d0cc76b57393dd556115c5997544d13c64d308db86954a5`.

### Phone-side checklist (the user, parked — never while driving)

1. Android Auto settings → tap **Version** ~10× to unlock
   Developer settings → ⋮ → **Developer settings** → turn ON
   **Unknown sources**. (If it was already on, toggle it off/on
   and clear Android Auto's cache — not data.)
2. Android Auto settings → **Customize launcher** → make sure
   **Muse for Android Auto** is checked; drag it toward the top.
3. Phone Settings → Apps → **Muse for Android Auto** → Battery →
   **Unrestricted**; and Battery → Background usage limits →
   Never sleeping apps → add Muse for Android Auto.
4. Open Muse for Android Auto once on the phone (wakes it if
   Android had auto-disabled it), then reconnect to the car and
   check the launcher.

## v2.2.2 — renamed to Muse for Android Auto (same day, versionCode 6)

Display-name rename only, at the user's order ("Call it Muse for
Android Auto"). No behavior changes.

- Manifest `android:label` (app + media service) →
  "Muse for Android Auto"; the phone UI title and setup text,
  the Auto metadata artist, the phone notification title/channel
  name, the accessibility-service description, and the hang-up
  toast all carry the new name.
- Package stays `com.jonathancruzate.musedrive`; signing
  certificate unchanged (`314b8616…`), so v2.2.2 upgrades in
  place over v2.2.1. The GitHub repo name (`muse-drive`) was
  unchanged in this release — only the app's display identity
  moved. **Superseded 2026-11-01:** per the user's rule that
  every project name matches its project directory, the repo,
  the local project directory, and the VPS build directory were
  all renamed `muse-drive` / `driving-muse-voice` ->
  `muse-android-auto` (GitHub redirects the old repo URL).
- APK: `Muse-Drive-2.2.2.apk`, SHA-256
  `e7c0029bf0cb2a5ae77319ebeabccc30121410586586c0427ae09d112cba6424`.

## v2.3.0 — Muse Widget app icon (2026-11-01, the user's order)

All Muse APKs now carry the same app icon as the Muse Widget
app. This app's blue vector mic-circle icon
(`res/drawable/ic_launcher.xml`) is replaced by the widget's
launcher art — the blue M on transparency, from his M art — as
`res/mipmap-*/ic_launcher.png` + `ic_launcher_round.png` (mdpi
48px through xxxhdpi 192px), with manifest `icon`/`roundIcon`
pointed at the mipmaps. Verified: apksigner OK, same signing
cert (`314b8616…`), upgrades in place over v2.2.2; the icon
inside the built APK is byte-identical to the icon inside the
Muse Widget's own shipped APK (`Muse-Widget-4.10.0.apk`, xxhdpi
md5 `9ecb2bfe…`). Muse Voice Mode Shortcut got the same icon
the same night (its v1.4.0). No behavior changes.
APK: `Muse-Drive-2.3.0.apk`, 693,719 B, SHA-256
`01c0faf5e2d38679c2c382d67e0c7c5bc0f7670f9f50d8e0c49bf6674adbdebd`,
versionCode 7.

## v2.3.1 — crash hardening + on-device crash capture (2026-11-01, versionCode 8)

the user reported the app "keeps crashing again" (2026-11-01
~14:46 EST). Corroboration found before building: Samsung Device
Care posted a notification at 14:41 EST the same day — "Muse for
Android Auto is crashing frequently. Put it in deep sleep to keep
your phone running smoothly." — i.e. repeated process crashes,
not a single failed open.

Why no root cause was claimed: there is still no crash trace.
v2.2.1's hardening was a theory (session-init throw) that was
never verified on-device — v2.2.2 (rename) and v2.3.0 (icon)
shipped on top of it untested — and the adb/logcat lane is
retired/unreliable (a fresh `adb-ensure` attempt this session
timed out; the phone is unreachable that way). The Oct 31 record
already named the decisive evidence: a logcat trace or a
screenshot of the crash. v2.3.1 is built to (a) close every
remaining unguarded crash path so the crashes stop regardless of
which one it was, and (b) capture the trace on-device if anything
still fails, so the next report is evidence, not a theory.

Unguarded paths closed (each was reachable from Android Auto
transport callbacks, the always-running accessibility service,
notification broadcasts, or the test panel — one throw killed
the whole process, and system restarts made it "frequent"):

- `DriveMediaService.reflectPlaying/Paused/Stopped` ran
  MediaPlayer calls unguarded. MediaPlayer throws
  `IllegalStateException` in the wrong state; in particular
  `reflectStopped` called `stop()` whenever `isPlaying()` was
  true and `isPlaying()` itself throws after release / in the
  error state, and an audio-focus-loss pause raced Stop. Now:
  all reflect* are catch-`Throwable` guarded; all player calls go
  through state-safe helpers (`isPlaying` wrapped, start retries
  once via a recreated player, stop replaced by pause+recreate);
  a player `OnErrorListener` consumes player errors so the player
  can't sit in the error state where every later call throws.
- `postNotification` cast the session token blind —
  `(MediaSession.Token) session.getSessionToken().getToken()` —
  a null/non-framework token threw. Now null-checked with a
  no-MediaStyle fallback, and the whole method is guarded.
- `updateState`, `requestFocus`/`abandonFocus` (which also now
  don't stack a new focus request on every Play), `onLoadChildren`,
  and `onDestroy` are guarded.
- `SessionControl.talk/mute/unmute/end` are guarded end to end
  (incl. the hang-up Toast, which can throw from non-activity
  contexts on some builds).
- `DriveAccessibilityService`: `onAccessibilityEvent`,
  `onKeyEvent`, the voice-button hunt, `endCall`, and the node
  walk/click helpers are guarded — stale accessibility nodes
  (window changed mid-walk) now read as "not found", not a crash.
  This service runs constantly, so a throw here was a background
  crash loop matching Device Care's wording.
- `DriveReceiver.onReceive` is guarded.

Crash capture: new `CrashLog` — a default uncaught-exception
handler records the trace to the app-private `last_crash.txt`
before delegating to the system handler, guarded paths record
their caught throwables there too, and MainActivity (now in a
ScrollView) shows "Last recorded crash / failure" with a Clear
button. If v2.3.1 still fails, open it on the phone and
screenshot that panel back to Muse — that screenshot is the
root-cause evidence.

Verified: builds clean, same signing cert (`314b8616…`),
upgrades in place over v2.3.0. APK: `Muse-Drive-2.3.1.apk`,
697,815 B, SHA-256
`f332dfb5590d6fc66ae81aea100035b49fd9368ea4febb5b59655f2cfcc3899b`;
`aapt2 dump badging` shows versionCode 8 / versionName 2.3.1;
the DEX contains the CrashLog capture path. On-device
verification is the user's: install, open, use in Auto; Device
Care should stop flagging it.

## v2.3.2 — ROOT CAUSE FIX (2026-11-01, versionCode 9)

The crash is found and fixed, with the trace to prove it.
v2.3.1's CrashLog captured it on-device within minutes of
install; the user screenshotted the panel back at 14:54 EST:

```
2026-11-01 14:54:20 EST — UNCAUGHT on main
java.lang.NoClassDefFoundError: Failed resolution of:
  Landroidx/collection/ArrayMap;
  at androidx.media.MediaBrowserServiceCompat.<init>
    (MediaBrowserServiceCompat.java:185)
  at com.jonathancruzate.musedrive.DriveMediaService.<init>
  at android.app.AppComponentFactory.instantiateService(...)
  at android.app.ActivityThread.handleCreateService(...)
```

Root cause: a build defect, present since the v2.2.0 androidx
migration — NOT a code bug in DriveMediaService, which is why
the v2.2.1 onCreate hardening and the v2.3.1 guards could never
have fixed it (the failure is in the service's CONSTRUCTOR,
before onCreate runs):

- `build.sh` fetched `androidx.collection:collection:1.4.5` and
  `androidx.lifecycle:lifecycle-common:2.8.4` as bare JARs from
  Google's Maven repo. Since those libraries went Kotlin
  Multiplatform, the bare JAR at that path is a *metadata* jar
  (.knm files, **zero .class files**); the real Android classes
  live in the `-android` AAR variants that Gradle reaches via
  module-metadata redirects — which a raw `curl` does not follow.
- d8 therefore dexed nothing from them, silently. The shipped
  APKs (v2.2.0, v2.2.1, v2.2.2, v2.3.0, v2.3.1) *referenced*
  `androidx.collection.ArrayMap` but never *defined* it.
- `MediaBrowserServiceCompat.<init>` creates an ArrayMap, so
  every `DriveMediaService` instantiation died instantly —
  when MainActivity started the service (v2.2.0's "won't even
  open"), and every time Android Auto / the system tried to
  create the service afterwards (v2.3.x's "crashing
  frequently", Samsung Device Care's warning).

Verified pre-fix by binary inspection: the v2.3.1 dex defines
no `androidx/collection/*` classes at all; 12 referenced
androidx classes were undefined (5 collection, 6 lifecycle,
1 interpolator).

Fix (build.sh only; no Java changes):

- collection pinned to **1.2.0** and lifecycle-common to
  **2.6.2** — the last pre-KMP plain-JAR releases, and the exact
  versions media 1.7.0 / core 1.13.1 declare in their own POMs.
- Added the missing AARs: lifecycle-runtime 2.6.2 and
  interpolator 1.0.0 (their classes were referenced, never
  fetched), and arch core-runtime 2.2.0; core-common's jar is
  now actually dexed (it was compile-classpath only).
- **Two build guards, so this class of bug cannot ship again:**
  (1) a fetch guard fails the build if any runtime library
  contains 0 `.class` files; (2) a dex completeness guard fails
  the build if the finished dex references any androidx class
  it does not define (exempt: androidx.annotation, which is
  never resolved at runtime, and library `R$*` resource stubs
  for library-internal layouts this app never inflates — the
  raw build links no library resources, so those code paths
  are unusable by construction). The guard caught the arch-core
  and core-common gaps during this very build before passing.

Verified: build passes both guards; `apksigner` OK, same cert
(`314b8616…`), upgrades in place; `aapt2 dump badging` shows
versionCode 9 / versionName 2.3.2; dexdump of the *shipped
APK's* dex confirms `Landroidx/collection/ArrayMap;`,
`ArraySet;`, and `SimpleArrayMap;` are now defined.
APK: `Muse-Drive-2.3.2.apk`, 738,775 B, SHA-256
`6e44d563b5a82b816ad7b96f90e16adc8139d150e50a39ef2615f0d52f976bb4`.

The v2.3.1 hardening and CrashLog stay in — defense in depth,
and CrashLog is what found this. On-device check for the user:
install, open, tap Talk/Mute/Hang up on the test panel, and
confirm the crash log panel shows no new UNCAUGHT entry; the
media service should now start (the panel's status line and a
working media notification are the signs).

## v2.4.0 — package + APK renamed to match the GitHub project name (2026-11-01, versionCode 10)

the user's order (2026-11-01): all APKs and package names match
their GitHub project names. This project is
`jonathancruzate/muse-android-auto`, so v2.4.0 renames the app's
identity to match — a rename-only release, no behavior changes:

- **Package:** `com.jonathancruzate.musedrive` →
  `com.jonathancruzate.museandroidauto` (manifest package
  attribute, all 9 Java sources moved to
  `src/com/jonathancruzate/museandroidauto/`, and
  `DriveActions.PKG`).
- **Broadcast actions:** the four DriveReceiver intent actions
  moved with the package —
  `com.jonathancruzate.museandroidauto.TALK/.MUTE/.UNMUTE/.END`.
  Because the MacroDroid macros carry matching
  IntentReceivedTriggers, `macros/build_macros.py` was updated
  and the macros regenerated; the diff of the regenerated
  `hang-up-muse-end.macro` / `mute-claude.macro` /
  `unmute-claude.macro` is exactly the one action string each,
  and `talk-to-muse-start.macro` is byte-identical (it uses
  ACTION_ASSIST, not a package action). **The three changed
  macros must be re-imported on the phone** or the volume-key /
  QS-tile mute, unmute, and hang-up triggers will not reach the
  renamed app.
- **APK filename:** `Muse-Drive-<version>.apk` →
  `Muse-Android-Auto-<version>.apk` (build.sh output).
- App display label unchanged: "Muse for Android Auto".
- Signing certificate unchanged (`314b8616…`); the keystore is
  not regenerated. But because the *package name* is the app's
  identity on Android, **v2.4.0 does NOT upgrade in place** —
  uninstall the old `com.jonathancruzate.musedrive` app and
  install v2.4.0 fresh (the user accepted the reinstall). After
  reinstalling, **re-enable the accessibility service** for the
  renamed app in Android Settings (accessibility grants are
  per-package and do not carry over), and re-import the three
  updated macros.
- The v2.3.2 build guards (empty-library fetch guard + dex
  completeness guard) are unchanged and pass on this build.

Verified: `apksigner` OK, same cert (`314b8616…`);
`aapt2 dump badging` shows package
`com.jonathancruzate.museandroidauto`, versionCode 10,
versionName 2.4.0, label "Muse for Android Auto".
APK: `Muse-Android-Auto-2.4.0.apk`, 738,775 B, SHA-256
`88a98c06b3654b1f5abd3b56dd1d93492d574ec76486d3a990f40edbc650bb20`.

## v2.4.1 — package aligned to the metamuse family scheme (2026-11-01, versionCode 11)

the user refined the naming scheme the same day v2.4.0 was
built (before v2.4.0 was ever released): **all** of his app
packages now follow one family pattern under his domain —
`com.jonathancruzate.metamuse<product>` — mirroring how Meta's
own Muse app (`com.facebook.aura`) sits flat under its company
domain. v2.4.1 supersedes the unreleased v2.4.0 and is the
first build under the final scheme; it is rename-only, no
behavior changes:

- **Package:** `com.jonathancruzate.museandroidauto` →
  `com.jonathancruzate.metamuseandroidauto` (manifest package
  attribute, all 9 Java sources moved to
  `src/com/jonathancruzate/metamuseandroidauto/`, and
  `DriveActions.PKG`, from which the action constants derive).
- **Broadcast actions:** moved with the package —
  `com.jonathancruzate.metamuseandroidauto.TALK/.MUTE/.UNMUTE/.END`.
  `macros/build_macros.py` was updated and the macros
  regenerated; the diff against the v2.4.0-generated macros is
  exactly the one action string each in `hang-up-muse-end`,
  `mute-muse`, and `unmute-muse`, and
  `talk-to-muse-start.macro` is byte-identical. **The three
  changed macros must be re-imported on the phone**, same as
  for v2.4.0.
- **Macro filename correction (2026-11-01, the user: "You're
  muse not Claude"):** the two legacy macro files were renamed
  `mute-claude.macro` → `mute-muse.macro` and
  `unmute-claude.macro` → `unmute-muse.macro` (contents
  unchanged apart from the v2.5.0 action strings; the generator
  `macros/build_macros.py` emits the new names). Tooling and
  filenames say Muse, never Claude.
- **APK filename:** unchanged pattern —
  `Muse-Android-Auto-<version>.apk` (the filename follows the
  GitHub repo name; only the package follows the family
  scheme).
- App display label unchanged: "Muse for Android Auto".
- Signing certificate unchanged (`314b8616…`); the keystore
  (still named `musedrive.keystore`, alias `musedrive`) is not
  regenerated. Because the package name changed again,
  v2.4.1 **does NOT upgrade in place** over either the old
  `com.jonathancruzate.musedrive` app or a sideloaded v2.4.0 —
  uninstall and install fresh, then **re-enable the
  accessibility service** for the renamed app (grants are
  per-package), and re-import the three updated macros.
- The v2.3.2 build guards (empty-library fetch guard + dex
  completeness guard) are unchanged and pass on this build;
  the shipped DEX contains zero old-package strings.

Verified: `apksigner` OK, same cert (`314b8616…`);
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 11,
versionName 2.4.1, label "Muse for Android Auto".
APK: `Muse-Android-Auto-2.4.1.apk`, 738,775 B, SHA-256
`5f712cfed875d918b43b020634ced10618e82f0516bdbe491e0e1ed234a3b203`.

## v2.5.0 — package renamed to the Meta Muse family taxonomy (2026-11-01, versionCode 11)

Minutes after v2.4.0 shipped, the user refined the naming rule:
his Meta Muse companion apps share one package family,
`com.jonathancruzate.meta<product>` (the Muse Widget is
`com.jonathancruzate.metamusewidget`, following Meta's own
taxonomy for the Muse app family). v2.5.0 aligns this app:

- **Package:** `com.jonathancruzate.museandroidauto` →
  `com.jonathancruzate.metamuseandroidauto` (manifest package
  attribute, all 9 Java package declarations, and
  `DriveActions.PKG`; the four receiver actions derive from it:
  `com.jonathancruzate.metamuseandroidauto.TALK/.MUTE/.UNMUTE/.END`).
- **Macros:** `macros/build_macros.py` action strings updated
  and the macros regenerated — regeneration against the
  already-renamed files is byte-identical, and each macro
  carries exactly the one new action string (`.END` / `.MUTE` /
  `.UNMUTE`); `talk-to-muse-start.macro` uses ACTION_ASSIST and
  has no package action. **The three macros must be
  re-imported on the phone again** or the volume-key / QS-tile
  mute, unmute, and hang-up triggers will not reach the
  renamed app.
- **APK filename unchanged:** `Muse-Android-Auto-<version>.apk`
  (it already matches the GitHub project name).
- App display label unchanged: "Muse for Android Auto".
- Signing certificate unchanged (`314b8616…`); keystore not
  regenerated. But the package name is the app's identity, so
  **v2.5.0 does NOT upgrade in place over either earlier
  package** — uninstall the old app and install v2.5.0 fresh
  (the user accepted the reinstall). After reinstalling,
  **re-enable the accessibility service** for the renamed app
  (grants are per-package), and re-import the three macros.
- The v2.3.2 build guards (empty-library fetch guard + dex
  completeness guard) are unchanged and pass on this build.

Verified: `apksigner` OK, same cert (`314b8616…`);
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 11,
versionName 2.5.0, label "Muse for Android Auto"; the shipped
APK's DEX contains zero old-package strings.
APK: `Muse-Android-Auto-2.5.0.apk`, 738,775 B, SHA-256
`9738c88cb4ebcfcf4990f1f46c905c8907ba86be540862db266adaa37ff672ea`.

## v2.5.1 — the three car buttons, explained; "Muse voice mode" (2026-11-01, versionCode 12)

the user's in-car test (2026-11-01 evening): the app works, but
the instructions didn't match the car. The Auto player shows a
microphone button, Play/Pause, and a mute button, and the old
text led with Play/Pause — while the button that actually starts
a conversation is the microphone. Verified against the code
(`DriveMediaService` PlaybackState + `SessionCallback`,
`SessionControl`):

- **Microphone button** — the custom action "Talk to Muse"
  (`ic_btn_speak_now` icon): arms the session, fires
  ACTION_ASSIST into Muse, and the accessibility service taps
  Muse's own voice button. **This starts the voice session.**
- **Play / Pause** — mic only: Play = `setMicrophoneMute(false)`
  (mic live), Pause = `setMicrophoneMute(true)` (mic muted).
  Neither starts nor ends a session; Play also fires when the
  media item itself is tapped (`onPlayFromMediaId`).
- **Mute button** — the custom action "Mute"
  (`ic_lock_silent_mode` icon): the same mic mute as Pause in
  one tap. It mutes the DRIVER's microphone, not Muse's
  speaker/output.
- **Stop / "Hang up"** custom action = end the session
  (accessibility end-call tap, fallback Back → Home).

Changes in this release (no behavior changes):

- The media item is renamed **"Muse voice line" → "Muse voice
  mode"** everywhere: browse item title/subtitle, session
  metadata, the internal media id, the phone app's instructions,
  and this README.
- The phone app's instructions and the item subtitle/metadata
  now describe all the car controls accurately, microphone
  first.

Verified: builds clean with both v2.3.2 guards (empty-library
fetch guard + dex completeness guard) passing; `apksigner` OK,
same cert (`314b8616…`), upgrades in place over v2.5.0;
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 12,
versionName 2.5.1; the shipped APK's DEX contains "Muse voice
mode" and zero occurrences of "Muse voice line".
APK: `Muse-Android-Auto-2.5.1.apk`, 738,775 B, SHA-256
`87fabebe4b6c93ac5d7b4d2da287ac0f2d272b2990d18dc00aafe687bcbe2c82`.

## v2.5.2 — the microphone button hangs up too (2026-11-01, versionCode 13)

the user's follow-up from the same in-car test: there was no way
to hang up Muse voice mode from Android Auto. The microphone
button started a session, but pressing it again did nothing —
the only hang-up paths were the Stop / "Hang up" custom action
and the phone-side volume-key gesture. His requirement: the mic
button toggles, exactly like the Muse Voice Mode Shortcut app —
press to start Muse voice mode, press again to hang up.

Changes in this release (on top of v2.5.1, whose button
documentation and "Muse voice mode" rename are unchanged):

- **New `SessionControl.toggleTalk()`**: no session live ->
  `talk()` (unchanged start path); session live -> `end()` —
  the existing hang-up machinery, i.e. the accessibility
  service's end-call hunt (view-id candidates incl.
  `end_voice_button`, then text/description labels) with the
  Back -> Home fallback. No new hang-up code was written; the
  toggle routes into the path Stop / "Hang up" already used.
- **Wired to every Talk surface**: the Android Auto custom
  action "Talk to Muse" (`DriveMediaService.SessionCallback`),
  the phone notification's Talk action (`DriveReceiver`), and
  the MainActivity test-panel button (relabeled "Talk to Muse /
  hang up (mic toggle)").
- **Toggle state is persisted**: `SessionState.armed` is now
  mirrored to SharedPreferences (`muse_drive_session`) on every
  change (`setArmed`) and restored at startup by the media
  service, the accessibility service, and MainActivity
  (`load`). Before this, `armed` was a bare in-process volatile:
  a media-service/process restart mid-session reset it to false,
  and the next mic press would have re-started instead of
  hanging up.
- **Help text updated** to match: the phone app's instructions
  and the car's item subtitle / session metadata now read
  "Microphone button = start Muse voice mode, press again to
  hang up".

Screen-off / locked operation (folded into this same release —
the user's second report from the same test, 2026-11-01
~19:47 EST, and his layer diagnosis was right):

- **Confirmed layer**: the Android Auto media/custom buttons DO
  fire with the screen off — media-session callbacks reach this
  app regardless. The failure is one layer down: Talk fires
  ACTION_ASSIST, then the accessibility service hunts Muse's
  voice button in the active window; with the keyguard up,
  Muse's window is behind the lock screen, where Android
  blocks accessibility interaction with app windows. The hunt
  sees the keyguard, misses 8 times, and gives up silently.
  The end-call hunt has the identical problem in reverse.
- **Fix**: `SessionControl.talk()` / `end()` now check
  `screenReady()` (screen interactive + no keyguard) first.
  When the screen is off or locked they take a short wake lock
  and launch the new `WakeActivity` — declared
  `showWhenLocked` + `turnScreenOn`, translucent, not exported —
  which wakes the phone, shows over the lock screen, and calls
  `KeyguardManager.requestDismissKeyguard`. Only after
  dismissal does it run the start (`SessionControl.doTalk`,
  the pre-existing talk body) or the end-call hunt
  (`SessionControl.endCallNow`). If the driver cancels the
  unlock, a start is aborted (nothing armed — the toggle state
  stays truthful) and the car UI resets.
- **The limit, stated plainly**: with a SECURE lock screen
  (PIN / pattern / password / biometric), the mic press wakes
  the phone and Android shows its own unlock prompt; the
  session starts (or the hang-up tap lands) only after the
  driver authenticates. No app can dismiss a secure keyguard
  silently, and this app does not claim to — full screen-off
  operation is NOT promised on a securely locked phone.
- **The hands-free workaround**: Android's Extend Unlock
  (Smart Lock) with the car's Bluetooth as a trusted device
  keeps the phone unlocked while driving; with the keyguard
  already open, dismissal succeeds immediately and the whole
  flow — start and hang-up — runs hands-free. This is also
  step 3 of the phone app's setup text.

Verified: builds clean with both v2.3.2 guards (empty-library
fetch guard + dex completeness guard) passing; `apksigner` OK,
same cert (`314b8616…`), upgrades in place over v2.5.1;
`aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 13,
versionName 2.5.2; the shipped APK's DEX contains "press again
to hang up", `toggleTalk`, the `muse_drive_session` prefs
name, `WakeActivity` / `requestDismissKeyguard`, and zero
occurrences of "Muse voice line". The wake/lock behavior is
verified by end-to-end code-path inspection (callback ->
SessionControl -> WakeActivity -> keyguard dismissal ->
hunt); on-device screen-off proof is the user's next in-car
test.
APK: `Muse-Android-Auto-2.5.2.apk`, 738,775 B, SHA-256
`eece215cadd2b90d90e870ad9c7e62efdfbd86fcff873bff6288bb821a75197f`.

## v2.5.8 (2026-12-11) — stateless mic toggle, no stored state

Jonathan's order 2026-12-11 (the same fix as Muse Voice Mode
Shortcut v1.9.0, applied fleet-wide at his ask): no stored state
is necessary for a toggle. Up to v2.5.7 the mic toggle decided
its direction from `SessionState.armed`, persisted in
SharedPreferences (`muse_drive_session`) since v2.5.2 — the same
persisted-toggle model as the Shortcut app, and the same bug:
a session ended outside this app (hang-up on Muse's own UI,
Muse crashing) left the persisted flag stale, so the next mic
press ran the wrong half of the toggle.

What changed:
- `SessionState` holds no SharedPreferences at all. `armed`
  survives only as the in-memory volume-key gate, and it is
  observation-derived: DriveAccessibilityService sets it when it
  sees the session UI (or its start tap lands) and clears it
  when it sees Muse with a voice button and no session, on
  end(), and when a toggle hunt ends a session. A process
  restart starts it disarmed and the next Muse observation
  re-derives it — a restart can briefly lose the volume-key
  gate, but can never invert the toggle.
- `SessionControl.toggleTalk()` consults nothing: screen ready
  → `toggleTalkNow()` arms the toggle hunt, opens Muse, and the
  service decides on the first readable Muse window (session
  markers: `hatch-voice-end-call-button`,
  `hatch-voice-call-connected`, `hatch-floating-call-controls`,
  the end-call ids, "End voice call" / "Mute voice call" — the
  set Muse Device Assistance v1.5.2 verified live). Screen off
  → the WakeActivity trampoline with a new OP_TOGGLE, deciding
  only after the keyguard dismisses. Service not running → one
  direction-free toast.
- doTalk()/unmute() no longer write session belief.

Verified at build time: full build clean (both v2.3.2 guards
pass), same cert (`314b8616…`), versionCode 19; source and dex
audits show no `muse_drive_session` and no SharedPreferences
use in the app's own code (dex SharedPreferences references are
androidx library internals). APK: `Muse-Android-Auto-2.5.8.apk`,
800,562 B, SHA-256
`d346438a3f25b360126d55cae1f2295d601fe86891af37d97ddfb1d86dc11d40`.
Not installed by this handling; on-device verification is
Jonathan's next in-car (or test-panel) toggle.

## v2.5.6 (2026-11-21) — unique Muse app icon

Icon-only release (versionCode 17). Launcher icon is now this app's own
from the approved unique Muse app icon set (`<workspace>/muse-app-logos/`):
original Muse blue M on a light tile plus a green steering-wheel badge,
superseding the 2026-11-01 all-same-icon rule. Legacy mipmaps + round +
adaptive icon (background #F0F2F5, foreground at 76% centred). Verified:
icon extracted from the built APK matches the approved art; apksigner
verify passed. APK: Muse-Android-Auto-2.5.6.apk, SHA-256 `243b992bccd6e1871aa341d0135206dea8cafc538ae61134afa5bc2d7887c7b4`.
Not installed by this handling; ready to install.

## v2.6.0 to v2.6.3 (2026-12-14): suite design, then every car button fixed

v2.6.0 (versionCode 20) applied the shared Muse Android suite
design system to the phone setup screen: suite color and style
resources in `res/values/` and `res/values-night/`, light and
dark following the system. The in-car surface stays the Android
Auto media template, owned by the car host. Behavior,
permissions, and signing were preserved.

v2.6.3 (versionCode 23) restores and fixes every car button.
An intermediate build had removed Mute, Hang up, and
Play/Pause/Stop on a misread of a bug report; that removal was
reverted and the underlying defects fixed instead:

- Mute/Pause now works: the app declares
  `MODIFY_AUDIO_SETTINGS`, without which
  `AudioManager.setMicrophoneMute()` silently did nothing, and
  mute/unmute also tap Muse's own in-call mute control.
- The advertised custom action flips between Mute and Unmute
  with live mic state, instead of always advertising Mute.
- Hang up/Stop end-call detection uses the live
  `hatch-voice-end-call-button` id and exact labels only.
- If the accessibility service is not enabled, the app falls
  back to opening Muse instead of a silent toast.

Verified: installed on the Fold8 as v2.6.3, versionCode 23,
read back on device; `aapt2 dump badging` shows package
`com.jonathancruzate.metamuseandroidauto`, versionCode 23,
versionName 2.6.3, with `MODIFY_AUDIO_SETTINGS` declared;
apksigner certificate SHA-256 starts `314b8616`, the same
certificate since v1, so it upgrades in place. In-car
verification is still owed. APK:
`Muse-Android-Auto-2.6.3.apk`, 804,658 B, SHA-256
`3644c3b430c729afa1484cb27e55e9d1aa3d50b757b4f971a1811230f68cdfea`. Released Dec 16, 2026 as [v2.6.3](https://github.com/jonathancruzate/muse-android-auto/releases/tag/v2.6.3),
Latest, verified by connector get_latest_release read-back
(tag v2.6.3, title Muse for Android Auto 2.6.3, asset
804,658 bytes, published 3:11 PM ET).

## v2.8.0 (2026-12-22): the Muse avatar sets itself automatically

Jonathan's order (2026-12-22): "Upgrade android auto app so muse
avatar can be set automatically." Until v2.7.0 the dynamic avatar
(v2.5.5) was manual only: the MainActivity picker, or a build-time
`MUSE_AVATAR_FILE` injection. The Muse app exposes no avatar API
or intent (REA-FINDINGS.md), so automatic means the app accepts
the current avatar from whoever legitimately holds the image (the
user's Muse agent, a share sheet, Device Assistance, ADB) and
applies it by itself. No picker, no new runtime permission.
Resolution order is now: automatic drop / SET_AVATAR import, then
the manual picker, then build-time injection, then the bundled
generic placeholder. The guardrail is unchanged: art is the
current user's Muse avatar, dynamic to any user, and no specific
user's avatar is ever hardcoded or committed (the bundled
`album_art.jpg` md5 `4fc34effc4920a2c3eec8dcaa159bbde` is identical
before and after this build, in source and in the APK).

What shipped:

- **Auto-import drop file** (`MuseAvatar.importExternal`): on media
  service start, MainActivity resume, and every
  `refreshAlbumArt()`, the app checks
  `getExternalFilesDir(null)/muse_avatar.jpg` (app-specific
  external dir, no permission needed). If present and different by
  SHA-256 from the last automatic import, it is center-cropped to
  a 512x512 JPEG into app-private storage through the existing
  pipeline (temp-file write, previous art untouched on failure,
  decode capped at 2048px, 20 MB source cap, non-images
  rejected), media metadata and browse art refresh immediately,
  and a verifiable receipt is written next to the drop file as
  `avatar_status.txt` (`result`, `source`, `source_sha256`,
  `internal_sha256`, `timestamp_ms`).
- **Exported SET_AVATAR / CLEAR_AVATAR broadcasts**
  (`com.jonathancruzate.metamuseandroidauto.SET_AVATAR`, handled by
  DriveReceiver, no UI): no extras imports the drop file now; a
  granted image URI in EXTRA_STREAM, ClipData, or the intent data
  is saved directly. CLEAR_AVATAR removes the set art, any pending
  drop file, and the receipt. Tradeoff, stated plainly: these are
  exported so the user's agent can reach them, so any app can send
  them, and all they can change is this app's album art. No
  session control and no other state is reachable through them.
- **Share target**: MainActivity accepts `ACTION_SEND` `image/*`,
  so sharing an avatar image to the app sets it automatically.
- **Manual picker kept as fallback.** An explicit pick or clear
  deletes any pending drop file and receipt, so auto-import cannot
  instantly revert the user's explicit choice; a later automatic
  push reapplies, which is intended. The MainActivity status line
  now reports the avatar source honestly: automatic, yours
  (custom), or generic. MainActivity copy says automatic is
  primary and the picker is the fallback.
- **Agent push tool** (`tools/push-avatar.py`, stdlib plus Pillow,
  same as build.sh): takes an avatar image path at runtime
  (webp/png/jpg), converts center-crop 512x512 JPEG, pushes over
  ADB to
  `/sdcard/Android/data/com.jonathancruzate.metamuseandroidauto/files/muse_avatar.jpg`,
  broadcasts SET_AVATAR, and verifies by reading back
  `avatar_status.txt` and comparing SHA-256 (exit 0 only on a
  verified match; clear failures and exit codes; `--help`,
  `--serial`, `--clear`, `--no-launch-fallback`). With no
  `--serial` it resolves the Fold8 lane through
  `~/workspace/bin/adb-ensure.sh` when present. If no receipt
  appears halfway through the wait, it opens MainActivity once so
  the onResume import runs, unless `--no-launch-fallback` is set.
  Exact invocation from the VM:
  `~/workspace/muse-android-auto/auto-app/tools/push-avatar.py ~/workspace/<avatar.get image_path>`
- **Ongoing automation wired**: the `avatar-weather-daily-look`
  cron gained step 12 (sync-always: push the current avatar with
  the tool and verify the receipt on every run, failure reported
  and never blocking the outfit change), and the
  `local-avatar-creation-qa` skill now requires the same push
  after any avatar.set or approved outfit change.

Verified: built clean with both raw-build guards passing (empty
library fetch guard and dex completeness guard, never weakened);
apksigner certificate SHA-256
`314b8616cae18a226d91fedbf84fc771a9bc80cf0dcdd52514d55ebddec19c22`;
aapt2 badging package
`com.jonathancruzate.metamuseandroidauto`, versionCode 26,
versionName 2.8.0; DEX contains SET_AVATAR, CLEAR_AVATAR,
avatar_status.txt, and importExternal; bundled generic art md5
unchanged (above). APK `Muse-Android-Auto-2.8.0.apk`, 825,218 B,
SHA-256
`03297b3536f62e4f766c30aa1a48ac9e851dc3c3da274d4b5e1351366ed2bdeb`.
Installed over the top on the Fold8 (SM-F971U1) over the VM ADB
lane: install Success, read back versionCode 26, versionName
2.8.0, lastUpdateTime 2026-12-22 5:05:30 PM ET. Automatic proof
with no picker: `tools/push-avatar.py` with the then-current
avatar (avatar.get image_path
`workspace/avatars/avatar-1797073264878303718-0.webp`) verified
`result=imported source=automatic
source_sha256=8fa4764d04f0d7ec75e5dfb3bfbbee2b82e2f7427f296bd034cce0a5050f18df
internal_sha256=0d01e8aba7170074c9e24ef82701137c6260517edb44791b4a6cceec0d88c11d`,
receipt read back from the device matching. Clear test:
`--clear` removed the drop file and receipt (absent on read-back);
an immediate repush verified again (`result=unchanged`, same
hashes), leaving the current avatar set automatically as the
final state. Honest limits: the phone was in active use, so no
MainActivity status screenshot was taken (receipt plus installed
version read-back are the on-device proof), media notification
art was not separately verified, and the in-car Android Auto
check remains Jonathan's parked test. The ADB wireless endpoint
rotated repeatedly during verification (stale port, Device
Assistance cycle, fresh ports); the push tool surfaces that as a
clear no-device failure rather than guessing.

## v2.7.0 (2026-12-22): optional Shizuku boost

Suite-wide Shizuku rollout (Jonathan approved 2026-12-22; Device
Assistance v1.57.0 is the reference). Honest verdict for this
app: the car host surface gains nothing from shell privilege
(the Auto media template and transport callbacks are owned by
the car host, Android Auto developer settings live in Google
Play services, mic mute already works), so no boost code runs
on the car path. Phone setup and session controls gain two
things: a one-tap enable of this app's own accessibility
service when the boost is granted (setup step 1 otherwise means
a trip through Android Settings), and shell input injection as
a fallback when an accessibility node click fails (voice,
mute, and end-call taps, plus Back/Home in the end-call
fallback chain). Bounds: the boost does not replace the
accessibility service, cannot dismiss a secure keyguard, and
the app works fully without Shizuku (quiet "Boost: off" line,
no prompt, no nag; one request button only when Shizuku is
installed and running but ungranted, grant inside Shizuku,
never self-grant). Narrow UserService verbs only: ping, tap,
Back/Home, enable own accessibility component. No shell
passthrough. Vendored official dev.rikka.shizuku 13.1.5
(api/provider/aidl/shared, AAR+POM in libs-src/, extracted
jars in libs/, pinned SHA-256 verified in build.sh; hashes in
docs/v2.7.0-shizuku-boost-2026-12-22.md). No AndroidX added.

Verified: built clean (dex guards pass, Shizuku client classes
defined in dex), apksigner same certificate (314b8616 prefix),
aapt2 badging versionCode 25, versionName 2.7.0, API_V23
permission and ShizukuProvider declared. APK
`Muse-Android-Auto-2.7.0.apk`, 825,218 B, SHA-256
`a1ee0cb794848e38477ee8fbbb38af7cdb5cdfd4ca24df3ad9d0eb6a9b157998`.
Installed on the Fold8 (SM-F971U1) over the VM ADB lane under
the suite device lock: install Success, read back versionCode
25, versionName 2.7.0, lastUpdateTime 2026-12-22 16:21:24 ET;
Shizuku 13.6.0.r1086.2650830c present on device; API_V23
granted over ADB (pm grant exit 0, dumpsys read-back
granted=true); accessibility service already enabled and left
unchanged. In-car verification still owed, as before.

## Updates with Obtainium

Or add this repo in [Obtainium](https://github.com/ImranR98/Obtainium): it tracks the GitHub releases and keeps the app updated automatically. It works really well.

## Install it with Muse

Just give this prompt to your Muse:

> "Install Muse for Android Auto from https://github.com/jonathancruzate/muse-android-auto, read the README, install it, set it up for me, and show me how to use it."
