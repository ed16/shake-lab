# Automatic updates for Shake Lab

Family APKs are delivered through GitHub Releases. An adult can use [Obtainium](OBTAINIUM.md) or test the family APK’s opt-in updater. The [1.4.4 release record](RELEASE_1.4.4.md) documents the verified Obtainium installation of 1.4.3 and the pending on-device self-update test.

## Background updates from Shake Lab

The family APK includes an opt-in updater for Android 14 and later. Long-press the glass category on the preparation screen, unlock with the device credential, and enable background updates. Android may ask you to allow installation from Shake Lab in system settings. The game works offline while updates are disabled or the network is unavailable.

Android schedules roughly one check a day on an unmetered network. The updater considers published family releases, including prereleases with a `vX.Y.Z` tag and an uploaded `shake-lab-X.Y.Z-family.apk` asset. It checks the asset's GitHub SHA-256, the installed package name, the increasing Android version code and the registered family signing certificate before staging the APK. Android waits until the game is out of the foreground and the user is not interacting with it. If Android still requests confirmation, Shake Lab leaves that version for manual installation and shows the status in the adult settings.

For a device test, use two signed builds with different version codes and the same family package and certificate. Install the first build through Obtainium, enable the updater in Shake Lab, then pause Obtainium updates for Shake Lab on that phone so there is only one installer in the test. Publish the higher-code APK using the usual family release process. The scheduled job can be triggered for testing with `adb shell cmd jobscheduler run -f com.shakelab.family.ed16 7432`. Leave the game foregrounded during one test, then background it and verify that the version code increases without an install prompt, app data remains present, and the game still works offline. Record the installer and resulting version code with `adb shell dumpsys package com.shakelab.family.ed16`. Record whether Shake Lab completed the installation.

### Unverified bootstrap limitation

The updater calls `commitSessionAfterInstallConstraintsAreMet`. Android documents an installer-of-record restriction for its constraint-wait API. After an Obtainium installation, that restriction may prevent Shake Lab from committing its first self-update. The physical trial is pending. [Android’s constraint-wait API](https://developer.android.com/reference/android/content/pm/PackageInstaller#waitForInstallConstraints(java.util.List,android.content.pm.PackageInstaller.InstallConstraints,android.content.IntentSender,long))

Each process start creates a fresh drink. Use a persistent app-data marker for the storage check. [1.4.3 verification record](RELEASE_1.4.3.md)

## Acceptance tests

- Confirm the updater stays idle when disabled and the game opens offline.
- Confirm it rejects an older or equal version, a wrong package or certificate, and a mismatched asset hash.
- Confirm gameplay continues without an update prompt while the app is foregrounded.
- Observe an unattended upgrade on the authorized phone. Record the installer, version code and retained app data, then verify offline gameplay.

For the deferred Google Play alternative, see the [Play pilot](PLAY_PILOT.md).
