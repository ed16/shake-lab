#!/usr/bin/env python3
"""Picture-first UI, liquid and sensor checks on a disposable emulator. Clears app data."""
import argparse
from contextlib import ExitStack
import hashlib
from datetime import datetime, timezone
import json
from pathlib import Path
import re
import subprocess
import struct
import sys
import tempfile
import time

from apk import DEFAULT_APK, ROOT, SDK, debug_apk
from smoke_evidence import REQUIRED_SCENARIOS
from ui_dump import fresh_hierarchy, instrumented_reader, startup_hierarchy


if not __debug__:
    sys.exit("Run without Python optimization so all checks are active.")
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("serial")
parser.add_argument("--apk", type=Path, default=DEFAULT_APK)
parser.add_argument("--clear-debug-data", action="store_true", required=True)
parser.add_argument("--output", type=Path, help="New output directory; existing directories are refused")
parser.add_argument("--ui-dump", choices=("single", "legacy", "instrumented"), default="single")
args = parser.parse_args()
SERIAL = args.serial
if not re.fullmatch(r"emulator-[0-9]+", SERIAL):
    sys.exit("Only an explicit emulator serial is allowed.")
ADB = SDK / "platform-tools/adb"
ADB_COMMAND = [ADB, "-s", SERIAL]
if args.output:
    ARTIFACTS = args.output.resolve()
    ARTIFACTS.mkdir(parents=True, exist_ok=False)
else:
    (ROOT / "artifacts").mkdir(exist_ok=True)
    ARTIFACTS = Path(tempfile.mkdtemp(prefix="smoke-", dir=ROOT / "artifacts"))
STARTED = time.monotonic()
DEADLINE = STARTED + 600
STARTED_AT = datetime.now(timezone.utc).isoformat()
passed = []
adb_calls = 0
adb_seconds = 0.0
ui_dumps = 0
ui_dump_seconds = 0.0
read_hierarchy = None


def adb(*args):
    global adb_calls, adb_seconds
    started = time.monotonic()
    adb_calls += 1
    try:
        return subprocess.check_output([*ADB_COMMAND, *args], timeout=max(.1, min(35, DEADLINE - time.monotonic())))
    finally:
        adb_seconds += time.monotonic() - started


def sleep(seconds):
    if time.monotonic() + seconds > DEADLINE:
        raise TimeoutError("Smoke suite exceeded its 10-minute deadline")
    time.sleep(seconds)


def wait_until(predicate, name, timeout=12):
    """Return the first observation, with None indicating the UI is still settling."""
    end = min(DEADLINE, time.monotonic() + timeout)
    while time.monotonic() < end:
        value = predicate()
        if value is not None:
            return value
        sleep(.25)
    raise AssertionError("Timed out: " + name)


def dump():
    global ui_dumps, ui_dump_seconds
    ui_dumps += 1
    started = time.monotonic()
    try:
        return fresh_hierarchy(adb, sleep, mode=args.ui_dump, read=read_hierarchy)
    finally:
        ui_dump_seconds += time.monotonic() - started


def find(label=None, contains=None, tree=None):
    for node in (tree if tree is not None else dump()).iter("node"):
        attrs = node.attrib
        values = [attrs.get("text", ""), attrs.get("content-desc", "")]
        if label is not None and not any(label.casefold() == value.casefold() for value in values):
            continue
        if contains is not None and not any(contains in value for value in values):
            continue
        box = [int(v) for v in re.findall(r"-?\d+", attrs.get("bounds", ""))]
        if len(box) == 4 and box[2] > box[0] and box[3] > box[1]:
            return attrs, box
    return None


def tap(box):
    x1, y1, x2, y2 = box
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    sleep(.12)


def click(label, tree=None):
    target = find(label=label, tree=tree)
    assert target, label
    tap(target[1])


def check(condition, scenario, name):
    assert condition, name
    assert scenario in REQUIRED_SCENARIOS and scenario not in passed, scenario
    passed.append(scenario)
    print(f"PASS [{scenario}]: {name}", flush=True)


def screenshot(name):
    (ARTIFACTS / name).write_bytes(adb("exec-out", "screencap", "-p"))


def fullness(tree=None):
    target = find(contains="Коктейль готов, осталось", tree=tree)
    assert target, "Не найдено описание готового коктейля"
    return int(re.search(r"(\d+) процентов", target[0]["content-desc"]).group(1))


def food_count(tree):
    target = find(contains="плавающих кусочков:", tree=tree)
    assert target, "Не найдено описание кусочков"
    return int(re.search(r"плавающих кусочков: (\d+)", target[0]["content-desc"]).group(1))


def acceleration(value):
    output = adb("emu", "sensor", "set", "acceleration", value).decode()
    assert "OK" in output, output


def ordered_liquid_colors(raw):
    width, height, pixel_format = struct.unpack_from("<III", raw)
    assert pixel_format == 1
    start = len(raw) - width * height * 4
    # Floating fruit can obscure the blue layer in any one column.
    columns = range(40, 71, 5)
    matches = sum(layered_column(raw, start, width, height, width * percent // 100)
                  for percent in columns)
    return matches > len(columns) // 2


def layered_column(raw, start, width, height, x):
    rows = {"milk": [], "orange": [], "blue": []}
    colors = {"milk": (243, 232, 215), "orange": (255, 188, 66), "blue": (54, 188, 235)}
    for y in range(int(height * .10), int(height * .74)):
        index = start + (y * width + x) * 4
        pixel = raw[index:index + 3]
        for name, color in colors.items():
            if sum(abs(a - b) for a, b in zip(pixel, color)) < 12:
                rows[name].append(y)
    return all(len(values) > 20 for values in rows.values()) and (
        sum(rows["blue"]) / len(rows["blue"]) < sum(rows["orange"]) / len(rows["orange"]) < sum(rows["milk"]) / len(rows["milk"]))


def opaque_liquid_across_screen(raw):
    width, height, pixel_format = struct.unpack_from("<III", raw)
    assert pixel_format == 1, pixel_format  # RGBA_8888
    start = len(raw) - width * height * 4
    background = (255, 246, 232)
    for fraction in [.05, .5, .95]:
        position = start + (int(height * .6) * width + int(width * fraction)) * 4
        rgb = raw[position:position + 3]
        if sum(abs(a - b) for a, b in zip(rgb, background)) < 40:
            return False
    return True


def carousel_swipe(tree, forward=True):
    target = find(contains="Карусель:", tree=tree)
    assert target, "Не найдена карусель"
    x1, y1, x2, y2 = target[1]
    # Overlap successive views and avoid a fast fling skipping whole cards.
    middle, distance = (x1 + x2) // 2, int((x2 - x1) * .28)
    left, right, y = middle - distance, middle + distance, (y1 + y2) // 2
    start, end = (right, left) if forward else (left, right)
    adb("shell", "input", "swipe", str(start), str(y), str(end), str(y), "700")
    sleep(.3)


def reveal(label):
    forward, previous = True, None
    for _ in range(24):
        tree = dump()
        carousel = find(contains="Карусель:", tree=tree)
        assert carousel, "Не найдена карусель"
        target = find(label=label, tree=tree)
        visible_width = 0 if not target else min(target[1][2], carousel[1][2]) - max(target[1][0], carousel[1][0])
        if target and visible_width > (carousel[1][3] - carousel[1][1]) * .65:
            tap(target[1])
            return
        if target:
            forward = (target[1][0] + target[1][2]) > (carousel[1][0] + carousel[1][2])
        signature = tuple((n.attrib.get("content-desc", ""), n.attrib.get("bounds", "")) for n in tree.iter("node")
                          if n.attrib.get("class") == "android.widget.Button" and n.attrib.get("bounds") != "[0,0][0,0]")
        if signature == previous:
            forward = not forward
        previous = signature
        carousel_swipe(tree, forward)
    raise AssertionError("Элемент не найден после прокрутки: " + label)


def world_description(tree):
    target = find(contains="плавающих кусочков:", tree=tree)
    assert target
    return target[0]["content-desc"]


def prepare_device():
    if adb("shell", "getprop", "ro.kernel.qemu").strip() != b"1":
        sys.exit("Expected an Android emulator.")
    result["api"] = int(adb("shell", "getprop", "ro.build.version.sdk").strip())
    if result["api"] != 37:
        raise ValueError("Gameplay checks require Android 17 / API 37.")
    user = adb("shell", "am", "get-current-user").decode().strip()
    if not user.isdecimal():
        sys.exit("Unknown Android user.")
    paths = adb("shell", "pm", "path", "--user", user, APK.package).decode().splitlines()
    if len(paths) != 1 or not re.fullmatch(r"package:/data/app/[A-Za-z0-9_./=~+-]+/base.apk", paths[0]):
        sys.exit("Expected one installed debug APK.")
    installed = adb("exec-out", "cat", paths[0][len("package:"):])
    if installed != args.apk.read_bytes():
        sys.exit("Installed APK differs from the selected debug build.")
    adb("logcat", "-b", "crash", "-c")
    if adb("shell", "pm", "clear", "--user", user, APK.package).strip() != b"Success":
        sys.exit("Could not clear the selected debug installation.")


def run():
    upright = "0:9.81:0"
    flat = "0:0:9.81"
    tilted = "-9.81:0:0"
    title = "Название коктейля: Клубничное море"
    mix_label = "Смешать и пить"
    strawberry = "Добавить: Клубника"
    blue = "Добавить: Блю кюрасао"
    umbrella = "Добавить зонтик"
    straw = "Трубочка: Розовая"
    shape = "Форма: Круглый стакан"

    acceleration(upright)
    adb("shell", "am", "start", "-n", APK.component)
    sleep(1)
    tree = startup_hierarchy(dump, find, tap, sleep)
    categories = ["Выбрать стакан", "Жидкости и соки", "Фрукты и ягоды", "Мороженое и добавки",
                  "Сладости", "Трубочки и зонтик", "Наклейки на стакан"]
    rail = [find(label=label, tree=tree) for label in categories]
    carousel = find(contains="Карусель:", tree=tree)
    mixer = find(label=mix_label, tree=tree)
    assert all(rail) and len({item[1][0] for item in rail}) == 1, "Категории слева"
    assert carousel and carousel[1][1] > rail[-1][1][3], "Положение карусели"
    assert mixer and mixer[0]["enabled"] == "false", "Миксер включён при пустом старте"
    assert not any(re.search(r"[А-Яа-яЁёA-Za-z]", n.get("text", "")) for n in tree.iter("node")), "Текст на экране приготовления"
    check(find(contains="Пустой стакан для коктейля", tree=tree) and food_count(tree) == 0,
          "startup", "Пустой стакан, пиктограммы и карусель готовы к игре")

    initial_card = find(label=strawberry, tree=tree)
    assert initial_card, strawberry
    # A cold API 37 emulator can expose the UI before it accepts the first drag.
    for attempt in range(3):
        carousel_swipe(tree)
        tree = dump()
        result["firstSwipeAttempts"] = attempt + 1
        assert food_count(tree) == 0, "Свайп добавил ингредиент"
        card = find(label=strawberry, tree=tree)
        moved = card is None or card[1] != initial_card[1]
        if moved:
            break
    check(moved, "carousel_swipe",
          "Свайп прокручивает карусель без добавления ингредиента")
    carousel_swipe(tree, forward=False)
    reveal(strawberry)

    def fruit_arrived():
        tree = dump()
        return tree if food_count(tree) > 0 else None

    tree = wait_until(fruit_arrived, "Фрукты не появились в стакане")
    assert "жидкости: 0 процентов" in world_description(tree), "Фрукты добавили жидкость"
    assert find(label=mix_label, tree=tree)[0]["enabled"] == "false", "Фрукты включили миксер без жидкости"

    click("Трубочки и зонтик", tree=tree)
    reveal(umbrella)
    reveal(straw)
    click("Наклейки на стакан")
    reveal("Наклейка: Звезда")
    click("Выбрать стакан")
    reveal(shape)
    tree = dump()
    selected_shape = find(label=shape, tree=tree)
    decorations = ("наклеек: 1", "трубочка: Розовая", "зонтик: есть")
    assert selected_shape and selected_shape[0]["selected"] == "true", shape
    description = world_description(tree)
    check(all(value in description for value in decorations), "decorations",
          "Новая форма стакана сохраняет трубочку, зонтик и наклейку")

    click("Жидкости и соки", tree=tree)
    reveal("Добавить: Молоко")
    reveal("Добавить: Апельсиновый сок")
    reveal(blue)
    sleep(2)
    raw = adb("exec-out", "screencap")
    assert ordered_liquid_colors(raw), "Молоко, сок и сироп не образовали три слоя"
    tree = dump()
    before_mix = food_count(tree)
    assert before_mix > 0 and not find(contains="Название коктейля:", tree=tree), "Рецепт до смешивания"
    mixer = find(label=mix_label, tree=tree)
    check(mixer and mixer[0]["enabled"] == "true" and find(contains="Карусель:", tree=tree),
          "prepared_recipe", "Фрукты и слои жидкости на месте, миксер доступен")
    screenshot("layered-recipe.png")

    blue_card = find(label=blue, tree=tree)
    assert blue_card, blue
    # Two pours keep the queue visible long enough for the shell hierarchy reader.
    tap(blue_card[1])
    tap(blue_card[1])
    tap(mixer[1])
    assert find(label="Доливаем жидкости"), "Миксер не дождался очереди наливания"

    def ready_recipe():
        tree = dump()
        if find(label=title, tree=tree) and fullness(tree) == 100:
            return tree
        return None

    tree = wait_until(ready_recipe, "Очередь наливания и смешивание")
    check(food_count(tree) == before_mix, "queued_mix",
          "После очереди миксер смешивает рецепт, показывает название и сохраняет кусочки")

    def fullscreen_mixed():
        raw = adb("exec-out", "screencap")
        if opaque_liquid_across_screen(raw) and not ordered_liquid_colors(raw):
            return True
        return None

    check(wait_until(fullscreen_mixed, "Полноэкранный смешанный напиток", timeout=5)
          and not find(contains="Карусель:", tree=tree), "fullscreen_drink",
          "Смешанный напиток занимает весь экран, карусель скрыта")
    screenshot("fullscreen-drink.png")

    right = find(label="Удерживать: наклон вправо", tree=tree)
    assert right, "Кнопка экранного наклона"
    x1, y1, x2, y2 = right[1]
    x, y = str((x1 + x2) // 2), str((y1 + y2) // 2)
    adb("shell", "input", "swipe", x, y, x, y, "6200")
    tree = dump()
    assert find(label="Стакан пуст", tree=tree) and not find(contains="Название коктейля:", tree=tree), "Напиток не выпит"
    acceleration(flat)
    # Let the gravity filter settle before refilling, so READY never sees the previous upright pose.
    sleep(1)
    click("Ещё стакан", tree=tree)
    sleep(2)
    tree = dump()
    check(fullness(tree) == 100 and food_count(tree) > 0 and find(label=title, tree=tree),
          "drink_and_refill", "Экранный наклон опустошает стакан, повтор восстанавливает рецепт")

    acceleration(upright)
    sleep(1.5)
    acceleration(tilted)
    sleep(1.7)
    acceleration(upright)
    sleep(2)
    partial = fullness()
    assert 0 < partial < 100, "Физический наклон не расходует жидкость"
    sleep(1)
    tree = dump()
    assert fullness(tree) == partial and find(label=title, tree=tree), "Вертикальный стакан продолжает пить"
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    acceleration(tilted)
    sleep(2)
    acceleration(upright)
    adb("shell", "am", "start", "-f", "0x10200000", "-a", "android.intent.action.MAIN",
        "-c", "android.intent.category.LAUNCHER", "-n", APK.component)
    sleep(1)
    assert fullness() == partial, "Напиток изменился в фоне"
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    tree = dump()
    assert find(contains="Карусель:", tree=tree) and food_count(tree) == 0, "Кнопка назад не открыла пустой стакан"
    description = world_description(tree)
    check(all(value in description for value in decorations), "sensor_and_lifecycle",
          "Датчик управляет питьём, фон ставит игру на паузу, кнопка назад сохраняет украшения")

    crashes = adb("logcat", "-d", "-b", "crash").decode()
    check(not re.search(r"Process: " + re.escape(APK.package) + r"(?=,|\s|$)", crashes),
          "app_stability", "Падений приложения нет")
    assert set(passed) == REQUIRED_SCENARIOS, "Не все сценарии выполнены"


result = {"status": "failed", "passed": passed, "serial": SERIAL,
          "startedAt": STARTED_AT, "suiteSha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest()}
try:
    APK = debug_apk(args.apk)
    result.update(version=APK.version, package=APK.package, versionCode=APK.code,
                  apkSha256=hashlib.sha256(args.apk.read_bytes()).hexdigest(),
                  commit=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True, timeout=10).strip(),
                  trackedClean=not subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], cwd=ROOT, timeout=10).strip())
    prepare_device()
    with ExitStack() as resources:
        if args.ui_dump == "instrumented":
            read_hierarchy = resources.enter_context(
                instrumented_reader(adb, ADB_COMMAND, APK.package, ARTIFACTS / "instrumentation.log")
            )
        run()
    result["status"] = "passed"
except BaseException as error:
    result["error"] = str(error)
    # Each command is bounded independently even after the suite deadline.
    for name, command in [
        ("failure.png", ["exec-out", "screencap", "-p"]),
        ("failure-logcat.txt", ["logcat", "-d", "-t", "1000"]),
    ]:
        try:
            data = subprocess.check_output([ADB, "-s", SERIAL, *command], timeout=10)
            (ARTIFACTS / name).write_bytes(data)
        except (OSError, subprocess.SubprocessError) as capture_error:
            result.setdefault("captureErrors", []).append(str(capture_error))
    raise
finally:
    result["durationSeconds"] = round(time.monotonic() - STARTED, 2)
    result["timing"] = {"adbCalls": adb_calls, "adbSeconds": round(adb_seconds, 2), "uiDumps": ui_dumps,
                        "uiDumpMode": args.ui_dump, "uiDumpSeconds": round(ui_dump_seconds, 2)}
    (ARTIFACTS / "smoke-results.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print(f"Smoke evidence: {ARTIFACTS}", flush=True)
