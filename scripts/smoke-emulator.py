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


def ordered_liquid_colors():
    raw = adb("exec-out", "screencap")
    width, height, pixel_format = struct.unpack_from("<III", raw)
    assert pixel_format == 1
    start = len(raw) - width * height * 4
    rows = {"milk": [], "orange": [], "blue": []}
    colors = {"milk": (243, 232, 215), "orange": (255, 188, 66), "blue": (54, 188, 235)}
    for y in range(int(height * .25), int(height * .8)):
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


def check_queued_pours():
    click("Жидкости и соки")
    buttons = {}
    for node in dump().iter("node"):
        label = node.attrib.get("content-desc", "")
        box = [int(value) for value in re.findall(r"\d+", node.attrib.get("bounds", ""))]
        if label and len(box) == 4:
            buttons[label] = box
    tap(buttons["Закрыть меню"])
    for _ in range(4):
        tap(buttons["Жидкости и соки"])
        tap(buttons["Добавить: Апельсиновый сок"])
    tap(buttons["Смешать и пить"])
    check(find(label="Доливаем жидкости"), "Раннее нажатие миксера дожидается очереди наливания")
    time.sleep(8)
    check(find(label="Название коктейля: Апельсиновое сияние") and fullness() == 100,
          "После последней порции миксер автоматически смешивает напиток")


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
categories = ["Выбрать стакан", "Жидкости и соки", "Фрукты и ягоды", "Мороженое и добавки", "Сладости"]
rail = [find(label=label) for label in categories]
check(all(rail), "Все категории находятся на вертикальной панели")
check(len({item[1][0] for item in rail}) == 1 and all(rail[i][1][1] < rail[i + 1][1][1] for i in range(4)),
      "Иконки выровнены вертикально по левому краю")
check(not find(contains="Добавить:"), "В начале ингредиенты скрыты, стакан свободен")
screenshot("menu-01-maker.png")
click("Фрукты и ягоды")
check(find(label="Добавить: Клубника"), "Нажатие на категорию раскрывает ингредиенты")
menu = find(label="Выбор ингредиентов")
check(menu and menu[1][0] > rail[2][1][2], "Раскрывающееся меню находится справа от иконок")
click("Фрукты и ягоды")
check(not find(contains="Добавить:"), "Повторное нажатие на категорию закрывает меню")
click("Выбрать стакан")
for shape in ["Круглый стакан", "Кружка", "Бокал", "Высокий стакан"]:
    click("Форма: " + shape)
    check(find(label="Форма: " + shape)[0].get("selected") == "true", "Выбрана форма: " + shape)
click("Закрыть меню")
click("Жидкости и соки")
check(find(label="Добавить: Апельсиновый сок") and find(label="Добавить: Яблочный сок"), "Жидкости показаны бутылочками с соками")
screenshot("menu-02-juices.png")
click("Добавить: Апельсиновый сок")
click("Жидкости и соки")
click("Следующие ингредиенты")
check(find(label="Добавить: Блю кюрасао") and find(label="Добавить: Манговый сок"), "Доступны блю кюрасао и остальные соки")
click("Добавить: Блю кюрасао")
time.sleep(.35)
screenshot("menu-03-blue-pour.png")
check(not find(contains="Добавить:"), "При добавлении меню закрывается и открывает анимацию")
time.sleep(2)
check(ordered_liquid_colors(), "Молоко, апельсиновый сок и блю кюрасао лежат отдельными слоями в порядке наливания")
screenshot("menu-03-layered-liquids.png")
click("Жидкости и соки")
check(find(label="Добавить: Блю кюрасао")[0].get("selected") == "true", "Выбранная жидкость выделена")
click("Предыдущие ингредиенты")
check(find(label="Добавить: Молоко")[0].get("selected") == "true" and find(label="Добавить: Апельсиновый сок")[0].get("selected") == "true", "Несколько выбранных жидкостей сохраняются в составе")
click("Фрукты и ягоды")
click("Следующие ингредиенты")
check(find(label="Добавить: Апельсин") and find(label="Добавить: Лимон") and find(label="Добавить: Лайм"), "Доступны новые цитрусовые")
click("Следующие ингредиенты")
check(all(find(label="Добавить: " + fruit) for fruit in ["Яблоко", "Груша", "Виноград", "Дыня"]), "Доступна третья страница фруктов")
click("Предыдущие ингредиенты")
click("Добавить: Лайм")
click("Фрукты и ягоды")
click("Добавить: Ананас")
click("Сладости")
click("Добавить: Желатинки")
click("Сладости")
click("Добавить: Маршмеллоу")
click("Сладости")
click("Следующие ингредиенты")
click("Добавить: Желе")
click("Сладости")
click("Добавить: Шоколадные шарики")
click("Выбрать стакан")
click("Форма: Кружка")
click("Закрыть меню")
time.sleep(2)
screenshot("menu-04-filled-mug.png")
texts = [node.attrib.get("text", "") for node in dump().iter("node")]
check(not any(re.search(r"[А-Яа-яA-Za-z]", text) for text in texts), "Приготовление не требует чтения подписей")
check(not find(contains="Название коктейля:"), "Название скрыто до смешивания")
before_mix = food_count()
check(before_mix >= 20, "Добавленные кусочки плавают в выбранном стакане")
click("Смешать и пить")
time.sleep(.5)
screenshot("menu-05-blending.png")
time.sleep(3)
check(fullness() == 100, "После смешивания открывается полный стакан")
expected_name = "Ананасово-лаймовое море"
check(find(label="Название коктейля: " + expected_name), "После смешивания показано название по составу")
check(food_count() == before_mix, "Все кусочки сохранились после смешивания и перехода к питью")
time.sleep(27)
check(food_count() == before_mix, "Кусочки продолжают плавать и не исчезают со временем")
check(find(label="Название коктейля: " + expected_name), "Название остаётся на экране во время ожидания")
screenshot("menu-06-cocktail-name.png")
check(opaque_liquid_across_screen(), "Жидкость непрозрачная и видна по всей ширине экрана")
check(not any("Добавить:" in n.attrib.get("content-desc", "") for n in dump().iter("node")), "В режиме питья скрыто меню ингредиентов")
target = find(label="Удерживать: наклон вправо")
assert target
x1, y1, x2, y2 = target[1]
x, y = (x1 + x2) // 2, (y1 + y2) // 2
hold = subprocess.Popen([ADB, "-s", SERIAL, "shell", "input", "swipe", str(x), str(y), str(x), str(y), "6200"])
time.sleep(1.8)
screenshot("menu-07-corner-pour.png")
hold.wait(timeout=14)
time.sleep(.3)
check(find(label="Стакан пуст"), "Наклон опустошает полноэкранный стакан через угол")
check(not find(contains="Название коктейля:"), "После выпивания название исчезает")
screenshot("menu-08-empty.png")
click("Ещё стакан")
time.sleep(1)
check(fullness() == 100 and food_count() > 0, "Повторный стакан сохраняет ингредиенты")
check(find(label="Название коктейля: " + expected_name), "Повторный стакан сохраняет название")
click("Вернуться к ингредиентам")
check(find(label="Фрукты и ягоды") and not find(contains="Название коктейля:"), "Возврат к приготовлению скрывает название")
click("Фрукты и ягоды")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
check(find(label="Смешать и пить") and not find(contains="Добавить:"), "Кнопка назад сначала закрывает раскрывающееся меню")

# Exercise the Android sensor path independently of the emulator's hold buttons.
acceleration("0:0:9.81")
time.sleep(1.5)
click("Фрукты и ягоды")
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
check(find(label="Название коктейля: Манговое чудо"), "Название сохраняется у частично выпитого коктейля")
adb("shell", "input", "keyevent", "KEYCODE_HOME")
time.sleep(2)
adb("shell", "am", "start", "-f", "0x10200000", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", "com.shakelab.app/.MainActivity")
time.sleep(1)
check(fullness() == partial, "Игра на паузе в фоне")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
check(find(label="Фрукты и ягоды"), "Системная кнопка назад возвращает к приготовлению")
check_queued_pours()
crashes = adb("logcat", "-d", "-b", "crash").decode()
check("Process: com.shakelab.app" not in crashes, "Падений приложения не обнаружено")
(ARTIFACTS / "smoke-results.json").write_text(json.dumps({"passed": passed, "serial": SERIAL, "version": "1.3.0"}, ensure_ascii=False, indent=2))
print(f"Готово: {len(passed)} проверок; скриншоты в {ARTIFACTS}", flush=True)
