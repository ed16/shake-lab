# Shake Lab 1.4.2 / code 8

Family-pilot update prepared to test delivery through Obtainium. The only application change from 1.4.1 is the version increase; gameplay, permissions, SDK levels, package and signing identity stay the same.

| Item | Expected value |
|---|---|
| Package | `com.shakelab.family.ed16` |
| Launcher | `com.shakelab.app.MainActivity` |
| Version / code | `1.4.2` / `8` |
| Previous published family code | `7` (1.4.1) |
| Minimum / target API | `26` / `36` |
| Certificate SHA-256 | `1f59737205b83bd7706771260f71474c6d68eb1366afd44750076c768b11e059` |
| Distribution | Same public repository, family-pilot prerelease |

## Review and verification

Review the version-only application diff against 1.4.1. Require debug/release unit tests and lint, packaged-manifest policy, APK alignment, tooling regressions, main CI, and API 35/36 gameplay smoke on the exact release commit. Keep the candidate's source hashes, reports and workflow artifacts in the local release record.

The first API 35 CI attempt exposed a cold-start UI Automator readiness failure before the first gameplay assertion. The test tooling now wakes/unlocks the disposable device and retries only a bounded number of fresh UI-tree reads, deleting old dumps so a stale screen cannot pass. Persistent empty or invalid trees still fail. This changes test infrastructure only; the already signed APK is retained and its Android build-input hashes must still match the release revision.

A follow-up failure screenshot showed Android's delayed first-use fullscreen tip covering the game. Disposable-emulator setup now acknowledges that system tip using the same secure-setting fixture as [Android CTS](https://android.googlesource.com/platform/cts/+/master/tests/app/AndroidTest.xml), and startup handling waits for the preparation screen while dismissing a tip if one still appears. The gameplay assertions are unchanged; runner evidence records the fixture. The original signed APK is not rebuilt or replaced.

Prepare the unsigned APK from a clean checkout of that reviewed commit, sign that same file locally with the existing family key, and verify its certificate, payload and version increase against code 7. Check the signed APK and candidate-record hashes before creating public release assets. Never generate a replacement key, rebuild during signing, or replace a published version's assets.

This document records the intended release; it does not assert that pending checks or publication have completed. The release page and local verification record provide actual outcomes.

## Phone update

Keep the current installation. In Obtainium, track `https://github.com/ed16/shake-lab`, include prereleases, and keep the registered certificate pinned. Approve this update manually if Obtainium has not yet become the installer. After installation, check version 1.4.2, offline gameplay, tilt, Back and pause/resume; record that data was not cleared. A manual update is not evidence of automatic delivery. A later higher-code release can test background installation after installer adoption.
