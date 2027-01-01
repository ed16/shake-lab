# Family self-update test 1.4.4 / code 10

Published [family-pilot prerelease v1.4.4](https://github.com/ed16/shake-lab/releases/tag/v1.4.4), after the owner signed the candidate and confirmed proceeding. Actual device self-update remains a separate test. Prepared after the owner installed the 1.4.3 baseline through Obtainium and requested an in-app update test on Pixel 9 / Android 17 / API 37.

## Build and identity

The only application change from 1.4.3 is `versionName` 1.4.4 and `versionCode` 10. Package remains `com.shakelab.family.ed16`; the registered family key is required. The opt-in updater implementation is unchanged, including the potential installer-of-record restriction described in [the updater design](AUTO_UPDATE.md#unverified-bootstrap-limitation).

The local candidate at `.tooling/family-1.4.4-10-verified/` passed debug/release unit tests (40 per variant), zero-issue lint, APK assembly, packaged manifest and alignment checks. Source hashes and evidence are retained in `candidate.json`. The unsigned candidate is not an installable release. Owner signing is requested through:

```bash
bash scripts/sign-family-apk.sh .tooling/family-1.4.4-10-verified --previous-code 9
```

No signing password is collected by the assistant. Registered-key signing, final CI and release publication were independently checked; the results are recorded below.

## Physical baseline observed

Read-only inspection confirmed 1.4.3 / code 9 on the connected Pixel 9, installed and initiated by `dev.imranr.obtainium.fdroid`, with the registered signer. First-install time remains `2027-01-01 01:44:37`, matching the original 1.4.1 baseline. This demonstrates retained package identity/first-install time after Obtainium delivery, not preservation of every private app file or the in-memory drink.

At initial updater inspection no job 7432 existed and installation-source permission was not yet enabled. The owner was asked to enable background updates via device authentication and allow installation from Shake Lab, and to pause Obtainium updates for the game to distinguish installers.

## Pending actual update test

After signing and explicit publication approval, publish the verified APK as `shake-lab-1.4.4-family.apk` with tag `v1.4.4`, then trigger job 7432 while the game is foregrounded. Record whether Android defers installation. Background the game, observe the result and independently inspect code, signer, installer, first-install time and retained updater preferences. Keep job logs and record prompts/errors as observed; do not treat a manual install or an Obtainium update as self-update success.

Do not clear data, uninstall, change installer attribution with ADB or install 1.4.4 through ADB on the family phone. A forced job tests the updater path, not natural daily scheduling. In-memory drink restoration is not implemented. Full API 37 gameplay is separate from the real installer handoff test.

## Setup changes and first API 37 attempt

The owner enabled the updater through device authentication and granted `REQUEST_INSTALL_PACKAGES`; ADB confirmed `allow` and job 7432. A forced baseline job was accepted. No newer APK was available then.

The owner subsequently removed Obtainium, confirmed in chat. The installed Shake Lab remained 1.4.3/code 9, but Android cleared `installerPackageName` to `null`. The self-update test therefore describes a baseline delivered by Obtainium followed by removal of Obtainium. It will not prove the same installer handoff with Obtainium still installed. No ADB install or installer-attribution override was used.

The first 1.4.4 API 37 gameplay run failed at the initial carousel drag on a cold emulator: the game showed its initial empty screen and the carousel did not move. The runner now retries this first drag at most three times, recording the attempt count. Any accidental ingredient immediately fails; failure to scroll after three attempts also fails. All 45 gameplay assertions remain required. This is test tooling only; the signed Android payload is unchanged.

## Verified publication and device-test status

| Check | Result |
|---|---|
| Release/tag source | `7d944bf5d8da647fa99af601a58d5e838363807a` |
| Signed-candidate provenance | All 40 Android build-input hashes match release source; the owner's exact signed APK was retained |
| [Main CI](https://github.com/ed16/shake-lab/actions/runs/53169146027) | Passed, including release APK/AAB checks |
| [Single API 37 gameplay run](https://github.com/ed16/shake-lab/actions/runs/53169160747) | Passed all 45 checks from clean exact release commit |
| Gameplay duration / first drag | 441.2 s / 2 attempts |
| Timing evidence | 464 ADB calls, 378.41 s cumulative ADB time, 117 UI hierarchy reads |
| Local unit tests / lint | 40 per variant; zero issues |
| Python tooling tests | 23 passed |
| Signed APK SHA-256 | `5c281a65267a9dc615da265e2aa3ca412d7d534d7a165ea85abc9854b62652af` |
| Public assets | Exactly one family APK, `SHA256SUMS`, sanitized `release.json`; anonymous download matched all local files |
| Physical self-update after publication | Not started: Pixel was no longer connected to ADB when the first post-publication job launch was attempted |

Before publication, the physical baseline was 1.4.3/code 9, app ID 10296, first install `2027-01-01 01:44:37`, private CE data directory inode 1350921, installation permission `allow`, job state `waiting`, installer `null` after owner removal of Obtainium. These are comparison points, not proof of an upgrade or preservation of individual private files. Local records are under `.tooling/pixel9-self-update-1.4.3-to-1.4.4/`.

The disconnected ADB commands could not launch the app or force a job. No APK was installed by ADB, and no data was cleared. The updater's natural roughly daily schedule was not observed. Reconnect and unlock the phone to complete the foreground/background and before/after checks. The potential installer-of-record blocker remains unconfirmed on this physical device.
