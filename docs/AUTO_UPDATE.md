# Automatic updates for Shake Lab

**Current choice, 1 January 2027 · Free limited distribution with public GitHub releases, Obtainium bootstrap and an opt-in family updater under test.** Follow the [family distribution guide](LIMITED_DISTRIBUTION.md). Android Developer Console shows `com.shakelab.family.ed16` as **Registered**, with **1 key** listed. **My Pixel 9** is **Authorized**, added 1 January 2027 (1 of 50 devices). The release application ID and APK checks now use the registered family package, while debug keeps its existing ID. A local unsigned candidate passed unit tests, lint and manifest checks. The user completed registered-key signing and the APK certificate/hash were verified; the user confirmed phone installation after Telegram delivery. The user confirmed the physical gameplay checks work. [Obtainium setup](OBTAINIUM.md), a no-clear upgrade test and observed background delivery remain pending. Published family prerelease is now 1.4.4 / code 10 targeting API 36; see [its verification record](RELEASE_1.4.4.md). Physical delivery of baseline 1.4.3 through Obtainium was verified before the owner removed Obtainium; actual self-update remains pending. New gameplay verification targets only Android 17 / API 37. The [published update record](RELEASE_1.4.2.md) confirms all 45 gameplay checks on both APIs and a signed no-clear 7 → 8 emulator upgrade; physical Obtainium delivery is not yet demonstrated. Registration alone does not provide automatic delivery. The earlier [Play pilot](PLAY_PILOT.md) remains an alternative; automatic updates remain an unmet goal.

**Parent story.** I want the phone to receive approved new versions without connecting a cable or downloading every build myself. My child can open the game offline, make a drink and finish playing without an update prompt.

## Background updates from Shake Lab

The family APK includes an opt-in updater for Android 14 and later. Long-press the glass category on the preparation screen, unlock with the device credential, and enable background updates. Android may ask you to allow installation from Shake Lab in system settings. The game works offline while updates are disabled or the network is unavailable.

Android schedules roughly one check a day on an unmetered network. The updater considers published family releases, including prereleases with a `vX.Y.Z` tag and an uploaded `shake-lab-X.Y.Z-family.apk` asset. It checks the asset's GitHub SHA-256, the installed package name, the increasing Android version code and the registered family signing certificate before staging the APK. Android waits until the game is out of the foreground and the user is not interacting with it. If Android still requests confirmation, Shake Lab leaves that version for manual installation and shows the status in the adult settings.

For a device test, use two signed builds with different version codes and the same family package and certificate. Install the first build through Obtainium, enable the updater in Shake Lab, then pause Obtainium updates for Shake Lab on that phone so there is only one installer in the test. Publish the higher-code APK using the usual family release process. The scheduled job can be triggered for testing with `adb shell cmd jobscheduler run -f com.shakelab.family.ed16 7432`. Leave the game foregrounded during one test, then background it and verify that the version code increases without an install prompt, app data remains present, and the game still works offline. Record the installer and resulting version code with `adb shell dumpsys package com.shakelab.family.ed16`. A successful build or an Obtainium update does not establish that the in-app installer worked.


### Unverified bootstrap limitation

The supplied patch uses `commitSessionAfterInstallConstraintsAreMet`, which combines the install-constraint wait API with a session commit. Android's [constraint-wait API](https://developer.android.com/reference/android/content/pm/PackageInstaller#waitForInstallConstraints(java.util.List,android.content.pm.PackageInstaller.InstallConstraints,android.content.IntentSender,long)) documents an installer-of-record restriction. Immediately after Obtainium installs 1.4.3, Obtainium is the installer, not Shake Lab. The self-update exception documented for [user-action requirements](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)) does not itself establish permission to use the constraint-wait API. This is a potential blocker for the supplied bootstrap scenario; the candidate must not be described as proven unattended delivery. No fallback that bypasses the foreground constraints was added.

The game currently constructs a new `ShakeState` when its process starts. Retaining app storage across an APK upgrade is separate from retaining the in-memory drink; the latter is not implemented by this patch. See [the 1.4.3 verification record](RELEASE_1.4.3.md).

## Choose one delivery path

| Installation | What happens when a newer version is available | Cost and limits |
|---|---|---|
| Alternative · Google Play | Play can install the eligible release automatically according to the adult's [auto-update preferences](https://support.google.com/googleplay/answer/113412?hl=en). | Requires Play distribution and an eligible account and device. Play controls timing. The game needs no update SDK or network permission for this mode. |
| **Selected** · Limited distribution, GitHub Releases + Obtainium | Obtainium checks the public release source; eligible updates can install in the background after installer setup. First adoption from Telegram may need manual confirmation. | Free distribution to authorized devices. Obtainium performs its own network checks; the family candidate also has a separately enabled in-app updater. See [setup and delivery test](OBTAINIUM.md). |
| Local debug APK | No checks, prompts or release credentials. | Keep the current developer workflow. |

### Alternative: first delivery through Play

1. Prepare an Android App Bundle with a stable package ID and Play App Signing. Compile and target SDK are now 36 under the [current Play target API policy](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en). Recheck the requirement before publishing. SDK setup and CI use platform 36; minimum SDK stays 26. Verify Back, fullscreen insets and tilt on [Android 16](https://developer.android.com/about/versions/16/behavior-changes-16). Review [Families policies](https://support.google.com/googleplay/android-developer/answer/9893335?hl=en) and any applicable disclosures before wider rollout.
2. Pilot on an [internal test track](https://support.google.com/googleplay/android-developer/answer/9845334?hl=en). An adult opts in, migrates any old debug install once and installs the baseline from Play. Document where to enable auto-update on the game's Play Store page. No public launch is required for this pilot.
3. Offer the next tested build to the same track with a strictly higher integer `versionCode`. Use `versionName` for display only. [Play eligibility](https://developer.android.com/google/play/app-updates) determines which account and device receive it. A Git push or successful debug build never offers an update.
4. Leave gameplay unchanged. If Play is unavailable, delayed or auto-update is disabled, launch normally. The adult can update from Play later. Keep the Play build on [Play's update mechanism](https://support.google.com/googleplay/android-developer/answer/16559646?hl=en).

### Future option: in-app availability notice

Add this only if adults need to know about a release from inside the app. It requires a new parent area. For Play use the [flexible update flow for Java](https://developer.android.com/guide/playcore/in-app-updates/kotlin-java) in the Play build only. Review the dependency and merged manifest before changing the current no-runtime-libraries claim.

- **Entry.** A small lock on the empty preparation screen opens an adult check. Require device authentication before showing update actions or opening an external download page. Close the parent area on backgrounding. Keep it closed on cancellation or unsupported devices. No release notes, external links, badges or update dialogs on the child's play surface.
- **Check.** After the first frame, query asynchronously at most once per 24 hours on foreground entry. Allow an adult to retry manually. A failed check ends quietly. Save only local timing and deferred-version information. No background polling, child identifiers, sensor readings, recipes or analytics.
- **Offer.** For a newer eligible code with flexible updates allowed, show “Доступна новая версия” with “Обновить” and “Позже” in the parent area. “Позже” suppresses the automatic notice for that code for seven days. The manual check remains available. Use a fresh availability result for each launch of the Play flow.
- **Complete.** After adult consent, Play downloads in the background. Reconcile any pending download on resume regardless of the check interval. Unregister listeners when leaving the lifecycle. If downloaded, show “Перезапустить и обновить” only after the adult returns. Call `completeUpdate()` only on confirmation at a safe point. Cancel, low storage and errors leave the current build playable.
- **Safe point.** Require the resumed [activity](../app/src/main/java/com/shakelab/app/MainActivity.java#L343-L376), [`CREATE`](../app/src/main/java/com/shakelab/app/ShakeState.java#L10) with no ingredients, no pending pour and no mix request. Recheck before any app-initiated installation or restart. `EMPTY` still offers a refill. A process restart begins a new game, so never schedule a restart from the frame loop or a download callback.

### Future option: notices for direct APK delivery

The selected family delivery starts with manual updates as described in [LIMITED_DISTRIBUTION.md](LIMITED_DISTRIBUTION.md). The 1.4.3 prerelease above implements a different opt-in design. The following notice-only variant remains design work. Keep the offline build available. For an opt-in connected variant, reuse the parent area and check interval above. Fetch only bounded, signed metadata over HTTPS from a fixed, approved host. Validate the signature using a bundled public key, package, channel, expiry, minimum SDK and higher version code before showing a notice. Fail closed on invalid responses, redirects to other hosts or timeouts. Review the host's data retention and document network access.

Open a fixed, trusted download page only after adult confirmation. Publish the verified, release-signed APK before announcing it. Android handles [source approval and installation](https://developer.android.com/distribute/marketing-tools/alternative-distribution). Keep `REQUEST_INSTALL_PACKAGES` out of the game. Never put a GitHub token in the APK or use ephemeral CI artifacts as a feed. If no approved host exists, retain manual distribution.

## Acceptance tests

| Scenario | Expected result |
|---|---|
| Selected family APK baseline N → N+1 | Registered family package and certificate, higher code, adult-confirmed installation without uninstall/data clear, and offline gameplay verified. This demonstrates manual updating only. |
| Alternative Play baseline N, eligible N+1, auto-update enabled | Observe an actual automatic upgrade on an enrolled Play device. Record the before/after codes, signer and track. Verify the app opens offline. A manual installation alone does not demonstrate auto-update. |
| Offline, Play missing, update disabled, same or older code, or outside rollout | No app-initiated installation or blocked startup. An installed game remains usable. |
| Playing, queued pour, mixing, drinking, refill or background | No app-triggered prompt, outbound navigation, forced restart or reset. Pause and resume still work. |
| Optional notice, cancellation, deferral, interrupted download or process recreation | Check interval and deferral work, no duplicate prompt, pending download is recovered, adult can retry. |
| Direct feed disabled, stale, malformed, incompatible or incorrectly signed | No request when disabled. No offer or download on invalid input. A wrong-signer APK cannot replace the installed release. |
| Bad rollout | Halt promotion, retain the installed version and issue a corrected release with a higher code. |

Keep the existing gameplay smoke suite separate because it clears app data. Use a Play-enabled device for [in-app update testing](https://developer.android.com/guide/playcore/in-app-updates/test). The default emulator image in [emulator.sh](../scripts/emulator.sh#L10) is for offline gameplay checks.
