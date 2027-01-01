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
