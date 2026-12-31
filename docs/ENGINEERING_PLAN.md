# Shake Lab security, CI/CD and build plan

Reviewed 31 December 2026 at `d599d57` on `main` · Android 8+ · Java 17 · AGP 8.9.2 · Gradle 8.11.1

**Start with the build tools.** Patch Gradle, then secure the inputs to CI before giving any job signing credentials. The main obstacle to automatic updates is that every fresh build environment creates a different debug signing key.

The current offline design is worth preserving. The packaged release manifest disables backups, exports only the launcher and has no network permission. The [app module](../app/build.gradle#L59-L61) declares only a test dependency. The game uses sensor data locally and unregisters its listener on pause.

## Progress on 31 December 2026

- **A** · Gradle 8.14.9 distribution and regenerated wrapper JAR matched the official SHA-256 values. On macOS arm64 with JDK 17 and cached dependencies, disposable debug verification took 47.08 s including the wrapper download, then 0.58 s. Release took 2.49 s and 0.56 s. Each variant passed 40 tests and lint. Forced repackaging retained the new debug certificate. Warnings covered Boolean getters, Groovy property assignment, execution-time `Task.project`, `Project.exec`, null attribute lookup and deprecated Java APIs.
- **B** · Checked 431 artifact and metadata hashes against fresh repository downloads, including Linux and Windows AAPT2. Strict verification with refreshed dependencies passed in 14.73 s. A changed AGP digest stopped configuration. Corrupt JDK and Android archives failed before extraction. Staging succeeded on Apple Silicon without running license acceptance.
- **Pending** · Run Android APK manually on GitHub after review and push, then check a PR. The workflow commands passed locally. GitHub returned 403 for protections and rulesets on the current private plan. Keep the repo private and check CI manually before merging. The selected pilot channel is Google Play internal testing.
- **C · local rehearsal** · Debug now uses `com.shakelab.app.debug` and the label Shake Lab Debug. Both variants passed 40 tests and lint. Two independent disposable builds used codes 6 and 7 with separate temporary app and upload keys. Both APK and AAB signatures verified. An Android 35 emulator ran both packages and rejected a wrong signer. The valid release upgrade retained the app ID, first install time and a file in app-specific storage. All 45 gameplay smoke checks passed on the separate debug package. The project still uses code 6. See [release verification and recovery](RELEASE.md).
- **Pending before distribution** · Assign Play account and key custodians, enroll in Play App Signing, record production fingerprints and verify an actual Play-delivered APK. No production credentials were generated. D can proceed independently.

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

### F. Deliver updates

Pilot one channel using the [feature description and acceptance tests](AUTO_UPDATE.md). For Play, plan the API 36 migration before submission. For direct distribution, keep the current offline APK available while evaluating an opt-in check. Do not expose this private repository to make updates work.

### G. Small follow-ups

- [The manifest](../app/src/main/AndroidManifest.xml#L4-L24) requests only `VIBRATE`. [MainActivity](../app/src/main/java/com/shakelab/app/MainActivity.java#L391) uses [View haptics](https://developer.android.com/develop/ui/views/haptics/haptics-apis), which need no permission. Remove the declaration and verify feedback with device haptics enabled and disabled. Preserve the offline game and [sensor pause behavior](../app/src/main/java/com/shakelab/app/MainActivity.java#L343-L351).
- **Configuration cache failed on a fresh checkout.** [The key generation task](../app/build.gradle#L5-L19) calls `project.exec` at execution time. With a key present, the task skips and cache storage and reuse both pass. Replace this [deprecated call](https://docs.gradle.org/current/userguide/upgrading_version_8.html) with a non-cacheable key-generation task using [injected ExecOperations](https://docs.gradle.org/current/userguide/configuration_cache_requirements.html) before Gradle 9 or enabling configuration caching. Test absent and existing keys in disposable copies. Require cache reuse and stable fingerprints. Re-measure before making it the default.

## Evidence and how to repeat it

**GitHub Actions.** The [first](https://github.com/ed16/shake-lab/actions/runs/40758745323), [second](https://github.com/ed16/shake-lab/actions/runs/40826804135) and [third](https://github.com/ed16/shake-lab/actions/runs/40839894726) push jobs failed with `sdkmanager: command not found`. The [fourth job](https://github.com/ed16/shake-lab/actions/runs/40840552863/job/123335597400) passed after the explicit SDK fix. Its log spans **124 s**, including **17 s** for SDK setup and **92 s** for the build script. About 51 s elapsed before the first task appeared, including the Gradle distribution download. All 48 tasks ran. The action restored 428 bytes from an earlier failed run and saved about 365 MB. One success provides no warm CI baseline.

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
