# Модули и функции

Проект разбит на Gradle-модули. Пакеты оставлены прежними (`com.volna.player.*`),
поэтому переносы не ломают импорты.

## `:core` — чистые модели

Kotlin/JVM, без Android. Здесь нет UI, сети и SharedPreferences.

- `Track.kt` — трек/видео: локальный файл, YouTube, SoundCloud, ссылка.
- `MusicFilter.kt` — фильтр песен: отсекает миксы, подкасты, сборники;
  нормализует исполнителя/название; помогает подбору «Моя волна».

## `:data` — данные и сеть

Android-библиотека. Здесь всё, что ходит в сеть или хранит данные.

- `SettingsStore.kt` — темы, качество, обход DPI, звук игр.
- `LibraryStore.kt` — избранное, плейлисты, история музыки, очередь видео,
  кэш трендов, статистика вкуса.
- `OnlineRepository.kt` — музыка: YouTube/SoundCloud через NewPipeExtractor,
  тренды, чарты Shazam/Apple/Deezer, «Моя волна», похожие треки, потоки.
- `DoH.kt` — DNS-over-HTTPS для YouTube/SoundCloud, прогрев и кэш.

## `:app` — приложение и UI

- `ui/WatchScreen.kt` — видеоплеер: DASH/HLS/progressive, качество, скорость,
  полноэкранный режим и очередь.
- `ui/Screens.kt` — музыкальные экраны: поиск, тренды, «Волна», телефон,
  плейлисты, плеер, настройки.
- `ui/VolnaRoot.kt` — нижняя навигация; настройки — крайняя правая вкладка.
- `ui/theme/Theme.kt` — 10 палитр и анимация волны.
- `player/PlayerViewModel.kt` — состояние плеера, очередь, подбор, обновления.
- `playback/*` — Media3/ExoPlayer, MediaSession, уведомление, кэш аудио.
- `net/*` — ByeDPI, локальный HTTP-прокси, проверка VPN, DoH-маршрутизация.
- `update/*` — проверка GitHub Releases, скачивание, проверка SHA-256/подписи,
  установка только после действия пользователя.
- `data/*` (в `:app` остались) — локальная музыка, загрузчик файлов,
  игры, `VolnaDownloader` (связывает NewPipe с локальным обходом DPI).

## Где что искать по функциям

| Функция | Основной код |
|---|---|
| Поиск музыки | `:app PlayerViewModel.search`, `:data OnlineRepository.search` |
| Тренды | `:data OnlineRepository.trending`, `:app TrendingScreen` |
| «Моя волна» | `:app PlayerViewModel.buildTaste`, `:data OnlineRepository.myWave` |
| Локальная музыка | `:app LocalLibrary`, `PhoneScreen` |
| Видео/YouTube | `:app WatchScreen`, `:data OnlineRepository.resolveVideo` |
| Темы | `:app theme/Theme.kt`, `SettingsStore.theme` |
| DPI-обход | `:app net/ProxyRuntime`, `:data VolnaDownloader`, `cpp/byedpi` |
| Обновления | `:app update/UpdateChecker`, `UpdateDownloadManager` |

## targetSdk 36 и зависимости

`targetSdk 36` — актуальный уровень Android 16. Для sideload-раздачи он
не обязателен, но приложение уже использует edge-to-edge и 16-КБ
выравнивание нативных библиотек. После перехода проверять на реальном
устройстве: predictive back, edge-to-edge, foreground service,
уведомления и локальные файлы.

Зависимости (Compose 2024.09, Media3 1.5.1) пока не обновлялись: обновление
Media3/Compose — отдельный регрессионный прогон, а не «поставил новую версию и
надеюсь». Обновлять имеет смысл после тестов на устройстве.

## Сборка

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Модули: `:core` → `:data` → `:app`.
