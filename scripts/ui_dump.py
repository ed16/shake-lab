"""Read a fresh UI hierarchy, allowing bounded cold-start readiness retries."""
import subprocess
import xml.etree.ElementTree as ET


def fresh_hierarchy(adb, sleep, attempts=5):
    last_error = None
    for attempt in range(attempts):
        try:
            # A failed uiautomator dump must never reuse the previous screen's file.
            adb("shell", "rm", "-f", "/sdcard/shake-ui.xml")
            adb("shell", "uiautomator", "dump", "/sdcard/shake-ui.xml")
            root = ET.fromstring(adb("exec-out", "cat", "/sdcard/shake-ui.xml"))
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
