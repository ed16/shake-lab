# Проверка детской версии Shake Lab 1.4

## Автоматические проверки

```bash
bash scripts/build-apk.sh
```

Команда проверяет модель, Android-код и собирает `artifacts/shake-lab-debug.apk`.

Модульные тесты проверяют пустой старт и сброс, запрет миксера без жидкости, одну жидкость без автоматических добавок, сочетание и снятие украшений, названия по составу, их появление после смешивания и исчезновение при опустошении, совместное добавление жидкостей, объёмы и порядок порций, повторное наливание и итоговый цвет, состав, состояния смешивания и питья, расчёт наклона, паузу, пустой стакан, повтор и сохранение площади жидкости при разных углах и заполнениях. Отдельно проверяются касание открытого края, вертикальный стакан и возможность выпить последнюю каплю при наклоне в любую сторону.

Для проверки UI на запущенном эмуляторе:

```bash
source scripts/env.sh
apk=artifacts/shake-lab-debug.apk
bash scripts/install.sh --apk "$apk" -s emulator-5554
python3 scripts/smoke-emulator.py emulator-5554 --apk "$apk" --clear-debug-data --output "$NEW_SMOKE_DIR"
```

Сценарий **очищает данные только выбранной тестовой установки на эмуляторе**. Требуется явное согласие `--clear-debug-data`. До очистки проверяются эмулятор, пакет `com.shakelab.app.debug`, признак отладки и совпадение установленного APK с указанным файлом. На физическом телефоне сценарий не запускается. Для [проверки обновления](RELEASE.md) этот сценарий не используется. Проверяются пустой старт, свайпы карусели без случайного добавления, мгновенный выбор трубочек и наклеек, все формы стакана, кусочки на сухом дне, слои жидкостей, миксер, сохранение кусочков через 27 секунд, название, повтор, Android-датчики, пауза и раннее нажатие миксера. Скриншоты и `smoke-results.json` сохраняются в `NEW_SMOKE_DIR` (see below).

## На Pixel 9

1. Установить APK. При первом запуске стакан пустой, миксер приглушён и недоступен.
2. Провести пальцем по нижней карусели в обе стороны: картинки прокручиваются, ингредиенты сами не добавляются. Нажать на клубнику: кусочки летят в стакан, остаются на сухом дне, карусель сохраняется.
3. Выбрать категорию трубочек, затем цветную или спиральную трубочку. Выбор сразу виден над краем стакана. Первая картинка убирает трубочку.
4. Выбрать ⭐, наклеить несколько картинок. Повторное нажатие снимает одну, губка снимает все. Сменить форму: трубочка и наклейки следуют за стаканом. Стакан высокий, украшения не перекрывают кнопки.
5. Нажать ↺: содержимое снова пустое. Выбрать 🧃, налить молоко, апельсиновый сок и блю кюрасао: три слоя сохраняются с мягкими границами. Быстрые повторные нажатия ставят порции в очередь.
6. Добавить фрукты, желатинки и маршмеллоу из карусели. При выборе она не закрывается и не сбрасывает прокрутку.
7. Нажать блендер: очередь жидкостей завершается, вихрь постепенно объединяет цвета. Кусочки сохраняют размер, остаются в полноэкранном напитке и продолжают плавать. Украшения исчезают вместе со стенками. Название появляется по составу.
8. Наклонить телефон вправо: жидкость выливается через верхний правый угол. Вернуть вертикально: расход прекращается, название остаётся. Допить: название исчезает.
9. Нажать 🥤: повторяются состав, кусочки и название. Нажать 🍓: открывается пустой стакан с выбранными украшениями.
10. Уйти в другое приложение и вернуться: симуляция на паузе. Полное закрытие процесса начинает новую игру с пустым стаканом.

## Границы проверки

Эмулятор проверяет интерфейс и сигналы виртуального акселерометра. Плавность на физическом Pixel 9, реальное ощущение наклона и понятность для конкретного ребёнка проверяются на устройстве.

## Disposable emulator and evidence

Set `NEW_SMOKE_DIR` above to a new directory. Existing output directories are refused. Without `--output`, the suite creates a unique `artifacts/smoke-*` directory. This replaces the old flat `artifacts/` screenshot location. JSON now records success or failure, commit, version, APK/suite hashes, start time, duration and every passed check. Failures save a fresh `failure.png` and logcat when the emulator is reachable. Commands have 35-second timeouts and the suite has a ten-minute deadline. The 27-second retention check observes the pieces every two seconds and fails early if they disappear.

The single gameplay test target is Android 17 / API 37, matching the family Pixel 9. To create and dispose of an isolated Pixel 9 automatically:

```bash
source scripts/env.sh
bash scripts/build-apk.sh
python3 scripts/run-emulator-smoke.py \
  --api 37 --apk app/build/outputs/apk/debug/app-debug.apk --output "$NEW_EMULATOR_DIR"
```

Install `emulator` and `system-images;android-37.0;default;arm64-v8a` on macOS ARM64, or the `x86_64` image on an x86_64 host. Allow hardware virtualization, port 5580, 4 GiB emulator RAM and at least 8 GiB of free disk. The script refuses an occupied emulator serial, bounds boot to 240 seconds and deletes only its temporary AVD. It retains `emulator.log`, `runner-results.json` (including API/image) and the `ui/` evidence directory.

The `Android emulator smoke` workflow runs on demand for a release and uploads `emulator-smoke-evidence-api-37` on success or failure. PRs run the Android APK workflow with unit tests, lint and debug assembly. Promotion requires all 45 gameplay checks on API 37 from the exact reviewed commit with a clean tracked working tree, within seven days. [Family release workflow](RELEASE.md#family-release-workflow)

Run the gate regression tests without an SDK or signing key:

```bash
python3 -m unittest discover -s scripts/tests -v
```

## Family release device testing

The release package is now `com.shakelab.family.ed16`; debug remains `com.shakelab.app.debug`. Use [the family APK workflow](LIMITED_DISTRIBUTION.md#prepare-and-sign-the-local-device-test-apk) to build a candidate with both variants' tests/lint and the packaged release policy, then sign locally with the registered key. `install.sh` is debug-only, and the Play verifier is not a family installation check. Test the signed family APK on the authorized phone without clearing data. Retain API 37 debug gameplay smoke evidence and a no-clear family N → N+1 upgrade before promotion. Local candidate/signing status does not establish those checks passed.

## Runtime and evidence

The emulator job builds the debug APK. Unit tests and lint run separately in `Android APK` for the same commit. Both workflows must pass before release promotion. UI assertions at the same observation point share a fresh hierarchy. Each new observation uses one ADB call, with an isolated temporary file on the emulator. Each attempt retries independently if the XML is missing or invalid. Evidence records the actual device API and the hierarchy-read mode, number of reads, cumulative hierarchy-read time, ADB calls and ADB time under `timing`.

To compare the transports during release qualification, use the same APK and API 37 host with the runner's default `--ui-dump single` and with `--ui-dump legacy`. Each run needs a fresh output directory. Alternate the modes for three samples each and compare the medians of `durationSeconds` and `timing.uiDumpSeconds`. Check that every run reports the same 45 passing scenarios before comparing the timings.
