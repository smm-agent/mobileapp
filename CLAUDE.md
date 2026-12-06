# OpenPost app — правила для агента

## TestFlight: TESTFLIGHT.txt перед каждой отправкой

Каждая отправка в TestFlight (push в `main`, метка `testflight` на PR в `main`, ручной запуск `ios.yml`) несёт
текст из `TESTFLIGHT.txt` — он становится «Что тестировать» (What to Test) у сборки в App Store Connect.

- Перед отправкой **сотри старый текст и напиши заново** (строки с `#` в начале файла не трогай):
  по-русски, только что изменилось с прошлой сборки в TestFlight. Не дописывай к старому.
- Пиши для тестировщика: что нового, что исправлено, что проверить. До 4000 символов.
- CI остановит сборку, если файл пуст или не менялся в отправляемых изменениях
  (`scripts/testflight_notes.py`, шаг «Are the TestFlight notes new?» в `.github/workflows/ios.yml`).
- Любой push в `main`, меняющий не только `*.md`, `e2e/`, `screens/`, — это отправка в TestFlight.
  Значит, в каждом таком push должен быть свежий `TESTFLIGHT.txt`.

Остальное: запуск — `README.md`, состояние работ — `PROGRESS.md`.
