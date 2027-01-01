# Family candidate 1.4.3 / code 9

1 January 2027. The owner explicitly authorized commit, push and publication of this family-pilot prerelease on 1 January 2027. The completed publication verification is recorded below. The owner initially deferred the physical test, then connected Pixel 9 over USB; the device preflight below is complete, while the actual upgrade test remains pending. The 1.4.4 device-update test remains pending; publication approval is not proof of self-updating.

## Changes and patch application

Applied `shake-lab-in-app-updates.patch`. Its `AUTO_UPDATE.md` hunk was based on older text and was merged manually, preserving the published 1.4.2 record and avoiding the patch's unverified statement that Obtainium was already working on the phone.

The initial build exposed a debug lint failure: shared updater sources referenced a persisted job without debug manifest permissions. Updater sources and strings now live in `src/release`; `src/debug` has an inert settings implementation. Debug keeps its package and permission profile. The release service's existing API-34 guard is documented; a narrow `UseRequiresApi` lint suppression avoids adding an annotation dependency.

## Actually checked locally

- Gradle debug/release unit tests, lint and APK assembly passed with strict dependency verification.
- Both lint reports contain zero issues.
- All 22 Python tooling tests passed, including family updater manifest checks.
- Packaged family identity: `com.shakelab.family.ed16`, 1.4.3 / code 9, min API 26, target API 36.
- The verified candidate preparation validates the release manifest, APK alignment and passing test/lint reports, and retains hashes and the exact source snapshot. It does not sign, install or publish.
- The initial ADB inventory contained no devices. A later authorized USB connection enabled the device preflight below. No new Pixel installation, Obtainium delivery, update or data-retention result was observed.

## Candidate and registered-key signing

Candidate directory: `.tooling/family-1.4.3-9-verified/`. The unsigned install payload is `family-unsigned.apk`; `candidate.json` records its hash and the retained build/test/lint evidence. Inspect those records before signing. It is not an installable signed release.

Use the existing signing wrapper in your own Terminal so the password goes directly to `apksigner`:

```bash
bash scripts/sign-family-apk.sh .tooling/family-1.4.3-9-verified --previous-code 8
```

The wrapper uses the existing registered key, pins certificate SHA-256 `1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59`, verifies the payload and writes `family-signed.apk` and `signed.json`. Signing is not release approval. No replacement key was generated.

## Outstanding acceptance test and risks

The patch's install-constraint API has an installer-of-record restriction documented by Android. After Obtainium installs the baseline, the installer is Obtainium. This is a potential blocker for Shake Lab's first self-update through that API, even though the session's user-action rules have a self-update exception. See [API details](AUTO_UPDATE.md#unverified-bootstrap-limitation). This has not been tested or resolved on a device. No less restrictive fallback was added.

The updater is off by default. An adult must long-press the glass category, authenticate, enable it, and grant installation-source permission before any unattended test. This initial setup is distinct from an unattended subsequent upgrade.

1. Sign and independently verify both the 1.4.3 / code 9 baseline and a later 1.4.4 / code 10 APK using the same registered package/key. No 1.4.4 release candidate was created in this task.
2. Owner approval has been given for publishing 1.4.3; obtain approval for the separate 1.4.4 test release before publishing it. A real GitHub Releases download test cannot precede availability of the approved signed assets.
3. Deliver 1.4.3 through Obtainium without uninstalling or clearing data. Record Android version, signer, version code, first-install time, installer and update owner from the actual phone.
4. Enable Shake Lab updates with adult authentication. Pause Obtainium's updates for this app to distinguish delivery mechanisms. Retain the game's data; do not run the debug smoke installer or clear-data tools against the family package.
5. After approved 1.4.4 publication, exercise foreground deferral and background update. A forced job (`adb shell cmd jobscheduler run -f com.shakelab.family.ed16 7432`) tests the job path, not natural daily scheduling. Record both separately. Capture update logs and verify whether Android requests confirmation.
6. Independently inspect resulting code/signature/installer, retained preferences and offline gameplay. Confirm no uninstall/data clear occurred. A version change by Obtainium is not proof of Shake Lab self-updating.

App storage preservation and preservation of the current drink are different requirements. `MainActivity` creates a new in-memory `ShakeState`; no persistent drink restore is implemented. An APK update restarts the process, so this patch does not promise continuity of the current drink. Error/offline/permission-revocation/cancellation and real daily scheduling also remain device tests. Release promotion requires exact-commit API 35/36 gameplay smoke and a separate no-clear signed APK upgrade rehearsal; retain their results before publication.

## USB device preflight after signing

Pixel 9 is connected and authorized over USB. Read-only inspection reports Android 17 / API 37 and the family package at **1.4.1 / code 7**, target API 36. Its signer matches the registered SHA-256 above. The installer is `com.google.android.packageinstaller`, with Telegram recorded as the originating package. First install time is `2027-01-01 01:44:37` in the phone's reported time. The baseline package dump is retained locally at `.tooling/pixel9-before-1.4.3-package.txt`.

Obtainium is present as `dev.imranr.obtainium.fdroid`, version **1.7.6 / code 33643**, target API 36. Presence does not prove that the Shake Lab source or background settings are configured.

The signed candidate appeared after the owner ran the signing step. Independent verification passed the registered signer, package/version, retained candidate hashes, signed APK hash, candidate receipt hash and equality of signed/unsigned payloads. Signed APK: `.tooling/family-1.4.3-9-verified/family-signed.apk`; SHA-256: `5b761a920c06f891c8d0cc11c7768eb250398ed853a1ff54a0fdf743eb16d218`.

No APK was installed by ADB, no app data was cleared, and no release was published during this preflight. The reviewed-source/API 35/36 gameplay promotion gates were completed before publication, as recorded below. To exercise the requested GitHub/Obtainium chain, approved published signed assets are still required. Device preflight is not delivery verification.

## Verified publication on 1 January 2027

Published [v1.4.3 family-pilot prerelease](https://github.com/ed16/shake-lab/releases/tag/v1.4.3) with exactly three assets: `shake-lab-1.4.3-family.apk`, `SHA256SUMS` and sanitized `release.json`. The APK is the exact file signed by the owner; it was not rebuilt or re-signed for publication.

| Check | Result |
|---|---|
| Release/tag source revision | `b0922f5e4205f91684a9daa19e8bc33260746bd5` |
| Signed-candidate provenance | Local source snapshot captured before commit; all 40 Android build-input hashes match the committed release source |
| [Main CI](https://github.com/ed16/shake-lab/actions/runs/53165456848) | Passed, including release APK/AAB verification |
| [API 35/36 gameplay matrix](https://github.com/ed16/shake-lab/actions/runs/53165474973) | 45 checks per API, clean exact release commit; 462.39 s / 504.98 s |
| Unit tests / lint | 40 per variant locally; local and CI lint have zero issues |
| Python tooling tests | 22 passed locally and in CI |
| Signed no-clear emulator upgrade | API 35, exact signed code 8 → 9; UID, first-install time and private app-storage marker preserved; updated game launched |
| Public delivery assets | Anonymous download of all three assets matched the retained local files |
| GitHub asset digest | `sha256:5b761a920c06f891c8d0cc11c7768eb250398ed853a1ff54a0fdf743eb16d218`, asset state `uploaded` |
| Physical Pixel 9 delivery through Obtainium | Not yet observed; preflight only |
| Shake Lab self-update 1.4.3 → 1.4.4 | Not yet tested; potential installer-of-record blocker remains |

Retained local evidence: `.tooling/ci-1.4.3/`, `.tooling/family-upgrade-1.4.3-verified/`, `.tooling/public-release-1.4.3/` and the original signed candidate directory. No keystore, password, device dump, build log or private candidate receipt was attached to the public release. The uploaded metadata distinguishes emulator replace-install from unattended delivery.
