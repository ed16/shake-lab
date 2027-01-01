# Shake Lab updates with Obtainium

Obtainium can install updates from the public GitHub releases on an authorized family phone.

## Release source

Use this repository URL in Obtainium:

```text
https://github.com/ed16/shake-lab
```

Published assets include a signed family APK, `SHA256SUMS` and `release.json`. [The 1.4.4 release record](RELEASE_1.4.4.md) documents the confirmed Obtainium installation of 1.4.3 on the family Pixel 9. Unattended updating through Obtainium remains unverified.

## Set up the phone

1. Install Obtainium from its [official project releases](https://github.com/ImranR98/Obtainium/releases).
2. Open **Add app**, enter the repository URL above and use the GitHub source. Allow installation from Obtainium when Android asks.
3. Enable **Include prereleases**, since this is a family pilot. Leave Track-Only disabled. If an APK filter is needed, use `^shake-lab-.*-family\.apk$` so one family APK is selected per release. Do not select debug APKs or transient Actions artifacts. Obtainium supports GitHub release sources and APK filtering; see [its source settings](https://wiki.obtainium.imranr.dev/sources/).
4. In the app's expected signing-certificate hashes setting, pin this registered SHA-256 (without spaces):

```text
1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59
```

5. In Obtainium settings, choose the background check interval and enable **Enable background silent installs**. Allow **Check and update** under the desired network/charging conditions. Keep Shake Lab eligible for background updates. Interface labels can vary by Obtainium version.

If another installer supplied the existing APK, approve the next higher-code release manually in Obtainium to establish its installer role. Keep the existing installation and app data. Background installation depends on device settings and eligibility. [Obtainium’s background-install requirements](https://wiki.obtainium.imranr.dev/app_tracking/#silent-installation).

## Verify background delivery

Leave Obtainium enabled for a subsequent higher-code release. Record the version code, certificate, first-install time and app data before and after the installation. Verify that the updated app opens offline and record whether installation happened unattended or required approval.

Git pushes run CI but do not publish release APKs. Signing still happens locally with the registered key; no private key is uploaded to GitHub. Do not modify or replace a published version's APK: issue a corrected release with a higher code. Keep one signed family APK asset per release so Obtainium can select it without asking.
