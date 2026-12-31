# Shake Lab release identity

The planned pilot uses Google Play internal testing. No production key or Play release has been created. Keep the game offline. See [the pilot prerequisites](AUTO_UPDATE.md), including the target SDK review, before submitting a build.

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
