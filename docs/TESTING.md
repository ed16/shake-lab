# Проверка Shake Lab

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

Сценарий **очищает данные только выбранной тестовой установки на эмуляторе**. Требуется явное согласие `--clear-debug-data`. До очистки проверяются эмулятор, пакет `com.shakelab.app.debug`, признак отладки и совпадение установленного APK с указанным файлом. На физическом телефоне сценарий не запускается. Для [проверки обновления](RELEASE.md) этот сценарий не используется. Проверяются пустой старт, свайп без случайного добавления, одна смена формы с украшениями, фрукты в сухом стакане, слои жидкости, очередь наливания, полноэкранное смешивание, питьё, повтор, Android-датчик, пауза и системная кнопка назад. Скриншоты и `smoke-results.json` сохраняются в `NEW_SMOKE_DIR`.

## На Pixel 9

1. Установить APK. При первом запуске стакан пустой, миксер приглушён и недоступен.
2. Провести пальцем по нижней карусели в обе стороны: картинки прокручиваются, ингредиенты сами не добавляются. Нажать на клубнику: кусочки летят в стакан, остаются на сухом дне, карусель сохраняется.
3. Выбрать категорию трубочек и зонтика. Первая картинка добавляет или убирает зонтик. Следующая убирает трубочку. Выбрать цветную или спиральную трубочку и проверить, что её можно заменить или убрать отдельно от зонтика.
4. Выбрать ⭐, наклеить несколько картинок. Повторное нажатие снимает одну, губка снимает все. Переключиться между высоким и круглым стаканами, кружкой и бокалом. Трубочка и наклейки следуют за формой, а украшения не перекрывают кнопки.
5. Нажать ↺: содержимое снова пустое. Выбрать 🧃, налить молоко, апельсиновый сок и блю кюрасао: три слоя сохраняются с мягкими границами. Быстрые повторные нажатия ставят порции в очередь.
6. Добавить фрукты, желатинки и маршмеллоу из карусели. При выборе она не закрывается и не сбрасывает прокрутку.
7. Нажать блендер: очередь жидкостей завершается, вихрь постепенно объединяет цвета. Кусочки сохраняют размер и продолжают плавать в полноэкранном напитке через 27 секунд. Украшения исчезают вместе со стенками. Название появляется по составу.
8. Наклонить телефон вправо: жидкость выливается через верхний правый угол. Вернуть вертикально: расход прекращается, название остаётся. Допить: название исчезает.
9. Нажать 🥤: повторяются состав, кусочки и название. Нажать 🍓: открывается пустой стакан с выбранными украшениями.
10. Уйти в другое приложение и вернуться: симуляция на паузе. Полное закрытие процесса начинает новую игру с пустым стаканом.

## Границы проверки

Эмулятор проверяет интерфейс и сигналы виртуального акселерометра. Плавность на физическом Pixel 9, реальное ощущение наклона и понятность для конкретного ребёнка проверяются на устройстве.

## Disposable emulator and evidence

Set `NEW_SMOKE_DIR` above to a new directory. Existing output directories are refused. Without `--output`, the suite creates a unique `artifacts/smoke-*` directory. The JSON records the result, commit, version, APK and suite hashes, start time, duration, and IDs of the completed scenarios. Failures save a fresh `failure.png` and logcat when the emulator is reachable. Commands have 35-second timeouts and the suite has a ten-minute deadline.

The single gameplay test target is Android 17 / API 37, matching the family Pixel 9. To create and dispose of an isolated Pixel 9 automatically:

```bash
source scripts/env.sh
bash scripts/build-apk.sh
python3 scripts/run-emulator-smoke.py \
  --api 37 --apk app/build/outputs/apk/debug/app-debug.apk --output "$NEW_EMULATOR_DIR"
```

Install `emulator` and `system-images;android-37.0;default;arm64-v8a` on macOS ARM64, or the `x86_64` image on an x86_64 host. Allow hardware virtualization, port 5580, 4 GiB emulator RAM and at least 8 GiB of free disk. The script refuses an occupied emulator serial, bounds boot to 240 seconds and deletes only its temporary AVD. It retains `emulator.log`, `runner-results.json` (including API/image) and the `ui/` evidence directory.

The `Android emulator smoke` workflow runs on demand for a release and uploads `emulator-smoke-evidence-api-37` on success or failure. PRs run the Android APK workflow with unit tests, lint and debug assembly. Promotion requires all nine named gameplay scenarios on API 37 from the exact reviewed commit with a clean tracked working tree, within seven days. [Family release workflow](RELEASE.md#family-release-workflow)

Run the gate regression tests without an SDK or signing key:

```bash
python3 -m unittest discover -s scripts/tests -v
```

## Family release device testing

Use the [local family candidate procedure](LIMITED_DISTRIBUTION.md#prepare-and-sign-the-local-device-test-apk) for a signed APK. Run the physical gameplay checklist on the authorized phone and use the [family release workflow](RELEASE.md#family-release-workflow) for the signed upgrade rehearsal.

## Runtime and evidence

The emulator job builds the debug APK while the disposable AVD boots. Unit tests and lint run separately in `Android APK` for the same commit. Both workflows must pass before release promotion. UI assertions at the same observation point share a fresh hierarchy. GitHub Actions defaults to `instrumented`, which keeps one on-device accessibility session open and builds and installs a separate test APK. Choose `single` to run the same nine scenarios with the shell hierarchy reader. The local scripts default to `single`.

To compare readers, dispatch `Android emulator smoke` three times per `ui_dump` mode on the same reviewed commit. Alternate `single` and `instrumented`, keep `cache_emulator_sdk` off, and compare the medians of `durationSeconds` and `timing.uiDumpSeconds` in `ui/smoke-results.json`. Check that every sample reports the same nine passing scenarios. Locally, use `python3 scripts/run-emulator-smoke.py --build --ui-dump instrumented --output "$NEW_EMULATOR_DIR"` after sourcing `scripts/env.sh`.

SDK caching is opt-in. On commit `33223bf`, three warm runs restored the emulator and API 37 image in a median of 22 seconds versus 29 seconds for three fresh installs. Median job times were 2m 58s warm and 2m 41s uncached. All six runs used the instrumented reader and passed all nine scenarios.

To remeasure, enable `cache_emulator_sdk` to populate the cache. Alternate three warm runs and three uncached runs with the same commit and reader. Each runner image version has its own key. Count a run as warm only when GitHub skips the emulator tools installation step. Compare restore and installation times alongside overall job duration. Every run creates a fresh AVD. Bump the workflow cache key when refreshing the cached emulator or system image. `runner-results.json` records AVD readiness, time spent waiting for the build after boot, and installation timings.
