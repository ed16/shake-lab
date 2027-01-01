# Shake Lab family distribution

The free **Limited distribution** channel in Android Developer Console uses the registered package `com.shakelab.family.ed16` (Shake Lab — Family). Authorized devices install the signed APK from [GitHub Releases](https://github.com/ed16/shake-lab/releases). See [Obtainium setup](OBTAINIUM.md) and [the opt-in in-app updater](AUTO_UPDATE.md) for update options.

## Account and package setup

Use **Android Developer Console → Limited distribution → Personal account**. Google's free plan supports up to 50 authorized devices. It requires a Google account with 2-Step Verification, a payments profile for name/address and a contact email. The limited plan does not require government ID. See [Google's limited-distribution requirements](https://support.google.com/android-developer-console/answer/17131204?hl=en).

For a new package, use **Package names → Register package name**, enter the ID and friendly name, then **Add key** with the public SHA-256 certificate fingerprint. Shake Lab already has a registered package and one registered key. See [Google's package registration instructions](https://support.google.com/android-developer-console/answer/16640821?hl=en).

## Permanent family signing key

Use the keystore whose certificate is registered for the family package.

| Setting | Value |
|---|---|
| Keystore | `$HOME/.shake-lab-signing/family-release.p12`, outside Git |
| Type | PKCS12 |
| Alias | `shake-family` |
| Key parameters | RSA 3072 bits, validity 10000 days |

Load the project environment and print the key’s public certificate details.

```bash
source scripts/env.sh
keytool -list -v \
  -keystore "$HOME/.shake-lab-signing/family-release.p12" \
  -alias shake-family
```

Enter the password at the prompt. Compare the value after `SHA256:` with the console entry. A missing file, wrong alias or mismatch needs investigation before signing. Keep the public certificate and fingerprint with the private release record; never put the password or private keystore in Git, chat, logs, caches or artifacts. Keep an encrypted backup and store the password separately. Assign a key custodian and recovery contact.

Registered certificate SHA-256

```text
1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59
```

Each family update needs the same package and APK signing certificate, plus a higher `versionCode`.

## Authorize the family phone

In **Devices**, add a friendly name, scan the console's QR code on the phone (or open its authorization link), confirm trust, and enter the generated authorization code back in the console. Shared links expire after seven days. Confirm that the device appears as authorized. See [Google's device authorization procedure](https://support.google.com/android-developer-console/answer/17131204?hl=en).

The family Pixel 9 is already authorized. Keep device identifiers and authorization codes in private records.

## Prepare and sign the local device-test APK

For a release intended for publication, use the [family release workflow](RELEASE.md#family-release-workflow). For a local signed test candidate, run these commands from the repository root in Bash. Set `NEW_FAMILY_CANDIDATE_DIR` to a new directory and `PREVIOUS_CODE` to the baseline version code.

```bash
source scripts/env.sh
python3 scripts/family-apk.py prepare --output "$NEW_FAMILY_CANDIDATE_DIR"
bash scripts/sign-family-apk.sh "$NEW_FAMILY_CANDIDATE_DIR" --previous-code "$PREVIOUS_CODE"
```

Preparation runs both variants’ unit tests and lint, then checks the release manifest and APK alignment. The signing wrapper prompts for the keystore password, checks the registered certificate and verifies that signing preserved the APK payload. It writes `family-signed.apk` and `signed.json` in the candidate directory.

An adult can open the signed APK on an authorized phone and approve installation. For USB testing, select the device explicitly with `adb -s "$SERIAL" install -r "$SIGNED_FAMILY_APK"`. Use the [physical gameplay checklist](TESTING.md#на-pixel-9) and verify that an upgrade preserves app data and first-install time. Keep signed candidates and test evidence outside Git.

## Release record

Store the named owner/custodian/recovery contact, approval status/date, public certificate/fingerprint, authorized device, reviewed commit, version/code, signed APK hash, test evidence, delivery method and baseline/update observations outside Git. Passwords and private keys belong in separate secure storage. Leave unobserved results pending.

If an update fails, retain the installed game and correct the candidate. For a regression, stop sharing the affected APK and prepare a verified correction with a higher code. Do not uninstall, clear user data or downgrade as a recovery step.
