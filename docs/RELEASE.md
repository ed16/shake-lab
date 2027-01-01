# Shake Lab release identity

**Current channel, 1 January 2027: free limited distribution with direct signed APK delivery.** The console shows `com.shakelab.family.ed16` as **Registered**, with **1 key** listed. Follow [the family distribution guide](LIMITED_DISTRIBUTION.md) for status, signing-key custody and remaining work. Package registration and **My Pixel 9** authorization are confirmed (1 of 50 devices, added 1 January 2027); the signed family APK certificate now matches the registered fingerprint, and the user confirmed installation on Pixel 9 after Telegram delivery. The user reported the requested physical gameplay checks working; on-device identity inspection and upgrade testing remain pending. [Obtainium](OBTAINIUM.md) with public GitHub Releases is now the selected update source. Current code is 1.4.4 / code 10, minimum API 26, compile/target API 36; release uses the family ID and debug retains `com.shakelab.app.debug`. The local device-test APK is signed and verified; its receipt and hash are recorded in the family guide.

The Play-specific procedures below are retained for the [alternative Play pilot](PLAY_PILOT.md). Current packaged-release checks default to the family ID. Use [the family APK workflow](LIMITED_DISTRIBUTION.md#prepare-and-sign-the-local-device-test-apk) for local direct-install signing. The older `sign-candidate.py` still produces an AAB, and `verify-play-install.py` explicitly checks the old Play identity and Play installer. Those are not the family APK signing/install workflow. A local device-test candidate does not satisfy release-promotion review, smoke or no-clear upgrade requirements.

| Install | Package | Signing authority |
|---|---|---|
| Shake Lab Debug | `com.shakelab.app.debug` | Developer's local debug keystore |
| Family release | `com.shakelab.family.ed16` | Custodian-held app-signing key; registered package lists 1 key, local certificate matching pending |
| Legacy debug | `com.shakelab.app` | Original developer's debug keystore |
| Shake Lab via Play | `com.shakelab.app` | Play App Signing |

Keep the Android namespace and launcher class `com.shakelab.app.MainActivity` unchanged. The new debug build can coexist with either package using the original ID. The legacy build and Play build cannot coexist. Follow the [adult migration instructions](../README.md#переход-со-старой-отладочной-версии) before replacing the legacy installation. Removing an app erases its local data.

## Published family update

[1.4.2 / code 8](RELEASE_1.4.2.md) is published as the next pilot prerelease using the same registered certificate and the exact locally signed APK. Both APIs passed all 45 gameplay checks and the signed 7 → 8 emulator upgrade preserved app data. Physical Obtainium delivery remains a separate pending check.

## Family release workflow

Review the version bump, push the reviewed commit to `main` and use a clean checkout of that commit. The push runs debug unit tests, lint and APK assembly. The release command dispatches release packaging checks and the full 45-check Android 17 workflow for that commit. It verifies and prepares the local APK while CI runs and prompts for local signing with `--sign`. Run the following in a maintainer terminal with authenticated `gh`, Android SDK tools and the registered key. Use a new directory under `.tooling` or outside the checkout.

```bash
source scripts/env.sh
python3 scripts/family-release.py start \
  --reviewed-commit "$REVIEWED_SHA" --output "$RELEASE_DIR" --sign
```

By default the signed upgrade check creates a disposable API 35 emulator from the SDK's rootable `default` image. If space is limited, pass `--clone-avd "$STOPPED_API35_AVD"` with the directory of a stopped test AVD. The command tries a copy-on-write clone and uses its own emulator serial. The check installs the published baseline and updates it with the signed candidate, then compares installed APK bytes and verifies the app's first-install time, UID and data marker.

Without `--sign`, the command prints the existing signing wrapper when the unsigned candidate is ready. Sign in your own terminal and use `resume` with the same `--output` to validate, rehearse and stage the release. Use `resume --sign` to prompt in the same terminal. If a workflow fails, fix the candidate or rerun the recorded GitHub run as appropriate. For a changed commit, start in a new directory. Add `--offline` if the required local Gradle dependencies are cached.

Once staging succeeds, review the release notes and run publication explicitly.

```bash
python3 scripts/family-release.py publish \
  --output "$RELEASE_DIR" --notes-file "$RELEASE_NOTES"
```

Publication checks the reviewed commit, current GitHub workflow results, signed APK, 45-check evidence and upgrade receipt. It creates the family prerelease and checks anonymous downloads of the APK, `SHA256SUMS` and `release.json`. If public verification is interrupted, rerun `publish` to verify the existing release. Keep the output directory private. Its `timing.json` records stage durations, signing elapsed time, CI durations, gameplay timing and time to publication and verified download.

## Family key ownership and recovery

Use the exact app-signing key corresponding to the fingerprint submitted for the family package. The setup instructions used `$HOME/.shake-lab-signing/family-release.p12`, alias `shake-family`; the file exists; the user supplied its registered public fingerprint, and signing verifies the actual certificate match. The user completed local signing and the certificate match has been independently verified on the signed APK. Keep an encrypted backup outside the checkout with passwords stored separately. Record the custodian and recovery contact privately. Do not generate a replacement or reuse a debug key for the registered package. See [the family key procedure](LIMITED_DISTRIBUTION.md#permanent-family-signing-key). The new family package can coexist with both old packages; no uninstall is required, and no data transfer is implemented.

## Alternative Play key ownership and recovery

The Play account owner should enroll in [Play App Signing](https://developer.android.com/studio/publish/app-signing) and have Google generate and hold the app signing key. Designate an upload custodian and a recovery contact before the first upload. The custodian signs AABs on a trusted maintainer machine using a separate upload key. Keep the keystore outside this checkout with an encrypted, access-controlled backup and separate password storage. Never put keys or passwords in Git, CI logs, caches or artifacts. Never use a debug key for either role.

Before promotion, record the named owner, custodian, recovery contact and both public SHA-256 certificate fingerprints from Play Console in the release record. These assignments and production fingerprints are pending enrollment. Store the public upload certificate with the record. Check the fingerprints independently of the files being tested. If the upload key is lost or compromised, stop uploads, have the owner request an upload key reset, then replace the trusted upload certificate and verify the replacement. Escalate app signing key concerns to the Play account owner through Play Console.

## Play: verify the two signatures separately

From the repository root in Bash, set the paths and trusted values from the release record. Use the highest previously published version code for the intended app, or 0 for the first release. Each command must succeed.

```bash
source scripts/env.sh
bash scripts/verify-upload.sh "$SIGNED_AAB" "$TRUSTED_UPLOAD_CERT"
python3 scripts/apk.py "$PLAY_BASE_APK" --channel play --release-sha256 "$PLAY_APP_SHA256" --previous-code "$LAST_CODE"
```

The first command checks the JAR signature against a public upload certificate in DER or PEM format. The second checks an APK's signature, package, launcher, debugging flag and increasing code. Obtain the installed base APK from the enrolled test device using `adb -s "$SERIAL" shell pm path com.shakelab.app` and `adb -s "$SERIAL" pull` with the returned base.apk path. Check any delivered splits against the same app signing certificate with `apksigner verify --print-certs`. An upload certificate is not evidence of Play delivery.

## Isolated upgrade rehearsal

1. Build two independent disposable project copies with consecutive version codes. Keep the real project version unchanged. Use separate temporary app and upload keys, outside both copies, for the two sets of signatures. Never publish these files.
2. Verify each signed APK and AAB as above using the corresponding trusted test certificate. Check rejection of a wrong signer, wrong package, debuggable APK, unsigned inputs and equal or decreasing codes.
3. On a fresh disposable emulator install the debug APK with `bash scripts/install.sh --apk "$DEBUG_APK" -s "$SERIAL"`. Install the baseline release with `adb -s "$SERIAL" install "$BASELINE"`. Launch both. Record the release version, app ID and first install time, and place a marker under the app's external files directory.
4. Confirm a differently signed update fails. Run `adb -s "$SERIAL" install -r "$NEXT"`. Check that the release opens, the code increased, the marker, app ID and first install time survived, and debug still launches. Never clear data or run the UI smoke suite during this test.
5. Dispose of test keys and emulator. Repeat the real delivery test through the internal track before claiming automatic updates work.

## Candidate verification and signing gate

PRs and ordinary pushes to main run debug tests, lint and assembly. Manual release builds and `v*` tags also run release tests, lint, APK/AAB packaging and `scripts/check-release.py` against the **packaged APK**. The packaged manifest gate checks the legacy `VIBRATE` profile and the family updater profile. The latter requires the exact permissions and private components in the family release overlay. Debugging and test-only mode must be off, backups disabled, and only `MainActivity` exported. A tag build also compares the tag to the packaged version. CI release artifacts are unsigned verification outputs.

The `Android emulator smoke` workflow runs on demand for releases. A single job creates a new Android 17 / API 37 Pixel 9 AVD, uses an explicit APK path, uploads evidence even on failure and disposes of the AVD. Artifact names include the API level. Its Gradle cache is read-only. Allow at least 8 GiB of free disk per emulator for first boot. Before promotion, review a successful 45-check run on API 37 from the exact reviewed commit, no older than seven days. The promotion gate requires the smoke JSON to record actual API 37. Main unit/lint/release CI must also pass for the same commit. Retain the separate no-clear upgrade rehearsal required by the release channel.

Repository and tag approval rules were unavailable on the current private plan. Keep signing and upload on a trusted maintainer machine. The custodian must review the exact main commit, confirm the highest published Play code, check the main and smoke workflow results, and ensure the version tag cannot be moved by another maintainer during the release. Where supported, protect `v*` tags and use a deployment environment with reviewers before moving these steps into CI. Do not treat a successful tag workflow as approval to publish.

Fetch main and tags, then use a clean checkout of the reviewed tag. Run smoke checks there on a disposable emulator or download the evidence from the successful release workflow for that same commit. `smoke-results.json` records commit, version, APK hash, suite hash, time, clean-checkout status and every passed check. Obtain evidence directly from the reviewed local run or the corresponding trusted workflow. [Emulator smoke instructions](TESTING.md)

```bash
source scripts/env.sh
# Set these from the independent review and Play release record.
python3 scripts/release-candidate.py \
  --tag "$VERSION_TAG" --reviewed-commit "$REVIEWED_SHA" \
  --previous-code "$LAST_PUBLISHED_CODE" --smoke-results "$SMOKE_JSON" \
  --output "$NEW_CANDIDATE_DIR"
```

This secret-free dry run requires the tag to point to the reviewed commit reachable from fetched `origin/main`, the tag to equal `v` plus `versionName`, and the code to exceed the last published code. It builds a temporary archive of that commit using an **empty Gradle home**, strict dependency verification and no task or configuration cache. It never uses a PR artifact. A failed build leaves `candidate.json` with status `failed` and the build log. A successful record has status `verified-unsigned`, commit, tag, version, code, SHA-256 for the unsigned APK/AAB and every evidence file, plus a null signer. Keep this directory private and outside Git; do not put credentials in it.

In a separate signing process, load the upload keystore passwords into `SHAKE_SIGN_STORE_PASSWORD` and `SHAKE_SIGN_KEY_PASSWORD` using the local password manager. Do not enter literal passwords in shell history. Keep these variables out of the build process. Then sign the already verified AAB:

```bash
python3 scripts/sign-candidate.py "$NEW_CANDIDATE_DIR" \
  --reviewed-commit "$REVIEWED_SHA" --keystore "$UPLOAD_KEYSTORE" \
  --alias "$UPLOAD_ALIAS" --upload-cert "$TRUSTED_UPLOAD_CERT"
unset SHAKE_SIGN_STORE_PASSWORD SHAKE_SIGN_KEY_PASSWORD
```

A missing key, failed candidate, expired smoke evidence or changed evidence file blocks signing. The script verifies the upload signature against the independently trusted public certificate and checks that signing preserved every bundle payload entry. It writes `signed.json` with the signed AAB hash, upload signer fingerprint, commit, version, code and candidate record hash. It never rebuilds or uploads. A failed signing check removes its partial signed AAB.

Immediately before manual internal-track upload, recheck `signed.json`, the signed AAB SHA-256, current highest published code and the original review approval. Upload only `release-signed.aab` from this candidate directory; never rebuild between verification and promotion. After Play processing, verify the delivered APK against the Play app-signing certificate separately using [the read-only pilot verifier](PLAY_PILOT.md#5-capture-the-baseline-on-the-enrolled-phone). Keep candidate records, reports, smoke evidence and the Play release ID together as the release record. Play enrollment, production custodians/fingerprints, Android 16 device verification and an actual Play delivery test are still prerequisites.

## Stop and recover a rollout

For the selected direct APK channel, stop sharing the affected APK and ship a verified correction with a higher code signed by the same trusted key. Retain the installed game and do not clear data or downgrade. The following console rollout actions apply only to Play.

If a check fails before upload, stop and correct the candidate; do not waive a failed gate. If a staged rollout causes a regression, halt the rollout in Play Console and record the affected version, candidate hashes and evidence. Already updated devices cannot install a lower version code. Prepare a corrected build with a higher code, repeat all gates and the no-clear upgrade check from the affected version, and promote the newly verified candidate. Do not uninstall or clear user data as a recovery step. For key incidents, follow the ownership and recovery procedure above.
