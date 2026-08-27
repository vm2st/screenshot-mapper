# Screenshot Mapper

Android-приложение на Kotlin с AccessibilityService, которое строит чёрно-белую wireframe-схему текущего экрана по дереву доступности.

## Что реализовано

- Package/applicationId/namespace: `com.vm2st.screenshotmapper`.
- Kotlin-only новые файлы.
- `AccessibilityService` собирает `UiNode(left, top, right, bottom, text, className, depth)` из `rootInActiveWindow`.
- Генерация PNG через `Bitmap.createBitmap` + `Canvas`:
  - оттенки серого по глубине в диапазоне 200..50;
  - прямоугольники для обычных элементов;
  - овалы для почти квадратных Image/Circle элементов;
  - перенос текста по словам и уменьшение шрифта, чтобы текст оставался внутри блока.
- Сохранение файлов во внутреннюю папку `files/Pictures` и шаринг через `FileProvider`.
- UI: кнопка захвата, переключатель перехода в настройки Accessibility, предпросмотр ImageView, список последних 10 схем в памяти, FAB быстрого захвата внутри приложения.
- Локализация: `values/strings.xml` и `values-ru/strings.xml`.
- MaterialComponents DayNight тема, AMOLED-чёрный фон в night-теме.
- Min API 21.

## Сборка

1. Откройте проект в Android Studio.
2. Дождитесь синхронизации Gradle.
3. Выполните:

```bash
./gradlew :app:assembleDebug
```

APK будет в:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Установка и запуск

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

После запуска:

1. Нажмите переключатель `Accessibility service` / `Сервис доступности`.
2. В системных настройках включите `Screenshot Mapper`.
3. Вернитесь в приложение и нажмите `Capture screen` / `Захватить экран`.
4. Сгенерированная схема появится в предпросмотре; последнюю схему можно отправить через кнопку Share.

## Примечание о проверке в песочнице

В этой среде Gradle Wrapper попытался скачать `gradle-9.4.1-bin.zip`, но внешний доступ к `services.gradle.org` недоступен (`UnknownHostException`). Поэтому полную локальную сборку здесь выполнить невозможно. Проект подготовлен для сборки в Android Studio/локальной среде с доступом к Gradle distribution и зависимостям.


## Исправление Gradle plugin classpath conflict

В `app/build.gradle.kts` Kotlin-плагин подключён как `id("org.jetbrains.kotlin.android")` без версии. Это устраняет ошибку Gradle: plugin is already on the classpath with an unknown version. Версия Kotlin всё ещё оставлена в version catalog для окружений, где она нужна, но модуль приложения больше не запрашивает её повторно.


## Исправление unresolved reference в dependencies

Зависимости в `app/build.gradle.kts` заменены с version-catalog aliases на прямые Maven coordinates, чтобы Android Studio/Gradle не ругались на `libs.androidx.activity.ktx`, `libs.androidx.lifecycle...` и `libs.kotlinx...` при неполной синхронизации каталога версий.


## Capture UI cleanup and Telegram note

- Removed the in-app capture button and the round in-app FAB because they only capture the app itself.
- Quick capture should be done only from the Accessibility overlay button or the persistent notification.
- Generic container labels such as `FrameLayout`, `ViewGroup`, `RecyclerView` are no longer printed as text over the wireframe; they are still drawn as geometry when bounds exist.
- Telegram may expose message text as non-accessible/custom-rendered content on some screens. AccessibilityService cannot read text that the target app does not expose. To recover such hidden text reliably, the next architecture step is MediaProjection screenshot + on-device OCR; Accessibility alone cannot legally/technically extract it.


## Regression rollback

Rolled back the Telegram regression introduced in `screenshot-mapper-project-ui-telegram-bounds-fixes.zip`: removed `FLAG_INCLUDE_NOT_IMPORTANT_VIEWS`, because on Telegram it caused the service to receive/draw a huge full-screen `FrameLayout` instead of the previously useful accessible nodes. Kept UI cleanup and quick-capture-only flow.


## Unlimited saved files / last 10 in UI

Generated PNG files are never deleted by the app. The repository stores the full URI history in SharedPreferences without truncating it, but exposes only `take(10)` to the UI, so the app shows the latest 10 schemes while all files remain in `Pictures/ScreenshotMapper`.
