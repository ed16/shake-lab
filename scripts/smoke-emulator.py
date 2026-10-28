#!/usr/bin/env python3
"""Picture-first UI, liquid and sensor checks on a disposable emulator. Clears app data."""
import json
import os
from pathlib import Path
import re
import subprocess
import struct
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
SERIAL = sys.argv[1] if len(sys.argv) > 1 else "emulator-5554"
if not SERIAL.startswith("emulator-"):
    sys.exit("Тест очищает данные и разрешён только на эмуляторе (emulator-…).")
ADB = os.environ.get("ANDROID_HOME", str(ROOT / ".tooling/android-sdk")) + "/platform-tools/adb"
ARTIFACTS = ROOT / "artifacts"
ARTIFACTS.mkdir(exist_ok=True)
passed = []


def adb(*args):
    return subprocess.check_output([ADB, "-s", SERIAL, *args], timeout=35)


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/shake-ui.xml")
    return ET.fromstring(adb("exec-out", "cat", "/sdcard/shake-ui.xml"))


def find(label=None, contains=None):
    for node in dump().iter("node"):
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
    time.sleep(.12)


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


def fullness():
    target = find(contains="Коктейль готов, осталось")
    assert target, "Не найдено описание готового коктейля"
    return int(re.search(r"(\d+) процентов", target[0]["content-desc"]).group(1))


def food_count():
    target = find(contains="плавающих кусочков:")
    assert target, "Не найдено описание кусочков"
    return int(re.search(r"плавающих кусочков: (\d+)", target[0]["content-desc"]).group(1))


def acceleration(value):
    output = adb("emu", "sensor", "set", "acceleration", value).decode()
    assert "OK" in output, output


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


adb("get-state")
adb("logcat", "-b", "crash", "-c")
adb("shell", "pm", "clear", "com.shakelab.app")
acceleration("0:9.81:0")
adb("shell", "am", "start", "-n", "com.shakelab.app/.MainActivity")
time.sleep(1)
# Android's one-time system immersion tutorial is outside the application.
for label in ["Got it", "Понятно", "ОК"]:
    target = find(label=label)
    if target:
        tap(target[1])
        break
check(find(label="Добавить: Клубника"), "Ингредиенты доступны крупными картинками")
texts = [node.attrib.get("text", "") for node in dump().iter("node")]
check(not any(re.search(r"[А-Яа-яA-Za-z]", text) for text in texts), "На игровом экране нет текстовых меню и подписей")
for shape in ["Круглый стакан", "Кружка", "Бокал", "Высокий стакан"]:
    click("Форма: " + shape)
    selected = find(label="Форма: " + shape)
    check(selected[0].get("selected") == "true", "Выбрана форма: " + shape)
    screenshot("shape-" + {"Круглый стакан":"round", "Кружка":"mug", "Бокал":"goblet", "Высокий стакан":"tall"}[shape] + ".png")
screenshot("child-01-maker.png")
click("Добавить: Клубника")
time.sleep(.35)
screenshot("child-02-fruit-pour.png")
click("Молоко и основы")
click("Добавить: Кокосовое")
time.sleep(.35)
screenshot("child-03-milk-pour.png")
click("Мороженое и добавки")
click("Добавить: Лёд")
click("Добавить: Посыпка")
click("Фрукты и ягоды")
click("Ещё фрукты")
check(find(label="Добавить: Ананас") and find(label="Добавить: Арбуз") and find(label="Добавить: Персик"), "Доступны новые фрукты на второй странице")
click("Сладости")
click("Добавить: Желатинки")
click("Добавить: Маршмеллоу")
time.sleep(1.5)
screenshot("sweets-01-gummies-marshmallow.png")
click("Ещё сладости")
check(find(label="Добавить: Вафли"), "Доступна вторая страница сладостей")
click("Добавить: Желе")
click("Добавить: Шоколадные шарики")
click("Форма: Кружка")
time.sleep(1.5)
screenshot("sweets-02-mug-pieces.png")
before_mix = food_count()
check(before_mix >= 20, "Добавленные кусочки плавают в выбранном стакане")
check(find(label="Смешать и пить"), "Категории и повторное добавление работают без диалогов")
click("Смешать и пить")
time.sleep(.5)
screenshot("child-04-blending.png")
time.sleep(3)
check(fullness() == 100, "После смешивания открывается полный стакан")
check(food_count() == before_mix, "Все кусочки сохранились после смешивания и перехода к питью")
time.sleep(27)
check(food_count() == before_mix, "Кусочки продолжают плавать и не исчезают со временем")
screenshot("sweets-03-floating-fullscreen.png")
check(opaque_liquid_across_screen(), "Жидкость непрозрачная и видна по всей ширине экрана")
tree = dump()
check(not any("Добавить:" in n.attrib.get("content-desc", "") for n in tree.iter("node")), "В режиме питья скрыты панели ингредиентов")
screenshot("child-05-fullscreen.png")
target = find(label="Удерживать: наклон вправо")
assert target
x1, y1, x2, y2 = target[1]
x, y = (x1 + x2) // 2, (y1 + y2) // 2
hold = subprocess.Popen([ADB, "-s", SERIAL, "shell", "input", "swipe", str(x), str(y), str(x), str(y), "5400"])
time.sleep(1.8)
screenshot("child-06-corner-pour.png")
hold.wait(timeout=12)
time.sleep(.3)
check(find(label="Стакан пуст"), "Наклон опустошает полноэкранный стакан через угол")
screenshot("child-07-empty.png")
click("Ещё стакан")
time.sleep(1)
check(fullness() == 100, "Кнопка с картинкой наливает новый стакан")
check(food_count() > 0, "В повторном стакане есть выбранные ингредиенты")
click("Вернуться к ингредиентам")
check(find(label="Добавить: Клубника"), "Картинка клубники возвращает к приготовлению")

# Exercise the Android sensor path independently of the emulator's hold buttons.
acceleration("0:0:9.81")
time.sleep(1.5)
click("Добавить: Манго")
click("Смешать и пить")
time.sleep(4)
check(fullness() == 100, "Оставленный горизонтально телефон ждёт первого вертикального положения")
acceleration("0:9.81:0")
time.sleep(1.5)
acceleration("-9.81:0:0")
time.sleep(1.7)
screenshot("child-08-sensor-pour.png")
acceleration("0:9.81:0")
time.sleep(2)
partial = fullness()
check(0 < partial < 100, "Виртуальный Android-датчик наклона расходует жидкость")
time.sleep(1)
check(fullness() == partial, "Возврат вертикально останавливает питьё")
adb("shell", "input", "keyevent", "KEYCODE_HOME")
time.sleep(2)
adb("shell", "am", "start", "-f", "0x10200000", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", "com.shakelab.app/.MainActivity")
time.sleep(1)
check(fullness() == partial, "Игра на паузе в фоне")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
check(find(label="Добавить: Клубника"), "Системная кнопка назад возвращает к приготовлению")
crashes = adb("logcat", "-d", "-b", "crash").decode()
check("Process: com.shakelab.app" not in crashes, "Падений приложения не обнаружено")
(ARTIFACTS / "smoke-results.json").write_text(json.dumps({"passed": passed, "serial": SERIAL, "version": "1.2.0"}, ensure_ascii=False, indent=2))
print(f"Готово: {len(passed)} проверок; скриншоты в {ARTIFACTS}", flush=True)
