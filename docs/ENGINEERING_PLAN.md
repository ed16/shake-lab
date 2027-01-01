# Shake Lab security, CI/CD and build plan

Baseline reviewed 31 December 2026 at `d599d57` on `main` · Android 8+ · Java 17 · AGP 8.9.2 · Gradle 8.11.1

## Gradle 9 migration

Gradle 9.9.4 and Android Gradle Plugin 9.5.3 were upgraded together on 2 January 2027. Local setup and CI use JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. The debug keystore task now uses Gradle's `Exec` task and keeps the existing key when present. Release unit tests are enabled explicitly under AGP 9. [AGP compatibility requirements](https://developer.android.com/build/releases/agp-9-5-0-release-notes).

On macOS arm64, strict dependency verification passed with freshly resolved dependencies, including 41 unit tests and lint per variant, debug and release APKs, and a release AAB. A disposable build generated a debug certificate and retained it when the APK was rebuilt. The packaged release manifest passed its verification gate. Lint reports SDK 37 upgrade warnings for compile and target SDK 36. [Dependency update procedure](../README.md#обновление-gradle-и-зависимостей).

## Original assessment

**Start with the build tools.** Patch Gradle, then secure the inputs to CI before giving any job signing credentials. The main obstacle to automatic updates is that every fresh build environment creates a different debug signing key.

The current offline design is worth preserving. The packaged release manifest disables backups, exports only the launcher and has no network permission. The [app module](../app/build.gradle#L59-L61) declares only a test dependency. The game uses sensor data locally and unregisters its listener on pause.

## Progress on 31 December 2026

- **A** · Gradle 8.14.9 distribution and regenerated wrapper JAR matched the official SHA-256 values. On macOS arm64 with JDK 17 and cached dependencies, disposable debug verification took 47.08 s including the wrapper download, then 0.58 s. Release took 2.49 s and 0.56 s. Each variant passed 40 tests and lint. Forced repackaging retained the new debug certificate. Warnings covered Boolean getters, Groovy property assignment, execution-time `Task.project`, `Project.exec`, null attribute lookup and deprecated Java APIs.
- **B** · Checked 431 artifact and metadata hashes against fresh repository downloads, including Linux and Windows AAPT2. Strict verification with refreshed dependencies passed in 14.73 s. A changed AGP digest stopped configuration. Corrupt JDK and Android archives failed before extraction. Staging succeeded on Apple Silicon without running license acceptance.
- **A/B on Linux** · The [manual run](https://github.com/ed16/shake-lab/actions/runs/52988744812) passed wrapper validation, debug and release checks, repeat packaging and signer comparison. The [clean PR](https://github.com/ed16/shake-lab/actions/runs/52988751876) also passed. GitHub returned 403 for protections and rulesets on the current private plan. Keep the repo private and check CI manually before merging. The selected pilot channel is Google Play internal testing.
- **C · local rehearsal** · Debug now uses `com.shakelab.app.debug` and the label Shake Lab Debug. Both variants passed 40 tests and lint. Two independent disposable builds used codes 6 and 7 with separate temporary app and upload keys. Both APK and AAB signatures verified. An Android 35 emulator ran both packages and rejected a wrong signer. The valid release upgrade retained the app ID, first install time and a file in app-specific storage. All 45 gameplay smoke checks passed on the separate debug package. The project still uses code 6. See [release verification and recovery](RELEASE.md).
- **Pending before distribution** · Assign Play account and key custodians, enroll in Play App Signing, record production fingerprints and verify an actual Play-delivered APK. No production credentials were generated.
- **D** · CI now checks PRs, pushes to main and manual dispatches. Only main pushes write the Gradle cache. The [Linux comparison](#linux-task-cache-trial) supports enabling Gradle task caching for debug verification.
- **E · implementation and local rehearsal** · Added main/tag release verification, packaged-manifest policy checks, manual/weekly disposable emulator CI and a local candidate/signing gate. Both variants passed 40 tests and lint; ten gate regression tests and workflow lint passed. All 45 smoke checks passed in 399.59 s. An empty-cache release candidate took 100.81 s, then signed and verified with a temporary upload key. See [the rehearsal evidence and remaining checks](#section-e-rehearsal).

## Original handoff

> Read this plan and [the update spec](AUTO_UPDATE.md). Recheck the checkout against `d599d57`. Implement A first, then B in a separate change. Keep the existing debug install working, run the verification commands below and report results, remaining risks and timings. Use disposable copies for first-run tests. Do not generate production credentials, publish, change repo visibility or uninstall an existing app as part of this work.

P0 items block trusting or distributing a release. P1 items improve everyday verification and prepare the selected delivery channel. P2 items can wait for evidence. Each row is a separately testable change.

| Order | Priority | Work | Depends on |
|---|---|---|---|
| A | P0 | Patch the Gradle wrapper and validate first-run builds | None |
| B | P0 | Harden Actions and local tool downloads | None |
| C | P0 before distribution | Choose the channel, separate debug and release identities, verify signing | A and B before using secrets |
| D | P1 | Remove redundant CI work and measure task caching | A for a new baseline |
| E | P1 | Exercise release builds and emulator scenarios, then gate delivery | C for signed upgrade testing |
| F | P1 | Pilot [automatic updates](AUTO_UPDATE.md) | C and E |
| G | P2 | Reduce permissions and further tune the build if warranted | Independent |

## Findings and acceptance criteria

### A. Patch the build toolchain

- [The wrapper](../gradle/wrapper/gradle-wrapper.properties#L3-L6) verifies its distribution but pins 8.11.1. That version falls in Gradle's [daemon security advisory](https://github.com/gradle/gradle/security/advisories/GHSA-xwqc-3h47-hg64). Exposure concerns the build host, especially one shared with other users. There is no evidence here of a compromised app.
- Test [8.14.9](https://docs.gradle.org/8.14.9/release-notes.html) or a newer patched, compatible 8.x release with the existing AGP and JDK first. Regenerate and review the wrapper scripts, verify the wrapper JAR and distribution against [official checksums](https://gradle.org/release-checksums/), and update the README. Keep a major AGP/Gradle migration separate.
- **Pass when** wrapper validation and both build commands below pass in a clean checkout and on repeat. Confirm a fresh key is created once and the second debug APK retains its certificate. Record deprecation warnings. Test Linux CI as well as macOS.

### B. Control what runs during builds

- [Android CI](../.github/workflows/android.yml#L6-L38) already limits the token to `contents: read`, pins the Android action and validates the wrapper. Pin checkout, setup-java, setup-gradle and both upload-artifact steps to reviewed upstream commit SHAs. Add version comments, [Dependabot for Actions](https://docs.github.com/en/code-security/dependabot/working-with-dependabot/keeping-your-actions-up-to-date-with-dependabot) and Gradle, and set checkout's `persist-credentials: false`. Follow [GitHub's Actions guidance](https://docs.github.com/en/actions/reference/security/secure-use).
- [Local setup](../scripts/setup-android.sh#L15-L31) downloads a moving Corretto 17 archive and a versioned Android tools ZIP, then extracts both without integrity checks. Pin the JDK build and commit reviewed SHA-256 values by OS/architecture for [Corretto](https://docs.aws.amazon.com/corretto/latest/corretto-17-ug/downloads-list.html) and [Android tools](https://developer.android.com/studio). Verify before extraction, fail on unknown platforms or mismatches and stage installs in temporary directories. Preserve existing installs on failure.
- Add [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html) for build plugins, lint and test dependencies. Review generated metadata against trusted sources, including platform-specific artifacts on both hosts. Keep [centralized repositories](../settings.gradle#L8-L14).
- **Pass when** a PR builds without secrets or retained Git credentials, all actions are pinned, and a bad archive or dependency checksum stops the relevant step. Check which branch rules and required checks are available on this private repo. Require passing CI on `main` where supported. Remote protections and secret settings were outside this review.

### C. Give releases a stable identity

At review time [Gradle](../app/build.gradle) assigned `com.shakelab.app`, version `1.4.0` / code `6`, to both variants. [The build script](../scripts/build-apk.sh#L5-L8) copies the debug APK locally. [CI](../.github/workflows/android.yml#L27-L38) uploads it and the reports, with no release job. Three fresh debug APKs had three different certificate fingerprints. The release APK and AAB both built unsigned. The conventional debug password is only for development.

1. Decide between Google Play and direct APK delivery before assigning a production key. Keep the release ID stable. Give future debug installs a distinct label and `.debug` suffix. Update [install.sh](../scripts/install.sh#L6-L8) and [smoke-emulator.py](../scripts/smoke-emulator.py#L168-L172) to resolve the package and activity from the intended APK. With the suffix the component is `com.shakelab.app.debug/com.shakelab.app.MainActivity`. Verify the installed test package, variant and emulator before clearing data. Match the exact process name in [crash checks](../scripts/smoke-emulator.py#L300-L308).
2. Document the one-time migration. A debug install using the release ID cannot accept an unrelated release signer in place. Explain the data loss before an adult removes it. Preserve the old debug key locally. Never promote it to a release key or clear data automatically. See [Android update rules](https://developer.android.com/google/play/app-updates).
3. Use [Play App Signing](https://developer.android.com/studio/publish/app-signing) with a separate upload key, or a backed-up, access-controlled release keystore for direct APKs. Record public fingerprints, ownership and recovery steps. Keep key material out of Git, logs, caches and artifacts. Test initially with throwaway credentials.

**Pass when** debug and release can coexist, two independent release builds use the expected signer and a signed N → N+1 upgrade succeeds without clearing data. Reject a wrong ID, wrong signer, non-increasing code or debuggable release. Verify APKs with [`apksigner verify --print-certs`](https://developer.android.com/tools/apksigner). For Play, verify the AAB upload signature and the Play-delivered APK's app-signing certificate separately.

### D. Speed up feedback without dropping checks

- [CI triggers](../.github/workflows/android.yml#L1-L13) can run both push and PR checks for the same branch. Keep PRs, pushes to `main` and manual dispatch. This trades automatic checks on branches without PRs for fewer runs. Add a job timeout and [cancel superseded PR runs](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/control-workflow-concurrency) by workflow and PR number. Keep release jobs outside that cancellation group.
- Trial `bash scripts/build-apk.sh --build-cache`. Keep one Gradle invocation and [setup-gradle](https://github.com/gradle/actions/blob/main/docs/setup-gradle.md) as the sole Gradle cache provider. The workflow and [env.sh](../scripts/env.sh#L16-L17) already agree on the Gradle home. Allow shared cache writes only from trusted builds. Keep explicit SDK setup. Measure its three package calls before considering a batched install with a tested fallback.
- **Pass when** a PR update leaves one current run, test/lint failures still fail it, and reports are available on failure. Compare at least three comparable warm CI runs per setting after seeding the cache. Record median job time, SDK setup, restore/save cost, Gradle time and tasks from cache. Include one source edit and one cold run separately. Keep caching if it reduces end-to-end time with the same checks.

### E. Verify the artifact that will ship

- Add secret-free release tests, lint, packaging and packaged-manifest checks on `main` and release candidates. Assert release debugging is off, backups remain disabled, only the launcher is exported and new permissions require review. Keep PR unit tests, lint and debug assembly. Use an explicit APK path for CI installs because [install.sh](../scripts/install.sh#L6-L7) reuses an existing file.
- Run the [UI smoke suite](TESTING.md) on a disposable emulator manually and on a schedule, then require a stable run before promotion. The [suite](../scripts/smoke-emulator.py) now checks the installed debug APK, reports its version and refuses optimized Python. It still waits 27 seconds for one check. Bound waits and save fresh failure screenshots and JSON in a clean output directory. Keep the no-clear upgrade test separate.
- Build from a reviewed commit on `main` with a protected version tag. Check the tag against `versionName` and code against the last published code. Sign and promote the same verified candidate in an isolated job with only the required publishing rights. Avoid PR artifacts and untrusted caches. Use an approved [deployment environment](https://docs.github.com/en/actions/reference/workflows-and-actions/deployments-and-environments) where available. If this private repo lacks approval gates, keep signing and upload on a trusted maintainer machine.
- **Pass when** a failed check, tag mismatch or missing key prevents publication. A dry run records commit, version, SHA-256, signer and test evidence. A failed rollout can be halted and replaced by a corrected build with a higher code.

#### Section E rehearsal

31 December 2026 · macOS arm64, JDK 17, API 35. The new release check inspects the packaged APK with AAPT2 and rejects debugging, test-only mode, backup policy changes, unexpected or implicit component exports and permission changes. The CI build retains PR debug checks and adds release checks for main, manual runs and `v*` tags. Tag builds compare the tag with the packaged version. All actions remain pinned and secret-free. The separate emulator workflow runs manually and weekly, uses an explicit APK path and a read-only Gradle cache, and uploads evidence on failure.

The first UI rehearsal exposed a carousel search failure when returning from the last fruit to lime. Slower, overlapping swipes and position-aware endpoint detection passed five navigation regressions, then all 45 gameplay checks in 399.59 s. The suite now writes each run to a new directory, bounds ADB commands and the whole run, and saves fresh failure PNG, logcat and JSON. The 27-second retention check observes the pieces throughout the wait. A rejected APK also produced fresh failure evidence. No-clear upgrade testing remains separate.

Fresh AVD creation failed because this host had about 6 GiB free and the emulator required 7.2 GiB for its data partition. The successful manual test used a disposable filesystem clone of the existing API 35 Pixel 9 AVD on port 5580. The clone was stopped and deleted; the original AVD and installations were preserved. Allow at least 8 GiB for the automated fresh-AVD workflow. Its first Linux run is still pending.

The candidate rehearsal used disposable repository snapshot `1ace316` with a local `v1.4.0` tag, version code 6 and previous published code 0. The candidate builder required clean matching smoke evidence, a matching tag on the snapshot's main reference, strict dependency verification and an empty Gradle home. All 60 release tasks executed, including 40 unit tests and lint. Wall time was 100.81 s including distribution and dependency downloads. Signing in a separate process preserved the AAB payload, verified the temporary upload certificate and recorded commit, version, hashes, signer and evidence. A failed build produced a blocked candidate. A wrong upload certificate and modified evidence each blocked signing; the wrong-certificate attempt removed its partial signed AAB. Regression tests also cover tag/code mismatch, failed or stale smoke evidence, manifest changes and changed candidate contents. Missing-key rejection was checked directly.

Key-free local records, reports, source archive, signed test bundle and smoke screenshots are under ignored `.tooling/step-e-evidence/`. All temporary private keys were deleted. The application version remains `1.4.0` / code `6`. Before distribution, run the new main/tag and Linux emulator workflows on the reviewed release commit, apply protected tags and approval gates where available, and complete the Play prerequisites above. Until then, signing and upload stay with the trusted maintainer following [the candidate procedure and rollout recovery](RELEASE.md#candidate-verification-and-signing-gate). No production credentials, remote tags or uploads were created.

### F. Deliver updates

**Channel update, 1 January 2027.** The selected path is free Android Developer Console limited distribution with direct, manually updated APKs. The latest user screenshot shows `com.shakelab.family.ed16` (Shake Lab — Family) as **Registered**, with **1 key** listed, last updated 1 January 2027. This supersedes the earlier same-day **In review** status. The Devices screenshot confirms **My Pixel 9 — Authorized**, added 1 January 2027, with **1 of 50** slots used. The signed APK certificate was independently matched to the user-provided registered fingerprint; phone installation was subsequently confirmed by the user after choosing Telegram delivery. See [the family distribution guide](LIMITED_DISTRIBUTION.md).

The API 36 work remains useful: version 1.4.1 / code 7 compiles and targets API 36 with minimum API 26; SDK setup and emulator CI cover the migration. Release now uses `com.shakelab.family.ed16`; the Android Components debug override preserves `com.shakelab.app.debug` and the Java launcher is unchanged. Release policy/signature checks default to the family identity; the Play verifier explicitly retains the old identity. `family-apk.py` and its signing wrapper prepare immutable local device-test candidates, validate evidence, sign an APK without rebuilding, verify the registered certificate and preserve payloads. The user supplied the registered public fingerprint and the existing keystore is present. Both variants passed 40 unit tests and zero-issue lint, with family manifest/alignment checks and 16 tooling regressions passing. Disposable-key signing rehearsals accepted valid signing and blocked a wrong certificate and equal code. The user completed registered-key signing locally; independent APK verification matched the registered fingerprint and signed receipt hashes. ADB listed no connected devices. The user subsequently confirmed Pixel 9 installation after Telegram delivery. The user then confirmed all requested physical gameplay checks work. Reviewed API 35/36 gameplay evidence, on-device identity inspection and a no-clear upgrade remain pending. Local device-test readiness is not promotion approval.

The [Play walkthrough](PLAY_PILOT.md), [Play release record](PLAY_RELEASE_RECORD.md) and `verify-play-install.py` are retained as a deferred alternative. Limited-distribution registration is not Play publishing and does not provide automatic updates. **F's original automatic-delivery acceptance remains unmet**; do not describe an approved registration or a manual APK upgrade as proof of auto-update. The owner subsequently chose to make the existing source repository public and use its release assets with [Obtainium](OBTAINIUM.md). The code-7 baseline is a pilot prerelease; an actual background N → N+1 update remains pending. Signing keys remain outside Git.

**Local verification, 31 December 2026.** Both API 36 variants passed 40 unit tests each, lint reported zero issues, and debug/release APK plus release AAB packaging passed. The packaged release gate confirmed code 7, target API 36, minimum API 26 and the existing permission/export/backup policy. All 12 gate regressions and actionlint passed. The combined Gradle invocation completed in 4 s with cached dependencies (48 tasks executed, 58 up-to-date). Logs: ignored `.tooling/step-f-build.log` and `.tooling/step-f-sdk.log`. Only 4.8 GiB was free before SDK installation, below the fresh emulator's documented 8 GiB requirement; no local API 36 emulator or real Play-delivery result is claimed. No production keys, tags or uploads were created.

**1.4.2 update, 1 January 2027.** [The signed code-8 pilot](RELEASE_1.4.2.md) is published with the unchanged family package/certificate. The application diff is only the version bump. Release revision `e180b4f` also contains tested cold-start/fullscreen-tip fixes for disposable emulator checks; all 34 Android build inputs match the already signed candidate at `58ae7f9`. Both variants passed 40 unit tests and clean lint, 21 tooling regressions passed, main CI passed, and all 45 gameplay checks passed on both APIs. The exact signed 7 → 8 emulator upgrade preserved UID, first-install time and an app-storage marker. Public download hash matches the original signed file. Physical-phone Obtainium delivery and unattended-update observation remain pending.

### G. Small follow-ups

- [The manifest](../app/src/main/AndroidManifest.xml#L4-L24) requests only `VIBRATE`. [MainActivity](../app/src/main/java/com/shakelab/app/MainActivity.java#L391) uses [View haptics](https://developer.android.com/develop/ui/views/haptics/haptics-apis), which need no permission. Remove the declaration and verify feedback with device haptics enabled and disabled. Preserve the offline game and [sensor pause behavior](../app/src/main/java/com/shakelab/app/MainActivity.java#L343-L351).
- **Configuration cache in the baseline build.** The original key generation task called `project.exec` at execution time and failed when the key was absent. The Gradle 9 migration replaced that call with an `Exec` task. Before enabling the configuration cache by default, test cache reuse and stable fingerprints with and without an existing key in disposable copies.

## Linux task cache trial

31 December 2026 · GitHub-hosted Ubuntu runners, Temurin 17, Gradle 8.14.9 and SDK 35. A temporary manual workflow used two matrix settings on the same revision. Each started with an empty Gradle home and saved its own seed via setup-gradle. Strict matching isolated the settings. Every subsequent job restored its matching seed read-only, like a PR. Each ran the same debug unit tests, lint, assembly and uploads with a single build script invocation. Only the trial omitted the extra manual release checks.

| Scenario | Task cache | Job (s) | Gradle setup (s) | SDK (s) | Build script (s) | Gradle post (s) | Tasks from cache / 48 |
|---|---|---:|---:|---:|---:|---:|---:|
| [Cold seed](https://github.com/ed16/shake-lab/actions/runs/52987913540) | Off | 137.93 | 0.83 | 22.95 | 101.11 | 6.96 | 0 |
| Cold seed | On | 134.45 | 2.61 | 17.31 | 99.20 | 9.07 | 2 |
| Warm median | Off | 91.02 | 9.72 | 23.43 | 47.42 | 0.48 | 0 |
| Warm median | On | 55.11 | 6.07 | 18.50 | 22.78 | 0.46 | 26 |
| [Source edit](https://github.com/ed16/shake-lab/actions/runs/52988324641) | Off | 70.19 | 8.10 | 14.91 | 37.30 | 0.38 | 0 |
| Source edit | On | 57.52 | 7.93 | 11.81 | 29.17 | 0.32 | 19 |

Each warm column is the median of [pair 1](https://github.com/ed16/shake-lab/actions/runs/52988312676), [pair 2](https://github.com/ed16/shake-lab/actions/runs/52988316748) and [pair 3](https://github.com/ed16/shake-lab/actions/runs/52988320502). Times use job log timestamps, excluding queue time. Gradle setup includes wrapper validation and restore. The post step includes cache save on cold seeds only. Two cold tasks reused outputs within the same invocation. The edit changed a mixer animation from 2400 to 2401 ms in the runner checkout. Compilation, unit tests and lint analysis ran again.

Keep `--build-cache`. Median warm job time fell 39%, with a faster build script in every pair. Runner and SDK variability contributed to the end-to-end difference. Across all six warm jobs the median SDK package intervals were 2.31 s for platform-tools, 2.19 s for platforms and 2.25 s for build-tools, measured to the next command or step. Keep the explicit three calls until a batched alternative and fallback are tested.

The [draft PR](https://github.com/ed16/shake-lab/pull/1) update [cancelled its predecessor](https://github.com/ed16/shake-lab/actions/runs/52988400925). A [temporary failure run](https://github.com/ed16/shake-lab/actions/runs/52988449709) used `--continue` to exercise a failing unit test and a NewApi lint error together. Both tasks failed and only the reports artifact was uploaded. The ZIP contained both the unit-test index and lint reports. Each error also failed independently in a disposable local cache-enabled build. The final clean PR ran once in 108.48 s with only two cache hits. Expect warm performance only after a trusted main push primes the new cache. The draft was closed without merging and the temporary branch removed.

## Evidence and how to repeat it

**Original GitHub Actions baseline (before A–D).** The [first](https://github.com/ed16/shake-lab/actions/runs/40758745323), [second](https://github.com/ed16/shake-lab/actions/runs/40826804135) and [third](https://github.com/ed16/shake-lab/actions/runs/40839894726) push jobs failed with `sdkmanager: command not found`. The [fourth job](https://github.com/ed16/shake-lab/actions/runs/40840552863/job/123335597400) passed after the explicit SDK fix. Its log spans **124 s**, including **17 s** for SDK setup and **92 s** for the build script. About 51 s elapsed before the first task appeared, including the Gradle distribution download. All 48 tasks ran. The action restored 428 bytes from an earlier failed run and saved about 365 MB. One success provides no warm CI baseline.

**Local measurements.** macOS arm64, Corretto 17.0.21, SDK 35, cached dependencies, `--offline --profile`, wall time from `/usr/bin/time -p`. Used disposable `git archive` copies sharing the same Gradle user home. Full debug verification means the three tasks below. The first run with a new daemon and fresh key took 10.02 s. The remaining runs used a warm daemon.

| Scenario | Seconds, three runs | Median |
|---|---|---|
| Fresh copies, `--no-build-cache` | 2.44, 2.15, 2.21 | 2.21 s |
| Fresh copies, primed `--build-cache` | 1.34, 1.38, 1.27 | 1.34 s |
| Same checkout, unchanged inputs | 0.49, 0.45, 0.42 | 0.45 s |
| One animation duration edit, full debug verification | 1.19, 0.97, 0.93 | 0.97 s |
| Same edit, `:app:assembleDebug` only | 0.51, 0.50, 0.47 | 0.50 s |

The first profile's longest task was `:app:lintAnalyzeDebug` at 3.17 s, compared with 0.74 s for Java compilation and 0.40 s for unit tests. Task durations overlap. The primed cache restored 26 of 48 tasks, including lint analysis and tests. The 39% reduction applies to this local fresh-copy comparison. For quick UI iteration the existing assemble-only command saves about half a second. Install its output from `app/build/outputs/apk/debug/` because it does not refresh `artifacts/`.

Run in Bash from the project root with the SDK installed. Omit `--offline` when fetching new tools or dependencies.

```bash
source scripts/env.sh
./gradlew --offline --profile :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew --offline :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
```

Both variants passed the same 40 JUnit tests with no lint findings. Profiles are under `build/reports/profile/`. This review covered source, packaged manifests, local builds and four push logs. Device behavior, Play delivery and signed release upgrades remain to be tested.
