# Shake Lab updates with Obtainium

The selected free update path is **public GitHub APK releases plus Obtainium** on the authorized family phone. Android Developer Console registration remains `com.shakelab.family.ed16`; it authorizes the device, while Obtainium checks and installs eligible updates. The published 1.4.3 family prerelease adds a separately enabled in-app updater and network/install permissions; the earlier 1.4.1/1.4.2 APKs had no in-app updater. No account is added to the game.

## Release source

Use this repository URL in Obtainium:

```text
https://github.com/ed16/shake-lab
```

The owner chose to make the existing repository public on 1 January 2027, including its source and history, rather than create a separate APK-only repository. Public release assets contain the signed family APK, `SHA256SUMS` and a small `release.json` with public version/signing metadata. Keystores, passwords, local candidate directories and build logs are not release assets.

Version **1.4.1 / code 7** is the family-pilot baseline: the same signed APK installed through Telegram and reported working on Pixel 9. It is published as a **prerelease**, not a production release. The user confirmed the requested offline/play/tilt/Back/pause checks. Exact-commit API 35/36 automated smoke, an independently inspected on-device identity and a no-clear N → N+1 upgrade remain pending. The signed candidate's original test-only receipt remains unchanged.

Version **1.4.2 / code 8** is now [published](https://github.com/ed16/shake-lab/releases/tag/v1.4.2) with the same package/key. Its [release record](RELEASE_1.4.2.md) confirms all 45 gameplay checks on both APIs and a signed no-clear emulator upgrade. Obtainium can offer this higher-code update; physical-phone delivery is still pending observation.

Version **1.4.3 / code 9** is now [published](https://github.com/ed16/shake-lab/releases/tag/v1.4.3) as a family-pilot prerelease. It adds a separately enabled in-app updater; Obtainium supplies this baseline. [Verification and limitations](RELEASE_1.4.3.md) distinguish the passed CI/emulator checks from the still-unobserved phone delivery and self-update. The game now has network/install permissions in release; its updater is off by default. Keep **Include prereleases** enabled to receive this APK.

Version **1.4.4 / code 10** is [published](https://github.com/ed16/shake-lab/releases/tag/v1.4.4) for the in-app self-update trial from 1.4.3. All 45 gameplay checks passed on the single Android 17/API 37 target. Physical inspection confirmed delivery of 1.4.3 by Obtainium; the owner then removed Obtainium, so the pending self-update trial has installer attribution `null`. See [the full test record](RELEASE_1.4.4.md); publication alone does not establish self-update success.

## Set up the phone

1. Install Obtainium from its [official project releases](https://github.com/ImranR98/Obtainium/releases).
2. Open **Add app**, enter the repository URL above and use the GitHub source. Allow installation from Obtainium when Android asks.
3. Enable **Include prereleases**, since this is a family pilot. Leave Track-Only disabled. If an APK filter is needed, use `^shake-lab-.*-family\.apk$` so one family APK is selected per release. Do not select debug APKs or transient Actions artifacts. Obtainium supports GitHub release sources and APK filtering; see [its source settings](https://wiki.obtainium.imranr.dev/sources/).
4. In the app's expected signing-certificate hashes setting, pin this registered SHA-256 (without spaces):

```text
1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59
```

5. In Obtainium settings, choose the background check interval and enable **Enable background silent installs**. Allow **Check and update** under the desired network/charging conditions. Keep Shake Lab eligible for background updates. Interface labels can vary by Obtainium version.

The current installation came from Telegram. Obtainium's System installer requires the installed app to have been installed by Obtainium before silent updates are eligible. Approve an Obtainium installation/update manually first; if it sees 1.4.1 as already installed, track it and approve the next higher-code release through Obtainium. Do not uninstall or clear data to change the installer. Android 12+, a recent target SDK, background-install settings and a single selected APK are also required. Background delivery is best-effort and may be delayed. [Obtainium's background-install requirements](https://wiki.obtainium.imranr.dev/app_tracking/#silent-installation).

## Prove automatic delivery

The published baseline alone does not demonstrate automatic updating. The reviewed 1.4.2 / code 8 update has been tested, signed and published. Refresh Obtainium to find it; retain the existing installation and verify the resulting version. Perform the first Obtainium update manually if needed to establish its installer role. A later higher-code release can be used to observe unattended updating. Record the before/after codes, certificate, first-install time, app data and offline behavior. Record actual automatic delivery separately from a manual update or update notification.

Git pushes run CI but do not publish release APKs. Signing still happens locally with the registered key; no private key is uploaded to GitHub. Do not modify or replace a published version's APK: issue a corrected release with a higher code. Keep one signed family APK asset per release so Obtainium can select it without asking.
