# Shake Lab family distribution

**Selected channel: free limited distribution through Android Developer Console, with direct signed APK delivery.** This replaces the planned Play internal-testing pilot for the family. Registration authorizes distribution; it does not host APK downloads or provide Play auto-updates. The game remains offline. The selected next step is [Obtainium with public GitHub releases](OBTAINIUM.md) for eligible background updates; phone setup and automatic-delivery verification are pending.

## Latest update

**1.4.2 / code 8 is published** as a [family-pilot prerelease](https://github.com/ed16/shake-lab/releases/tag/v1.4.2). See [the verified release record](RELEASE_1.4.2.md): same package/certificate, 40 tests per variant, clean lint, 21 tooling regressions, all 45 gameplay checks on both APIs, and a passing signed code-7 → code-8 no-clear emulator upgrade. The exact locally signed APK was published and its public download hash verified. Refresh Obtainium with prereleases included; first adoption from Telegram may require manual update approval. Pixel 9 installation of code 8 and automatic delivery remain pending observation.

The setup and local signing examples below retain the original **1.4.1 / code 7 baseline** record. Do not rerun its signing command to obtain the newer release.

## Baseline status on 1 January 2027

The user's Android Developer Console screenshot shows:

| Item | Observed status |
|---|---|
| Account | Limited distribution |
| Package | `com.shakelab.family.ed16` |
| Friendly name | Shake Lab — Family |
| Package registration | **Registered** |
| Keys | **1** listed; individual key details/fingerprint not shown |
| Console last updated | 1 January 2027 |
| Public SHA-256 certificate fingerprint | Supplied by the user from the console on 1 January 2027; pinned below and in the signing wrapper |
| Authorized devices | **1 of 50**; **My Pixel 9 — Authorized**, added 1 January 2027 |
| Family release APK | Unsigned local device-test candidate built: 1.4.1 / code 7 |
| Registered-key signing / installation / upgrade | **Signed and certificate verified** / **installed on Pixel 9, user-confirmed** / not yet verified |

The latest screenshot confirms that package registration completed. The earlier screenshot on the same date showed **In review**; this status is now superseded by **Registered**. The list shows one key, without exposing its fingerprint or individual details. A subsequent Devices screenshot confirms **My Pixel 9** is authorized; the user subsequently confirmed installation on the phone after choosing Telegram delivery. Installed-package details have not been independently read from the phone. Check the key details in [Android Developer Console](https://android.google.com/developerconsole/) before signing. The screenshot's account identifier is intentionally omitted from the documentation.

The release build now uses `com.shakelab.family.ed16`, while debug remains `com.shakelab.app.debug`, version 1.4.1 / code 7. Java namespace and launcher stay `com.shakelab.app.MainActivity`. The Android Components variant configuration preserves the existing debug identity. Release manifest/signature checks default to the family package; the deferred Play verifier explicitly requests the old Play package. No runtime dependency or network permission was added.

## Account and package setup

Use **Android Developer Console → Limited distribution → Personal account**. Google's free plan supports up to 50 authorized devices. It requires a Google account with 2-Step Verification, a payments profile for name/address and a contact email. The limited plan does not require government ID. See [Google's limited-distribution requirements](https://support.google.com/android-developer-console/answer/17131204?hl=en).

The console rejected `com.shakelab.app` as already seen on Android. Limited accounts require a new package name; `com.shakelab.family.ed16` is now registered. Keep that identity; do not retry the old name or submit a duplicate registration.

For a new package, use **Package names → Register package name**, enter the ID and friendly name, then **Add key**. The observed dialog asks for the **SHA-256 certificate fingerprint**, not the private key. See [Google's package registration instructions](https://support.google.com/android-developer-console/answer/16640821?hl=en).

## Permanent family signing key

The keystore file exists at the path below. The user completed signing locally on 1 January 2027; the signed APK certificate matches the user-supplied registered fingerprint:

| Setting | Value |
|---|---|
| Keystore | `$HOME/.shake-lab-signing/family-release.p12`, outside Git |
| Type | PKCS12 |
| Alias | `shake-family` |
| Key parameters | RSA 3072 bits, validity 10000 days |

**One key is already listed for the registered package. Do not generate a replacement just to continue these instructions.** Use the exact key whose certificate fingerprint was submitted. On the Mac used for setup, print its public certificate details from the repository root:

```bash
./.tooling/jdk/Contents/Home/bin/keytool -list -v \
  -keystore "$HOME/.shake-lab-signing/family-release.p12" \
  -alias shake-family
```

Enter the password at the prompt. Compare the value after `SHA256:` with the console entry. A missing file, wrong alias or mismatch needs investigation before signing. Keep the public certificate and fingerprint with the private release record; never put the password or private keystore in Git, chat, logs, caches or artifacts. Keep an encrypted backup and store the password separately. Assign a key custodian and recovery contact.

The user supplied this public certificate SHA-256 from the registered console key on 1 January 2027:

```text
1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59
```

This is the actual **APK app-signing key**, not a Play upload key. Future family updates need the same package and signing identity plus a higher `versionCode`. Do not assume Play's upload-key reset procedure can recover a lost family app-signing key.

## Authorize the family phone

In **Devices**, add a friendly name, scan the console's QR code on the phone (or open its authorization link), confirm trust, and enter the generated authorization code back in the console. Shared links expire after seven days. Confirm that the device appears as authorized. See [Google's device authorization procedure](https://support.google.com/android-developer-console/answer/17131204?hl=en).

The Devices screenshot confirms **My Pixel 9 — Authorized**, added **1 January 2027**, with **1 of 50** slots used. It also states that a removed device continues to count toward the 50-device limit for **30 days**. No removal is needed. Keep device identifiers and authorization codes in private records; console authorization does not establish an ADB connection or prove that the family APK is installed.

## Prepare and sign the local device-test APK

The new `scripts/family-apk.py` workflow builds an unsigned candidate with strict dependency checks, debug/release unit tests and lint, the family manifest policy and an APK alignment check. It retains the exact APK, hashed reports, source-file hashes, commit and tracked-working-tree status in a new directory. It does not install or publish. Source edits can be tested locally; this status is **not** release-promotion approval.

From the repository root in Bash, to prepare a new candidate (the output directory must not already exist):

```bash
source scripts/env.sh
python3 scripts/family-apk.py prepare --output "$NEW_FAMILY_CANDIDATE_DIR"
```

The local candidate prepared in this session is `.tooling/family-1.4.1-7-verified/`. It passed 40 unit tests per variant, zero-issue lint for both variants, packaged-manifest policy, and alignment checks. Sixteen tooling regressions and actionlint passed. The candidate records the uncommitted source state; it is for local device testing. Full API 35/36 gameplay smoke and a no-clear device upgrade remain pending. A rehearsal with a disposable signing key verified payload preservation and rejected a wrong certificate and an equal version code; this did not use the registered private key.

**Run signing in your own Terminal**, where `apksigner` requests the keystore password directly. Do not send the password to the assistant. For the first family install, the previous family code is 0:

```bash
bash scripts/sign-family-apk.sh .tooling/family-1.4.1-7-verified --previous-code 0
```

The wrapper loads the project's JDK/SDK and pins the registered fingerprint above. Signing validates the candidate and every evidence hash, requires passing reports and a higher code, signs the exact existing APK, verifies its certificate and alignment, and compares ZIP payloads. It never rebuilds during signing. A wrong certificate or failed check removes its partial output. Existing signed outputs are never overwritten. Passwords are neither command arguments nor saved by the helper. [Android signing tool guidance](https://developer.android.com/tools/apksigner).

Successful signing writes `family-signed.apk` and `signed.json` inside the same candidate directory. The receipt is marked **signed-for-device-test**, with APK hash and certificate, and explicitly leaves promotion checks pending. Keep the candidate directory and reports outside Git. Only share the signed APK with the intended adult; unsigned APKs are not installable releases.

## Signed local candidate

The user completed the Terminal signing command on **1 January 2027**. The assistant independently rechecked the APK signature/manifest against the registered certificate and matched the APK and candidate-record hashes to `signed.json`.

- APK: `.tooling/family-1.4.1-7-verified/family-signed.apk`
- Identity: `com.shakelab.family.ed16`, version **1.4.1 / code 7**.
- Status: **signed-for-device-test**, not release-promotion approval.
- Signed APK SHA-256: `365b1d3ffc7b2ca145003b3fda8d8102c856780f5518b321ec16cf87b9db6bb1`.
- Receipt timestamp: `2027-01-01T00:41:17.325728+00:00`.

Do not run signing again against this directory: existing outputs are intentionally refused. The ADB device inventory was empty after signing. The user then chose Telegram file transfer and confirmed that the APK is installed on the phone. No USB installation was performed. This is user-reported installation success; the user subsequently confirmed that the requested offline gameplay, tilt, Back and pause/resume checks all work. An on-device package/version/signer inspection and a no-clear upgrade test remain pending.

## Remaining work before distribution

1. Registered-key signing and certificate matching are complete. Retain the signed file and receipt and record the custodian privately.
2. Installation on the authorized Pixel 9 is user-confirmed after Telegram delivery. The user subsequently reported all requested physical gameplay checks working. The new family ID installs separately from both old IDs, so removing the old game is unnecessary. Existing data is not automatically transferred. Test offline launch, a full drink, tilt, Back, fullscreen/cutout controls and pause/resume. Do not use the debug-only `install.sh` or Play verifier for this APK. An adult can transfer the signed file and open it on the phone; for USB testing, use `adb -s "$SERIAL" install -r "$SIGNED_FAMILY_APK"` after confirming the intended device and signed APK.
3. Review and commit the exact release source, retain passing unit/lint and packaged-artifact evidence, and run Android 17 / API 37 gameplay smoke checks before promotion beyond local testing. The existing `release-candidate.py` builds from a reviewed tag on main; `sign-candidate.py` produces an AAB, not a direct-install APK. The family helper does not waive those review or gameplay requirements.
4. Verify a second APK with the same package/key and a strictly higher code. Have the adult confirm the upgrade without uninstalling or clearing data. Record before/after code, signer, first-install time and relevant data preservation. Keep gameplay smoke tests, which clear debug data, separate from this upgrade check.
5. The selected delivery source is public GitHub Releases in `ed16/shake-lab`, with Obtainium on the phone. Follow [the Obtainium setup](OBTAINIUM.md). Publish the tested code-7 baseline as a family-pilot prerelease; retain the exact signed file and receipt without rebuilding. Public hosting is not proof of an automatic update.

No updater SDK or automatic installer is embedded in the game. [Obtainium](OBTAINIUM.md) is the selected external updater, using public GitHub Releases. Its setup and a genuinely unattended higher-code upgrade are not yet demonstrated. The [Play pilot guide](PLAY_PILOT.md) remains an alternative.

## Release record

Store the named owner/custodian/recovery contact, approval status/date, public certificate/fingerprint, authorized device, reviewed commit, version/code, signed APK hash, test evidence, delivery method and baseline/update observations outside Git. Passwords and private keys belong in separate secure storage. Leave unobserved results pending.

If an update fails, retain the installed game and correct the candidate. For a regression, stop sharing the affected APK and prepare a verified correction with a higher code. Do not uninstall, clear user data or downgrade as a recovery step.
