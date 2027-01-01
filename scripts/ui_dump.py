"""Read a fresh UI hierarchy, allowing bounded cold-start readiness retries."""
import subprocess
import xml.etree.ElementTree as ET


def fresh_hierarchy(adb, sleep, attempts=5, *, mode="single"):
    last_error = None
    for attempt in range(attempts):
        try:
            if mode == "legacy":
                adb("shell", "rm", "-f", "/sdcard/shake-ui.xml")
                adb("shell", "uiautomator", "dump", "/sdcard/shake-ui.xml")
                xml = adb("exec-out", "cat", "/sdcard/shake-ui.xml")
            else:
                # Each attempt owns its file. Only XML reaches stdout, even if the
                # dumper prints normal status text or Android is still starting.
                xml = adb("shell", "-T",
                          'file=$(mktemp /data/local/tmp/shake-ui.XXXXXX) || exit 1; '
                          'trap \'rm -f "$file"\' EXIT; '
                          'uiautomator dump "$file" >/dev/null && cat "$file"')
            root = ET.fromstring(xml)
            if root.tag != "hierarchy" or root.find("node") is None:
                raise ET.ParseError("UI hierarchy is not ready")
            return root
        except (ET.ParseError, subprocess.CalledProcessError) as error:
            last_error = error
            if attempt + 1 < attempts:
                sleep(.5)
    raise RuntimeError(f"No fresh UI hierarchy after {attempts} attempts") from last_error


def startup_hierarchy(read, find, tap, sleep, attempts=8):
    """Wait for the game, dismissing Android's delayed first-use fullscreen tip."""
    for _ in range(attempts):
        tree = read()
        tip = next((target for label in ["Got it", "Понятно", "ОК", "OK"]
                    if (target := find(label=label, tree=tree))), None)
        if tip:
            tap(tip[1])
        elif find(label="Выбрать стакан", tree=tree):
            return tree
        sleep(.5)
    raise RuntimeError("Game preparation UI did not appear after fullscreen-tip handling")
