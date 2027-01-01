"""Cold-boot UI errors must be retried without accepting a stale screen."""
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ui_dump import fresh_hierarchy


class FreshHierarchy(unittest.TestCase):
    def test_transient_missing_file_then_fresh_screen(self):
        commands = []
        dumps = 0

        def adb(*command):
            nonlocal dumps
            commands.append(command)
            if command[:2] == ("shell", "uiautomator"):
                dumps += 1
            if command[0] == "exec-out":
                return b"cat: No such file" if dumps == 1 else b'<hierarchy><node text="ready"/></hierarchy>'
            return b""

        sleep = Mock()
        self.assertEqual(fresh_hierarchy(adb, sleep).find("node").get("text"), "ready")
        self.assertEqual(commands[0], ("shell", "rm", "-f", "/sdcard/shake-ui.xml"))
        self.assertEqual(commands[3], commands[0])
        sleep.assert_called_once_with(.5)

    def test_dump_failure_retries_before_reading(self):
        adb = Mock(side_effect=[b"", subprocess.CalledProcessError(1, "uiautomator"),
                                b"", b"", b'<hierarchy><node/></hierarchy>'])
        self.assertEqual(fresh_hierarchy(adb, Mock()).tag, "hierarchy")
        self.assertEqual(adb.call_count, 5)

    def test_persistent_empty_tree_is_a_failure(self):
        adb = Mock(return_value=b'<hierarchy/>')
        sleep = Mock()
        with self.assertRaisesRegex(RuntimeError, "after 3 attempts"):
            fresh_hierarchy(adb, sleep, attempts=3)
        self.assertEqual(adb.call_count, 9)
        self.assertEqual(sleep.call_count, 2)


if __name__ == "__main__":
    unittest.main()
