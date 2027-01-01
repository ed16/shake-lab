"""Cold-boot UI errors must be retried without accepting a stale screen."""
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ui_dump import fresh_hierarchy, startup_hierarchy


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
        self.assertEqual(fresh_hierarchy(adb, sleep, mode="legacy").find("node").get("text"), "ready")
        self.assertEqual(commands[0], ("shell", "rm", "-f", "/sdcard/shake-ui.xml"))
        self.assertEqual(commands[3], commands[0])
        sleep.assert_called_once_with(.5)

    def test_dump_failure_retries_before_reading(self):
        adb = Mock(side_effect=[subprocess.CalledProcessError(1, "uiautomator"),
                                b'<hierarchy><node/></hierarchy>'])
        self.assertEqual(fresh_hierarchy(adb, Mock()).tag, "hierarchy")
        self.assertEqual(adb.call_count, 2)
        command = adb.call_args.args
        self.assertEqual(command[:2], ("shell", "-T"))
        self.assertIn("mktemp ", command[2])
        self.assertIn('&& cat "$file"', command[2])

    def test_persistent_empty_tree_is_a_failure(self):
        adb = Mock(return_value=b'<hierarchy/>')
        sleep = Mock()
        with self.assertRaisesRegex(RuntimeError, "after 3 attempts"):
            fresh_hierarchy(adb, sleep, attempts=3)
        self.assertEqual(adb.call_count, 3)
        self.assertEqual(sleep.call_count, 2)

    def test_instrumented_reader_retries_an_empty_snapshot(self):
        adb = Mock()
        read = Mock(side_effect=[b"<hierarchy/>", b'<hierarchy><node text="ready"/></hierarchy>'])
        sleep = Mock()
        tree = fresh_hierarchy(adb, sleep, mode="instrumented", read=read)
        self.assertEqual(tree.find("node").get("text"), "ready")
        self.assertEqual(read.call_count, 2)
        sleep.assert_called_once_with(.5)
        adb.assert_not_called()

    def test_delayed_fullscreen_tip_is_dismissed_before_game_checks(self):
        read = Mock(side_effect=["loading", "fullscreen-tip", "game"])
        tap = Mock()

        def find(label, tree):
            if label == "Got it" and tree == "fullscreen-tip":
                return ({}, [1, 2, 3, 4])
            return ({}, [0, 0, 1, 1]) if label == "Выбрать стакан" and tree == "game" else None

        self.assertEqual(startup_hierarchy(read, find, tap, Mock()), "game")
        self.assertEqual(read.call_count, 3)
        tap.assert_called_once_with([1, 2, 3, 4])

    def test_unresolved_startup_still_fails(self):
        with self.assertRaises(RuntimeError):
            startup_hierarchy(Mock(return_value="loading"), Mock(return_value=None), Mock(), Mock(), attempts=2)


if __name__ == "__main__":
    unittest.main()
