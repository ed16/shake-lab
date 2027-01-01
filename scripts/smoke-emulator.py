#!/usr/bin/env python3
"""Picture-first UI, liquid and sensor checks on a disposable emulator. Clears app data."""
import argparse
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
from ui_dump import fresh_hierarchy, startup_hierarchy


if not __debug__:
    sys.exit("Run without Python optimization so all checks are active.")
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("serial")
parser.add_argument("--apk", type=Path, default=DEFAULT_APK)
parser.add_argument("--clear-debug-data", action="store_true", required=True)
parser.add_argument("--output", type=Path, help="New output directory; existing directories are refused")
parser.add_argument("--ui-dump", choices=("single", "legacy"), default="single")
args = parser.parse_args()
SERIAL = args.serial
if not re.fullmatch(r"emulator-[0-9]+", SERIAL):
    sys.exit("Only an explicit emulator serial is allowed.")
ADB = SDK / "platform-tools/adb"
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


def adb(*args):
    global adb_calls, adb_seconds
    started = time.monotonic()
    adb_calls += 1
    try:
        return subprocess.check_output([ADB, "-s", SERIAL, *args], timeout=max(.1, min(35, DEADLINE - time.monotonic())))
    finally:
        adb_seconds += time.monotonic() - started


def sleep(seconds):
    if time.monotonic() + seconds > DEADLINE:
        raise TimeoutError("Smoke suite exceeded its 10-minute deadline")
    time.sleep(seconds)


def wait_until(predicate, name, timeout=12):
    end = min(DEADLINE, time.monotonic() + timeout)
    while time.monotonic() < end:
        if predicate():
            return
        sleep(.25)
    raise AssertionError("Timed out: " + name)


def dump():
    global ui_dumps, ui_dump_seconds
    ui_dumps += 1
    started = time.monotonic()
    try:
        return fresh_hierarchy(adb, sleep, mode=args.ui_dump)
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
        box = [int(v) for v in re.findall(r"\d+", attrs.get("bounds", ""))]
        if len(box) == 4 and box[2] > box[0] and box[3] > box[1]:
            return attrs, box
    return None


def tap(box):
    x1, y1, x2, y2 = box
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    sleep(.12)


def click(label):
    target = find(label=label)
    assert target, label
    tap(target[1])


def check(condition, name):
    assert condition, name
    passed.append(name)
    print("PASS:", name, flush=True)


def screenshot(name):
    (ARTIFACTS / name).write_bytes(adb("exec-out", "screencap", "-p"))


def fullness(tree=None):
    target = find(contains="Коктейль готов, осталось", tree=tree)
    assert target, "Не найдено описание готового коктейля"
    return int(re.search(r"(\d+) процентов", target[0]["content-desc"]).group(1))


def food_count(tree=None):
    target = find(contains="плавающих кусочков:", tree=tree)
    assert target, "Не найдено описание кусочков"
    return int(re.search(r"плавающих кусочков: (\d+)", target[0]["content-desc"]).group(1))


def acceleration(value):
    output = adb("emu", "sensor", "set", "acceleration", value).decode()
    assert "OK" in output, output


def ordered_liquid_colors():
    raw = adb("exec-out", "screencap")
    width, height, pixel_format = struct.unpack_from("<III", raw)
    assert pixel_format == 1
    start = len(raw) - width * height * 4
    rows = {"milk": [], "orange": [], "blue": []}
    colors = {"milk": (243, 232, 215), "orange": (255, 188, 66), "blue": (54, 188, 235)}
    for y in range(int(height * .10), int(height * .74)):
        index = start + (y * width + int(width * .65)) * 4
        pixel = raw[index:index + 3]
        for name, color in colors.items():
            if sum(abs(a - b) for a, b in zip(pixel, color)) < 12:
                rows[name].append(y)
    return all(len(values) > 20 for values in rows.values()) and (
        sum(rows["blue"]) / len(rows["blue"]) < sum(rows["orange"]) / len(rows["orange"]) < sum(rows["milk"]) / len(rows["milk"]))


def opaque_liquid_across_screen():
    raw = adb("exec-out", "screencap")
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


def carousel_swipe(forward=True, tree=None):
    target = find(contains="Карусель:", tree=tree)
    assert target, "Не найдена карусель"
    x1, y1, x2, y2 = target[1]
    # Overlap successive views and avoid a fast fling skipping whole cards.
    middle, distance = (x1 + x2) // 2, int((x2 - x1) * .28)
    left, right, y = middle - distance, middle + distance, (y1 + y2) // 2
    start, end = (right, left) if forward else (left, right)
    adb("shell", "input", "swipe", str(start), str(y), str(end), str(y), "700")
    sleep(.3)


def reveal(label, apply=True):
    forward, previous = True, None
    for _ in range(24):
        tree = dump()
        carousel = find(contains="Карусель:", tree=tree)
        assert carousel, "Не найдена карусель"
        target = find(label=label, tree=tree)
        visible_width = 0 if not target else min(target[1][2], carousel[1][2]) - max(target[1][0], carousel[1][0])
        if target and visible_width > (carousel[1][3] - carousel[1][1]) * .65:
            if apply:
                tap(target[1])
            return target
        if target:
            forward = (target[1][0] + target[1][2]) > (carousel[1][0] + carousel[1][2])
        signature = tuple((n.attrib.get("content-desc", ""), n.attrib.get("bounds", "")) for n in tree.iter("node")
                          if n.attrib.get("class") == "android.widget.Button" and n.attrib.get("bounds") != "[0,0][0,0]")
        if signature == previous:
            forward = not forward
        previous = signature
        carousel_swipe(forward, tree)
    raise AssertionError("Элемент не найден после прокрутки: " + label)


def world_description(tree=None):
    target = find(contains="плавающих кусочков:", tree=tree)
    assert target
    return target[0]["content-desc"]


def check_queued_pours():
    click("Жидкости и соки")
    orange = reveal("Добавить: Апельсиновый сок", apply=False)[1]
    mix = find(label="Смешать и пить")[1]
    for _ in range(4):
        tap(orange)
    tap(mix)
    check(find(label="Доливаем жидкости"), "Раннее нажатие миксера дожидается очереди наливания")
    wait_until(lambda: find(label="Название коктейля: Апельсиновое сияние"), "queued pours")
    tree = dump()
    check(find(label="Название коктейля: Апельсиновое сияние", tree=tree) and fullness(tree) == 100,
          "После последней порции миксер автоматически смешивает напиток")


def run():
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
    acceleration("0:9.81:0")
    adb("shell", "am", "start", "-n", APK.component)
    sleep(1)
    tree = startup_hierarchy(dump, find, tap, sleep)
    categories = ["Выбрать стакан", "Жидкости и соки", "Фрукты и ягоды", "Мороженое и добавки", "Сладости", "Трубочки и зонтик", "Наклейки на стакан"]
    rail = [find(label=label, tree=tree) for label in categories]
    check(all(rail) and len({item[1][0] for item in rail}) == 1, "Семь категорий выровнены вертикально слева")
    check(find(contains="Пустой стакан для коктейля", tree=tree) and food_count(tree) == 0, "Игра начинается с пустого стакана без ингредиентов")
    check(find(label="Смешать и пить", tree=tree)[0]["enabled"] == "false", "В пустом стакане миксер недоступен")
    check(not find(label="Закрыть меню", tree=tree) and not find(label="Следующие ингредиенты", tree=tree), "Нет всплывающего меню, крестика и кнопок страниц")
    carousel = find(contains="Карусель:", tree=tree)
    check(carousel and carousel[1][1] > rail[-1][1][3], "Карусель находится снизу и не перекрывает стакан")
    screenshot("carousel-01-empty-tall.png")
    # A cold API 37 emulator can expose the UI before it accepts the first drag.
    # Retry only this initial gesture; any accidental ingredient immediately fails.
    for attempt in range(3):
        carousel_swipe(True, tree=tree)
        tree = dump()
        result["firstSwipeAttempts"] = attempt + 1
        if not find(label="Добавить: Клубника", tree=tree) or food_count(tree) != 0:
            break
    check(not find(label="Добавить: Клубника", tree=tree) and food_count(tree) == 0, "Свайп пальцем листает картинки и не добавляет ингредиент")
    carousel_swipe(False)
    click("Трубочки и зонтик")
    reveal("Добавить зонтик")
    tree = dump()
    umbrella_only = world_description(tree)
    umbrella_card = find(label="Убрать зонтик", tree=tree)
    reveal("Трубочка: Розовая")
    combined = world_description()
    check("трубочка: Без трубочки" in umbrella_only and "зонтик: есть" in umbrella_only
          and umbrella_card and umbrella_card[0]["selected"] == "true"
          and "трубочка: Розовая" in combined and "зонтик: есть" in combined,
          "Зонтик виден и выделен без трубочки и вместе с выбранной розовой трубочкой")
    screenshot("carousel-02-pink-straw.png")
    reveal("Трубочка: Спираль")
    combined = world_description()
    check("трубочка: Спираль" in combined and "зонтик: есть" in combined,
          "Прокрутка открывает спиральную трубочку и сразу заменяет прежнюю, сохраняя зонтик")
    screenshot("carousel-03-spiral-straw.png")
    reveal("Трубочка: Без трубочки")
    umbrella_only = world_description()
    reveal("Трубочка: Радужная")
    reveal("Убрать зонтик")
    tree = dump()
    straw_only = world_description(tree)
    umbrella_card = find(label="Добавить зонтик", tree=tree)
    check("трубочка: Без трубочки" in umbrella_only and "зонтик: есть" in umbrella_only
          and "трубочка: Радужная" in straw_only and "зонтик: нет" in straw_only
          and umbrella_card and umbrella_card[0]["selected"] == "false",
          "Трубочка и зонтик убираются независимо, карточка зонтика снимает выделение")
    reveal("Добавить зонтик")
    click("Наклейки на стакан")
    reveal("Наклейка: Звезда")
    reveal("Наклейка: Сердечко")
    check("наклеек: 2" in world_description(), "На стакан одновременно наклеиваются несколько наклеек")
    reveal("Наклейка: Звезда")
    check("наклеек: 1" in world_description(), "Повторное нажатие снимает только выбранную наклейку")
    reveal("Наклейка: Бабочка")
    check("наклеек: 2" in world_description(), "Карусель открывает дальние наклейки")
    reveal("Убрать наклейки")
    tree = dump()
    check("наклеек: 0" in world_description(tree) and "трубочка: Радужная" in world_description(tree), "Губка снимает наклейки и сохраняет трубочку")
    reveal("Наклейка: Звезда")
    reveal("Наклейка: Сердечко")
    click("Выбрать стакан")
    for shape in ["Круглый стакан", "Кружка", "Бокал", "Высокий стакан"]:
        reveal("Форма: " + shape)
        check(find(label="Форма: " + shape)[0]["selected"] == "true", "Форма применяется сразу: " + shape)
        sleep(.5)
        screenshot("carousel-shape-" + {"Круглый стакан":"round", "Кружка":"mug", "Бокал":"goblet", "Высокий стакан":"tall"}[shape] + ".png")
    tree = dump()
    description = world_description(tree)
    check("наклеек: 2" in description and "трубочка: Радужная" in description and "зонтик: есть" in description,
          "Украшения сохраняются при смене формы")
    click("Фрукты и ягоды")
    reveal("Добавить: Клубника")
    sleep(2)
    tree = dump()
    check(food_count(tree) >= 8 and "жидкости: 0 процентов" in world_description(tree), "Кусочки остаются в сухом стакане без появления жидкости")
    check(find(label="Смешать и пить", tree=tree)[0]["enabled"] == "false", "Одни фрукты не включают миксер без жидкости")
    screenshot("carousel-04-dry-fruit.png")
    click("Начать заново")
    tree = dump()
    check(food_count(tree) == 0 and "жидкости: 0 процентов" in world_description(tree), "Сброс снова оставляет стакан пустым")
    click("Жидкости и соки")
    reveal("Добавить: Молоко")
    reveal("Добавить: Апельсиновый сок")
    reveal("Добавить: Блю кюрасао")
    sleep(3)
    check(ordered_liquid_colors(), "Молоко, сок и синий сироп сохраняют отдельные слои")
    check(find(contains="Карусель:"), "Карусель остаётся доступной после добавления")
    screenshot("carousel-05-layered-decorated.png")
    click("Фрукты и ягоды")
    reveal("Добавить: Дыня", apply=False)
    check(find(label="Добавить: Дыня"), "Прокрутка открывает все новые фрукты до конца списка")
    reveal("Добавить: Ананас")
    reveal("Добавить: Лайм")
    click("Сладости")
    reveal("Добавить: Желатинки")
    reveal("Добавить: Маршмеллоу")
    sleep(2)
    tree = dump()
    check(not any(re.search(r"[А-Яа-яA-Za-z]", n.attrib.get("text", "")) for n in tree.iter("node")), "Приготовление по-прежнему не требует чтения")
    check(not find(contains="Название коктейля:", tree=tree), "Название скрыто до смешивания")
    before_mix = food_count(tree)
    check(before_mix >= 20, "Добавленные кусочки находятся в стакане")
    click("Смешать и пить")
    sleep(.5)
    screenshot("carousel-06-mixing.png")
    sleep(3)
    tree = dump()
    check(fullness(tree) == 100, "Миксер открывает полноэкранный напиток")
    expected_name = "Ананасово-лаймовое море"
    check(find(label="Название коктейля: " + expected_name, tree=tree), "После смешивания появляется название по составу")
    check(food_count(tree) == before_mix, "Все кусочки сохранились после смешивания")
    retention_end = time.monotonic() + 27
    while time.monotonic() < retention_end:
        sleep(min(2, retention_end - time.monotonic()))
        if food_count() != before_mix:
            raise AssertionError("Pieces disappeared during the 27-second retention check")
    check(food_count() == before_mix, "Кусочки продолжают плавать через 27 секунд")
    check(opaque_liquid_across_screen() and not find(contains="Карусель:"), "При питье жидкость занимает весь экран, карусель скрыта")
    check(not ordered_liquid_colors(), "Миксер полностью объединяет цвета слоёв")
    screenshot("carousel-07-fullscreen.png")
    right = find(label="Удерживать: наклон вправо")[1]
    x, y = (right[0] + right[2]) // 2, (right[1] + right[3]) // 2
    hold = subprocess.Popen([ADB, "-s", SERIAL, "shell", "input", "swipe", str(x), str(y), str(x), str(y), "6200"])
    sleep(1.8)
    screenshot("carousel-08-drinking.png")
    hold.wait(timeout=14)
    sleep(.3)
    tree = dump()
    check(find(label="Стакан пуст", tree=tree) and not find(contains="Название коктейля:", tree=tree), "После выпивания стакан пуст и название исчезает")
    click("Ещё стакан")
    sleep(1)
    tree = dump()
    check(fullness(tree) == 100 and food_count(tree) > 0 and find(label="Название коктейля: " + expected_name, tree=tree), "Повтор сохраняет состав, кусочки и название")
    click("Вернуться к ингредиентам")
    tree = dump()
    check(food_count(tree) == 0 and "жидкости: 0 процентов" in world_description(tree), "Возврат к приготовлению открывает пустой стакан")
    description = world_description(tree)
    check("наклеек: 2" in description and "трубочка: Радужная" in description and "зонтик: есть" in description,
          "Трубочка, зонтик и наклейки остаются на стакане после питья")

    acceleration("0:0:9.81")
    click("Жидкости и соки")
    reveal("Добавить: Молоко")
    click("Фрукты и ягоды")
    reveal("Добавить: Манго")
    click("Смешать и пить")
    sleep(5)
    check(fullness() == 100, "Лежащий телефон ждёт первого вертикального положения")
    acceleration("0:9.81:0")
    sleep(1.5)
    acceleration("-9.81:0:0")
    sleep(1.7)
    acceleration("0:9.81:0")
    sleep(2)
    partial = fullness()
    check(0 < partial < 100, "Физический датчик наклона расходует жидкость")
    sleep(1)
    tree = dump()
    check(fullness(tree) == partial and find(label="Название коктейля: Манговое чудо", tree=tree), "Возврат вертикально останавливает питьё и сохраняет название")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    sleep(2)
    adb("shell", "am", "start", "-f", "0x10200000", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", APK.component)
    sleep(1)
    check(fullness() == partial, "В фоне симуляция стоит на паузе")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    check(find(contains="Карусель:"), "Системная кнопка назад возвращает к приготовлению")
    check_queued_pours()
    crashes = adb("logcat", "-d", "-b", "crash").decode()
    check(not re.search(r"Process: " + re.escape(APK.package) + r"(?=,|\s|$)", crashes),
          "Падений приложения нет")


result = {"status": "failed", "passed": passed, "serial": SERIAL,
          "startedAt": STARTED_AT, "suiteSha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest()}
try:
    APK = debug_apk(args.apk)
    result.update(version=APK.version, package=APK.package, versionCode=APK.code,
                  apkSha256=hashlib.sha256(args.apk.read_bytes()).hexdigest(),
                  commit=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True, timeout=10).strip(),
                  trackedClean=not subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], cwd=ROOT, timeout=10).strip())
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
