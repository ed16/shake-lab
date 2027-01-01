"""Read a fresh UI hierarchy, allowing bounded cold-start readiness retries."""
from contextlib import contextmanager
import shlex
import subprocess
import uuid
import xml.etree.ElementTree as ET


@contextmanager
def instrumented_reader(adb, adb_command, package, output):
    """Request snapshots through an isolated directory in the debug app's cache."""
    session = f"smoke-hierarchy-{uuid.uuid4().hex}"
    directory = f"cache/{session}"

    def app_shell(command):
        return adb("shell", "-T", f"run-as {package} sh -c {shlex.quote(command)}")

    app_shell(f"mkdir -p {directory}")
    process = None
    try:
        with output.open("w") as log:
            process = subprocess.Popen(
                [*adb_command, "shell", "am", "instrument", "-w", "-e", "session", session,
                 f"{package}.test/com.shakelab.app.SmokeHierarchy"],
                stdout=log, stderr=subprocess.STDOUT,
            )

        try:
            app_shell(f"cd {directory} || exit 1; "
                      "for i in $(seq 1 200); do [ ! -f ready ] || exit 0; sleep 0.05; done; exit 1")
        except subprocess.CalledProcessError as error:
            raise RuntimeError("Instrumentation did not start; see instrumentation.log") from error

        def read():
            try:
                return app_shell(
                    f"cd {directory} && touch request || exit 1; "
                    "for i in $(seq 1 200); do "
                    "if [ -f response ]; then cat response && rm response; exit $?; fi; "
                    "sleep 0.05; done; exit 1"
                )
            except subprocess.CalledProcessError as error:
                raise RuntimeError("Instrumentation did not return a snapshot; see instrumentation.log") from error

        yield read
    finally:
        if process is not None:
            try:
                # This cleanup has its own timeout, even after the suite deadline.
                subprocess.run([*adb_command, "shell", "run-as", package, "touch", f"{directory}/stop"],
                               timeout=5, check=False)
                process.wait(timeout=5)
            except (OSError, subprocess.TimeoutExpired):
                process.kill()
                process.wait(timeout=5)
        subprocess.run([*adb_command, "shell", "run-as", package, "rm", "-rf", directory],
                       timeout=5, check=False)


def fresh_hierarchy(adb, sleep, attempts=5, *, mode="single", read=None):
    last_error = None
    for attempt in range(attempts):
        try:
            if read is not None:
                xml = read()
            elif mode == "legacy":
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
