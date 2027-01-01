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

The completed verification and publication record is below. Physical-phone installation through Obtainium and actual unattended delivery are separate observations.

## Phone update

Keep the current installation. In Obtainium, track `https://github.com/ed16/shake-lab`, include prereleases, and keep the registered certificate pinned. Approve this update manually if Obtainium has not yet become the installer. After installation, check version 1.4.2, offline gameplay, tilt, Back and pause/resume; record that data was not cleared. A manual update is not evidence of automatic delivery. A later higher-code release can test background installation after installer adoption.

## Verified publication on 1 January 2027

Published [1.4.2 family-pilot prerelease](https://github.com/ed16/shake-lab/releases/tag/v1.4.2), with one APK, `SHA256SUMS` and sanitized `release.json`. The APK was downloaded anonymously after publication and matched the original signed file, checksum and metadata.

| Check | Result |
|---|---|
| Release/tag source revision | `e180b4ffaac0edf33857b5e2f42ddd4a94f68dec` |
| Clean APK build/signing revision | `58ae7f903727da3816d90b447cc999f2f3985c7e` |
| Changes after signing | Test tooling and release documentation only; all 34 Android build-input hashes unchanged |
| Debug and release unit tests | 40 each, no failures or skipped tests |
| Debug and release lint | Zero issues |
| Tooling regressions / actionlint | 21 passed / passed |
| Packaged manifest, alignment, signature and payload | Passed; registered certificate, code 8 > 7, exact unsigned payload retained |
| [Main CI](https://github.com/ed16/shake-lab/actions/runs/53068309186) | Passed for release revision |
| [API 35/36 gameplay matrix](https://github.com/ed16/shake-lab/actions/runs/53068334116) | 45 checks per API, matching clean release commit; 463.82 s / 477.91 s |
| Additional local API 35 gameplay | All 45 checks passed on a disposable clone |
| Signed no-clear upgrade | Exact signed 1.4.1/code 7 → 1.4.2/code 8 on disposable API 35 emulator; UID, first-install time and app-storage marker preserved; updated app launched |
| Public download | Anonymous APK download, checksum and metadata verified |
| Physical Pixel 9 / Obtainium code-8 update | Pending user observation |
| Automatic background update | Not yet demonstrated; first Obtainium adoption may need manual approval |

Signed and published APK SHA-256:

```text
423269feceefb61d8665b8ea59bd3c1afe0b23765f58ccb462ca21b4e91aae42
```

The exact file signed by the user was published; no rebuild or re-sign replaced it. Local records are under ignored `.tooling/family-1.4.2-8-verified/`, `.tooling/public-release-1.4.2/`, `.tooling/ci-1.4.2-final/` and `.tooling/family-upgrade-1.4.2-verified/`. No keystore, password, device identifier, build log or local candidate receipt was attached to the public release.
