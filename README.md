# OpenPost — приложение на Superizer

Android, iOS и wasm. Superizer — опубликованный релиз из GitHub Packages
(https://github.com/adminization/superizer, версия в `gradle/libs.versions.toml`). GitHub Packages требует
токен даже для чтения публичного пакета: токен с `read:packages` в `~/.gradle/gradle.properties`:

```properties
SuperizerPackagesUsername=<логин GitHub>
SuperizerPackagesPassword=<токен>
```

Собрать с локальным checkout Superizer вместо релиза: `SUPERIZER_DIR=/путь/к/superizer ./gradlew …`.

Сервер для приложения (ветка `mobile-app` репозитория openpost) пока не опубликован.
Что сделано и чем проверено — `PROGRESS.md`.

```
composeApp/       оболочка: регистрация приложений, подключения (OpSession), точки входа
iosApp/           Xcode-проект: SwiftUI-обёртка, Info.plist, XCUITest-проход
op-contract/      id приложений, конфиги переходов и ссылки, интерфейс сессии
op-data/          mobile API, GraphQL v2, живые обновления (SSE), модели, капча
op-kit/           тема, компоненты, RU + EN, плеер, выбор файла, QR-сканер
apps/openpost/    основное приложение
apps/video-editor/   правки по видео
apps/photo-editor/   метки на картинке
apps/assistant/      чат с агентом сервера (ассистент adminizer)
e2e/              проходы в браузере (Playwright) и на эмуляторе (adb)
```

## Сервер (локальный, тестовые данные)

```bash
cd openpost-staging                 # ветка mobile-app
devtools/mobile-dev/run.sh          # пересоздать данные и запустить оба сервера (~2 мин)
devtools/mobile-dev/run.sh stop
```

| Сервер | Аккаунты |
|---|---|
| http://localhost:17280 (с капчей) | anna@example.com / anna-dev-2026 · bob@example.com / bob-dev-2026 |
| http://localhost:17281 | anna@example.com / anna-second-2026 · carol@example.com / carol-dev-2026 |

QR: вход в веб → меню аватара → «Подключить приложение» (`/profile/app`).

## Ассистент

Приложение «Ассистент» (`apps/assistant`) — чат с тем же агентом, что `/assistant` в вебе (ассистент adminizer, модель
`openpost-assistant`): диалоги, вызовы инструментов, Markdown, ссылки на экраны. Он открывается из «Ещё» и с главной
проекта, когда сервер сообщил `assistant: true` в `GET /api/mobile/about`, и работает под тем подключением, из которого
открыт. Права — группа «OpenPost users» на сервере (иначе чат отвечает, к кому обратиться). Как это устроено на сервере —
`layers/app-openpost-mobile-api/README.md` («Ассистент»). Ссылка: `openpost://app/assistant/chat?conn=<id>&c=<диалог>`.

- Приложение знает только токен устройства: каждый запрос идёт на `<сервер>/api/mobile/assistant/agent/…` с
  `Authorization: Bearer opm_…`, а сессию adminizer и cookie держит сервер. Поэтому чат работает и в браузерной (wasm)
  сборке, где страница cookie отправить не может, и один токен устройства — всё, что нужно отозвать.
- Права проверяются на каждый запрос: выход из группы или отзыв токена действуют сразу; 401 разлогинивает подключение,
  403 и 503 показываются словами сервера.
- Ассистент не одобряет и не отклоняет публикации — это решение человека, сервер не даёт ему этих действий.
- Остановить идущий ответ нельзя: «Стоп» только перестаёт читать (у adminizer нет отмены запуска).
- Ссылки в ответах на страницы проекта (`/project/<id>/review`, …) открывают тот же экран приложения; остальные — в браузере.
  OpenPost — стартовое приложение Superizer и корень: под ним ничего не лежит, поэтому «Назад» с открытого так экрана
  в чат не возвращает. Стрелка в шапке чата и системное «Назад» на его первом экране открывают то, откуда чат вызвали.
- Чат на весь экран, со своей шапкой (стрелка «назад», название диалога, сервер — если подключений несколько, модель
  и расход токенов, «Диалоги», «Новый диалог»), как у редакторов; отступы под статус-бар и клавиатуру — его собственные.
- Слова самого агента (приветствие, подсказки, плейсхолдер) adminizer берёт из языка учётной записи, а не из языка
  приложения, поэтому в английском приложении они могут быть русскими; слова приложения следуют его языку.

Живой тест с настоящим транспортом (сервер с `OPENPOST_AI_ENABLED=true` и подставным LLM за ним):

```bash
OPENPOST_LIVE_ASSISTANT=http://127.0.0.1:17290 ./gradlew :apps:assistant:desktopTest --rerun
```

Прогулки: Android — `python3 -I e2e/assistant_android.py` (эмулятор и стенд), браузер —
`xvfb-run -a node e2e/assistant_web.mjs` (wasm-сборка на `:8090`, `STAND=<сервер>`); снимки — `screens/android-assistant/`,
`screens/web-assistant/`.

## Приложение

```bash
# браузер
./gradlew :composeApp:wasmJsBrowserDevelopmentExecutableDistribution
cd composeApp/build/dist/wasmJs/developmentExecutable && python3 -I -m http.server 8090 --bind 127.0.0.1
# → http://localhost:8090/

# Android
./gradlew :composeApp:assembleDebug
adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
adb reverse tcp:17280 tcp:17280 && adb reverse tcp:17281 tcp:17281   # localhost устройства → эта машина
```

Ссылки:

- `openpost://app/openpost/open?at=<путь экрана>` — любой экран OpenPost (`c/<conn>/p/<project>/…`);
- `openpost://app/video-editor/edits?conn=&project=&pub=&net=&v=&t=&note=&view=`;
- `openpost://app/photo-editor/marks?conn=&project=&pub=&net=&media=&mark=&view=`;
- `openpost://connect?v=1&server=&code=&name=` — то, что в QR.

В браузере ссылка передаётся как `?link=<openpost://…, percent-encoded>`. `conn` — локальный id устройства; если он
неизвестен, подключение находится по id проекта.

## Лента и сторис

«Лента» — посты всех площадок так, как их покажут сами площадки, один за другим, как в соцсети. Открывается на весь
экран (без шапки и вкладок приложения) из «Ещё», с боковой панели планшета и из блока сторис наверху «Главной» и
«Общей сводки».

- Без выбранного проекта — все проекты всех подключений, по одному запросу `variants(filter)` без `projectId` на сервер.
- При входе Лента открывает «Входящие» с постами на согласовании, у агента и с ошибками публикации. Утверждённые
  переходят в «Запланировано», а вышедшие появляются в «Опубликовано».
- `rankFeed` чередует ждущие решения (дольше всех ждущие первыми, ошибки с ними) и посты у агента.
  Площадки одной публикации и посты одного проекта распределяются по Ленте. У каждой площадки своя карточка,
  в которой можно листать вбок другие площадки той же публикации из загруженного списка.
- После утверждения карточка уходит из «Входящих», новые карточки встают наверх. Фильтры состояния,
  формата и площадки сбрасываются при новом входе или запуске.
- ✦ — лист «Что сделать с постом»: слова агенту на доработку прямо сверху и все действия поста в его состоянии.
- Просмотр на весь экран (`op/ui/screens/Viewer.kt`), как в X и TikTok, — тап по сторис или по видео в Ленте. Видео
  играет сразу и по кругу; смахнуть вверх — следующее, вниз — предыдущее; тап — пауза и дальше; линия внизу — перемотка;
  звук — вверху. Внизу подпись, решение и ✦. Редактор правок открывает только кнопка «Правки». В браузере — колесо,
  ↑ ↓, пробел, M, Esc.
  - Листается то, откуда открыли: сторис — ждущие решения, Лента — её порядок и её фильтр. После решения на сторис
    следующая открывается сама.
  - Соседние страницы готовятся заранее. Видео — лёгкая копия: `GET /media/<id>/url?variant=play`; сервер, который её
    ещё не знает (400), отдаёт оригинал. Ссылка живёт час, истёкшая подписывается заново сама.
  - Редактор — отдельное приложение, и возврат из него создаёт OpenPost заново: место в Ленте, порядок листания и
    «без звука» переходят через `OpStore.visit()`, а если приложение выгружено — фильтр берётся из ссылки.

Ссылки: `feed`, `c/<conn>/p/<project>/feed?st=&fmt=&net=&item=&sheet=`, `stories/c/<conn>/variant/<id>`,
`c/<conn>/p/<project>/stories/variant/<id>`; просмотр, открытый из Ленты, — с `?src=feed&st=&fmt=&net=`.

Проходы — на свежих данных стенда, каждому устройству своя пара серверов (они утверждают посты):
- браузер: `DEVICE=phone xvfb-run -a node e2e/feed_web.mjs`, то же с `DEVICE=tablet` → `screens/web-feed/`; другие
  адреса — `APP_URL`, `SERVER_URL`, `SECOND_URL`, один шаг — `ONLY=<часть названия>`;
- iPhone: `iosAppUITests/WalkTests/test9FullScreenVideo` (`TEST_RUNNER_LINK_VIDEOS`);
- Android: `python3 -I e2e/viewer_android.py`.

## Android: APK с GitHub, обновляется сам

Сборка `github` (`release` + `composeApp/src/androidGithub`) раз в 6 часов на выходе на передний план смотрит
релизы этого репозитория, берёт новейший `android-<versionCode>` с `update.json` и предлагает «Вышла сборка N».
В Настройках — раздел «Обновления». Механизм — Superizer `updates` (с 0.13.0, `docs/05-host-api.md` §Updates).
`release` и `debug` его не содержат ни кодом, ни разрешением `REQUEST_INSTALL_PACKAGES` (будущая сборка
для Google Play: Play запрещает обновляться мимо него).

- CI: `.github/workflows/android.yml` — на push в `main` (и вручную) собирает `assembleGithub`, проверяет подпись,
  пакет, versionCode, ресиверы, пишет `update.json` из самого APK и публикует релиз
  `android-<1000 + run_number>` (`openpost-<N>.apk` + `update.json`). Падает, если разрешение попало в `release`.
- Секреты репозитория: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
  `ANDROID_KEY_PASSWORD`. Без них workflow зелёный и ничего не публикует.
- Push: секрет `GOOGLE_SERVICES_JSON_BASE64` (`base64 -w0 google-services.json` проекта Firebase `openpost`, клиент
  `app.openpost`). Без него APK собирается и работает, но уведомления не приходит; файл не коммитится
  (`composeApp/google-services.json` в `.gitignore`). Как завести проект, ключ APNs и сервисный аккаунт сервера —
  в репозитории сервера, `layers/app-openpost-mobile-api/PUSH.md`.
- **Ключ подписи — навсегда.** Обновление ставится, только если подпись APK совпадает с установленной; потеря или
  смена ключа = все переустанавливают приложение один раз. Установку из Play (переподписана Google) GitHub-APK
  поверх не обновит — приложение так и скажет.
- Репозиторий должен оставаться публичным: релизы читаются без токена.
- Локально: `composeApp/keystore.properties` (в `.gitignore`: storeFile, storePassword, keyAlias, keyPassword) или те же
  переменные `ANDROID_KEYSTORE_FILE`…; `./gradlew :composeApp:assembleGithub`. Проверка:
  `aapt2 dump badging <apk> | grep INSTALL_PACKAGES` — есть в `github`, нет в `release`.
- На телефоне: поставить APK из релиза, выпустить следующую сборку (push в `main`), открыть приложение — диалог;
  или Настройки → «Обновления» → «Проверить обновления». Не предлагает — есть ли `update.json` в релизе, не
  draft/prerelease ли он, совпадает ли тег с `versionCode`, не нажимали ли «Позже» для этой сборки.

## Уведомления («ждёт согласования»)

Сервер присылает push, когда вариант ушёл на согласование: владельцу проекта и администраторам, кроме того, кто
отправил сам. Устройство регистрирует FCM-токен на сервере каждого подключения (`PUT /api/mobile/devices/me/push`,
`OpenPostHost`); тап по уведомлению открывает публикацию — `openpost://app/openpost/notice?server=…&user=…&project=…&pub=…`
(по адресу сервера и id человека приложение находит своё подключение: локальные id серверу неизвестны).

- FCM-сервис, разрешение и токен — в Superizer `host` (`PushUse.Alerts` у `OpenPostApp`, контракт 5): спрашивает системное
  разрешение при первом открытии OpenPost. Канал Android — `openpost-approvals`.
- Android — готов; iOS (Firebase SDK в Swift-таргете, `GoogleService-Info.plist`, `aps-environment`, ключ APNs) — следующим шагом.
- Без `google-services.json` сборка проходит, push нет. Проверка слепка: подставной `composeApp/google-services.json`
  (клиент `app.openpost`) и `./gradlew :composeApp:assembleDebug` — плагин подключён, манифест несёт `SuperizerMessagingService`.

## iOS

Собирается только на Mac (Xcode; JDK 17; Android SDK с любой платформой — Gradle без него не настраивает проект).
Bundle ID, имя и команда — `iosApp/Configuration/Config.xcconfig`; для симулятора команда не нужна.

```bash
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' build

# проход по симулятору на удалённом Mac: серверы подняты и только что засеяны на этой машине,
# скрипт сам копирует код, пробрасывает порты по SSH и проверяет результаты на сервере
OPENPOST_MAC=user@mac python3 -I e2e/ios.py iphone      # или ipad; снимки → screens/ios/
```

**Для App Store этого Xcode мало**, если он старше 26: с 28.04.2026 Apple принимает только сборки с iOS 26 SDK.

### TestFlight

Push в `main` (или метка `testflight` на PR в `main`) собирает iOS-сборку и отправляет её в TestFlight
(`.github/workflows/ios.yml`). **Перед каждой отправкой `TESTFLIGHT.txt` очищается и пишется заново, по-русски:**
что изменилось с прошлой сборки. Этот текст попадает в TestFlight как «Что тестировать»; без нового текста CI
сборку не отправит.

## Проверки

```bash
./gradlew desktopTest checkDependencyRules                 # unit и контрактные тесты, правила зависимостей
OPENPOST_LIVE=1 ./gradlew :op-data:desktopTest --rerun     # против dev-серверов

# браузер (нужны серверы и статика на :8090); перед actions.mjs и stage2.mjs пересоздать данные
cd e2e
xvfb-run -a node stage2.mjs      # переходы, ссылки, «Назад», перезапуск
xvfb-run -a node actions.mjs     # действия с проверкой на сервере
xvfb-run -a node screens.mjs     # каждый экран по ссылке, телефон и планшет → screens/web/

# эмулятор или устройство
python3 -I e2e/stage2_android.py && python3 -I e2e/actions_android.py
```

Браузерные проходы идут в headed Chromium под Xvfb с Mesa: headless (SwiftShader) на снимках теряет canvas вокруг
`<video>`.
