# Shake Lab release identity

The pilot uses Google Play internal testing. No production key or Play release has been created. Keep the game offline. Follow the [Play Console walkthrough](PLAY_PILOT.md) and [release record template](PLAY_RELEASE_RECORD.md). Version 1.4.1 / code 7 now compiles and targets API 36 with minimum API 26; actual Play delivery is still pending.

| Install | Package | Signing authority |
|---|---|---|
| Shake Lab Debug | `com.shakelab.app.debug` | Developer's local debug keystore |
| Legacy debug | `com.shakelab.app` | Original developer's debug keystore |
| Shake Lab via Play | `com.shakelab.app` | Play App Signing |

Keep the Android namespace and launcher class `com.shakelab.app.MainActivity` unchanged. The new debug build can coexist with either package using the original ID. The legacy build and Play build cannot coexist. Follow the [adult migration instructions](../README.md#переход-со-старой-отладочной-версии) before replacing the legacy installation. Removing an app erases its local data.

## Key ownership and recovery

The Play account owner should enroll in [Play App Signing](https://developer.android.com/studio/publish/app-signing) and have Google generate and hold the app signing key. Designate an upload custodian and a recovery contact before the first upload. The custodian signs AABs on a trusted maintainer machine using a separate upload key. Keep the keystore outside this checkout with an encrypted, access-controlled backup and separate password storage. Never put keys or passwords in Git, CI logs, caches or artifacts. Never use a debug key for either role.

Before promotion, record the named owner, custodian, recovery contact and both public SHA-256 certificate fingerprints from Play Console in the release record. These assignments and production fingerprints are pending enrollment. Store the public upload certificate with the record. Check the fingerprints independently of the files being tested. If the upload key is lost or compromised, stop uploads, have the owner request an upload key reset, then replace the trusted upload certificate and verify the replacement. Escalate app signing key concerns to the Play account owner through Play Console.

## Verify the two signatures separately

From the repository root in Bash, set the paths and trusted values from the release record. Use the highest previously published version code for the intended app, or 0 for the first release. Each command must succeed.

```bash
source scripts/env.sh
bash scripts/verify-upload.sh "$SIGNED_AAB" "$TRUSTED_UPLOAD_CERT"
python3 scripts/apk.py "$PLAY_BASE_APK" --release-sha256 "$PLAY_APP_SHA256" --previous-code "$LAST_CODE"
```

The first command checks the JAR signature against a public upload certificate in DER or PEM format. The second checks an APK's signature, package, launcher, debugging flag and increasing code. Obtain the installed base APK from the enrolled test device using `adb -s "$SERIAL" shell pm path com.shakelab.app` and `adb -s "$SERIAL" pull` with the returned base.apk path. Check any delivered splits against the same app signing certificate with `apksigner verify --print-certs`. An upload certificate is not evidence of Play delivery.

## Isolated upgrade rehearsal

1. Build two independent disposable project copies with consecutive version codes. Keep the real project version unchanged. Use separate temporary app and upload keys, outside both copies, for the two sets of signatures. Never publish these files.
2. Verify each signed APK and AAB as above using the corresponding trusted test certificate. Check rejection of a wrong signer, wrong package, debuggable APK, unsigned inputs and equal or decreasing codes.
3. On a fresh disposable emulator install the debug APK with `bash scripts/install.sh --apk "$DEBUG_APK" -s "$SERIAL"`. Install the baseline release with `adb -s "$SERIAL" install "$BASELINE"`. Launch both. Record the release version, app ID and first install time, and place a marker under the app's external files directory.
4. Confirm a differently signed update fails. Run `adb -s "$SERIAL" install -r "$NEXT"`. Check that the release opens, the code increased, the marker, app ID and first install time survived, and debug still launches. Never clear data or run the UI smoke suite during this test.
5. Dispose of test keys and emulator. Repeat the real delivery test through the internal track before claiming automatic updates work.

## Candidate verification and signing gate

CI keeps PR debug tests, lint and assembly. Main pushes, manual builds and `v*` tags also run release tests, lint, APK/AAB packaging and `scripts/check-release.py` against the **packaged APK**. The permission allowlist is `VIBRATE`; change it only after reviewing the permission change. Debugging and test-only mode must be off, backups disabled, and only `MainActivity` exported. A tag build also compares the tag to the packaged version. CI release artifacts are unsigned verification outputs.

The `Android emulator smoke` workflow runs manually and weekly on Monday at 05:23 UTC. Separate matrix jobs create new API 35 and API 36 Pixel 9 AVDs, use an explicit APK path, upload evidence even on failure and dispose of the AVDs. Artifact names include the API level. Its Gradle cache is read-only. Allow at least 8 GiB of free disk per emulator for first boot. Before promotion, review successful 45-check runs on both APIs from the exact reviewed commit, no older than seven days. The signing gate consumes one smoke JSON; the custodian must review and retain the other API's workflow evidence too. The separate no-clear upgrade rehearsal above remains required for delivery changes; a smoke run does not replace it.

Repository and tag approval rules were unavailable on the current private plan. Keep signing and upload on a trusted maintainer machine. The custodian must review the exact main commit, confirm the highest published Play code, check the main and smoke workflow results, and ensure the version tag cannot be moved by another maintainer during the release. Where supported, protect `v*` tags and use a deployment environment with reviewers before moving these steps into CI. Do not treat a successful tag workflow as approval to publish.

Fetch main and tags, then use a clean checkout of the reviewed tag. Run smoke checks there on a disposable emulator as described in [TESTING.md](TESTING.md), or download the evidence from the successful manual/scheduled workflow for that same commit. `smoke-results.json` includes commit, version, APK hash, suite hash, time, clean-checkout status and every passed check. Evidence is trusted only when obtained directly from the reviewed local run or the corresponding trusted workflow; JSON is not an independent attestation.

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

If a check fails before upload, stop and correct the candidate; do not waive a failed gate. If a staged rollout causes a regression, halt the rollout in Play Console and record the affected version, candidate hashes and evidence. Already updated devices cannot install a lower version code. Prepare a corrected build with a higher code, repeat all gates and the no-clear upgrade check from the affected version, and promote the newly verified candidate. Do not uninstall or clear user data as a recovery step. For key incidents, follow the ownership and recovery procedure above.
