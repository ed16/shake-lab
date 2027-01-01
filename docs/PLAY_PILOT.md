# Google Play internal-testing pilot

**Alternative channel, deferred as of 1 January 2027.** The selected family path is [free limited distribution](LIMITED_DISTRIBUTION.md), with the family package **Registered**, one key listed, and manual APK updates planned. This guide applies only if Google Play is selected later. The current build now produces the family package `com.shakelab.family.ed16`; the historical `com.shakelab.app` commands and bundle identity below require a separate reviewed Play configuration before use. Do not upload the current family bundle as that old package.

This is the Play delivery procedure originally prepared for engineering-plan **F**. The baseline candidate is **1.4.1 / code 7**, package `com.shakelab.app`, minimum API 26, target API 36. It is not uploaded or signed for production yet. Google Play performs updates; the game stays offline with no update SDK, network permission, account, analytics or update prompts. A Git push only verifies builds.

## 1. Set up your Play account and app

1. Sign in to [Play Console](https://play.google.com/console/). Register a developer account if needed and complete the identity, contact and device verification tasks shown for your account. Choose the correct account type for the owner.
2. Select **Create app**, enter **Shake Lab**, select the default language matching your listing, **Game**, and your intended pricing. Accept the required declarations after reviewing them. Use the existing package `com.shakelab.app`; its first uploaded bundle establishes that identity. Do not upload the `.debug` app.
3. Keep this pilot on **Test and release → Testing → Internal testing**. Internal testing supports up to 100 testers and can start before the full store setup is complete. It does not require making this GitHub repository public. Internal testing and **Internal app sharing** are different features; use the testing track for this pilot. See [Google's testing instructions](https://support.google.com/googleplay/android-developer/answer/9845334?hl=en).
4. Record the account owner, upload-key custodian and recovery contact in a private release record using [the template](PLAY_RELEASE_RECORD.md). Review the console's outstanding app-content tasks. Describe the child audience honestly. For wider distribution, complete the target-audience/Families, content-rating, ads, data-safety and privacy-policy requirements using the actual app behavior. This build has no ads, purchases, login or data transmission; tilt readings are used locally. Do not change the stated audience to avoid Families review. [Families guidance](https://support.google.com/googleplay/android-developer/answer/9893335?hl=en).

Internal testing is not production eligibility. Some newer personal accounts need a separate closed test before production; follow the [account-specific requirements](https://support.google.com/googleplay/android-developer/answer/14151465). That is outside this family pilot.

## 2. Establish the upload key and Play App Signing

Have Google generate and hold the app-signing key through **Play App Signing** when preparing the first release. You hold a **separate upload key** to sign bundles. Review [the current enrollment instructions](https://support.google.com/googleplay/android-developer/answer/9842756?hl=en); UI labels may vary.

On a trusted maintainer machine, choose an absolute path **outside the checkout** for `UPLOAD_KEYSTORE` and a public certificate path for `TRUSTED_UPLOAD_CERT`. Set `UPLOAD_ALIAS=shake-upload`. If you already have this app's registered upload key, use it; do not generate a replacement. Otherwise the designated custodian runs:

```bash
# Bash; prompts request the passwords. Do not put passwords in arguments or history.
source scripts/env.sh
keytool -genkeypair -keystore "$UPLOAD_KEYSTORE" -storetype JKS \
  -alias "$UPLOAD_ALIAS" -keyalg RSA -keysize 3072 -validity 10000
keytool -exportcert -keystore "$UPLOAD_KEYSTORE" -alias "$UPLOAD_ALIAS" \
  -file "$TRUSTED_UPLOAD_CERT"
keytool -printcert -file "$TRUSTED_UPLOAD_CERT"
```

Back up the keystore encrypted with access limited to the custodians; store passwords separately in your password manager. Never use the debug key. Keep private keys out of Git, CI, caches and evidence. Record the public upload fingerprint independently. After enrollment, download the **app signing** public certificate from the console's **App integrity / App signing** page and record its SHA-256 separately. For this Android 16 pilot, use the app-signing certificate for Android 16 or lower if Play shows certificates for different OS versions. The upload certificate and delivered-APK certificate serve different roles.

## 3. Prepare the exact bundle

1. Review and merge this implementation. Fetch `origin/main` and tags; obtain the reviewed full commit SHA. Run the `Android APK` workflow and both API 35 and API 36 jobs in `Android emulator smoke` for that exact commit. Check their reports. Test Back, cutout/fullscreen controls, tilt, background/resume and offline launch on the physical pilot phone as well. The project already uses the platform Back callback on API 33+ and cutout insets; API 36 does not add an opt-out.
2. Confirm the highest code ever uploaded to this app in Play Console. **7 must exceed it**. For a completely new app, use 0 as the previous code. If code 7 is already used, raise the project code before review and repeat verification. Google requires [target API 36 for current phone submissions](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en); keep checking the policy before later releases.
3. Follow [the existing candidate and signing gate](RELEASE.md#candidate-verification-and-signing-gate). The version tag for this candidate is `v1.4.1`; tag only the reviewed commit. The gate requires a clean checkout, matching tag on fetched main, recent 45-check smoke evidence, an isolated release build and the independent review. Retain the successful API 35 and API 36 workflow evidence alongside the candidate. No production key is needed for the build stage.
4. In the separate signing process, load `SHAKE_SIGN_STORE_PASSWORD` and `SHAKE_SIGN_KEY_PASSWORD` from your password manager. Run `scripts/sign-candidate.py` as documented there, using your upload key and independently checked public upload certificate. Unset those password variables afterwards. Check `signed.json` and the SHA-256 of `release-signed.aab` immediately before upload. Upload that same file; do not rebuild it.

Unsigned CI bundles and locally debug-signed APKs are not upload candidates. If any gate fails, correct it and repeat. Keep release records outside Git.

## 4. Publish the baseline to the internal track

1. In **Internal testing → Testers**, create/select an email list and add the adult Google account used in Play Store on the pilot phone. Save it. If using a group, confirm the adult is a member.
2. In **Releases → Create new release**, finish Play App Signing enrollment if prompted, upload the verified `release-signed.aab`, and confirm the console shows `com.shakelab.app`, version `1.4.1`, code `7`. Use release notes such as “Android 16 compatibility; offline gameplay unchanged.” Resolve processing errors and review warnings before continuing.
3. Review the release and choose the console action to roll it out **to internal testing**. Record the track release identifier, bundle hash, code, commit and date. Wait for processing. The first opt-in link can take hours to become available. Nothing here authorizes a production rollout.
4. Copy the tester opt-in link from the **Testers** tab. On the phone, open it as the listed adult account, join the test, then follow its Play Store installation link. The app will not be discoverable through search during an internal-only test.
5. If the old debug **Shake Lab** still owns `com.shakelab.app`, first read [the migration warning](../README.md#переход-со-старой-отладочной-версии). Only after the Play release is available, the adult may manually remove that legacy install, accepting loss of its local data, and install from Play. **Shake Lab Debug** (`com.shakelab.app.debug`) can stay installed. No scripts remove either app.

Launch the Play build, try a full drink and Back, then turn on airplane mode and verify another launch and play session. Restore connectivity for update delivery.

## 5. Capture the baseline on the enrolled phone

Enable USB debugging and connect the phone. Use Bash, select its serial from `adb devices`, set `PLAY_APP_SHA256` from the independent Play Console app-signing certificate, and choose a new `PILOT_DIR` outside Git. Keep this directory private: its records include the device serial and installation time.

```bash
source scripts/env.sh
adb devices
python3 scripts/verify-play-install.py \
  --serial "$SERIAL" --app-sha256 "$PLAY_APP_SHA256" --expected-code 7 \
  --output "$PILOT_DIR/baseline.json"
```

The command only reads the phone and pulls installed base/split APKs to a temporary directory. It checks every APK against the trusted Play certificate, release-manifest policy, Play installer metadata and the intended code. It records hashes, signer, version and first-install time. It does not install, launch, clear data or modify the game. Do not run `smoke-emulator.py` against this install.

## 6. Prove an automatic upgrade with a second release

1. On the phone, open the game's Play Store details page, tap **More (⋮) → Enable auto update**. In Play Store **Profile → Settings → Network preferences → Auto-update apps**, allow your chosen network, usually Wi-Fi. [Google's auto-update instructions](https://support.google.com/googleplay/answer/113412?hl=en).
2. Prepare a second reviewed release, for example **1.4.2 / code 8**, after checking Play's highest code again. Repeat all review, smoke, candidate and signing gates on its own commit/tag. Upload and roll it out to the **same internal track** and tester group. Retain the baseline record. Do not uninstall, clear data, sideload, or press **Update** while observing automatic delivery.
3. Leave the eligible phone online with enough storage, connected to Wi-Fi and power, with the game closed. Play controls timing. Record when the new track release became available and when the device changed. If you manually update to diagnose eligibility, record that as **manual delivery** and repeat the automatic test with another higher code.
4. After delivery, capture the installed update:

```bash
python3 scripts/verify-play-install.py \
  --serial "$SERIAL" --app-sha256 "$PLAY_APP_SHA256" --expected-code 8 \
  --baseline "$PILOT_DIR/baseline.json" --output "$PILOT_DIR/updated.json"
```

The comparison requires the same device, package, signer and first-install time and a strictly higher code. This establishes an observed upgrade without reinstalling; it cannot establish that nobody pressed Update. Record the adult's observation separately in [the release record](PLAY_RELEASE_RECORD.md), along with track eligibility and auto-update settings. The script deliberately leaves `automaticUpdate` unconfirmed. Endpoint checks alone do not prove data preservation; observe any relevant existing app files/settings separately. Shake Lab currently starts a new drink after process restart and does not persist recipes.

5. Launch the updated release offline and repeat a drink, tilt, refill and pause/resume. While offline or with auto-update disabled, the installed game must remain playable with no update notice or blocked startup. For those negative cases, observe an older installed baseline while a newer release is eligible; do not claim them tested after the update has already arrived. No child-facing update prompt or app-triggered restart should appear during pouring, mixing, drinking or backgrounding.
6. If delivery is delayed, check the opted-in Play account, release availability, version code, track eligibility, network/storage and update preferences. Record **pending**, not passed. If the release is bad, stop further distribution where the console permits, then issue a corrected release with a higher code using [the recovery procedure](RELEASE.md#stop-and-recover-a-rollout). Never clear data or try to downgrade the installed app.

F is complete only after the actual Play-delivered N → N+1 upgrade, independent signer checks, adult auto-update observation and offline/gameplay checks are recorded. The repository implementation alone does not complete the device pilot.
