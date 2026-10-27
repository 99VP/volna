# AGENTS.md

## Цель
Android-медиаплеер «Волна»: музыка, видео. Минимум лишнего, максимум
работоспособности на телефоне без ПК и без VPN.

## Команды
```bash
export JAVA_HOME=/home/ps1byte/tools/jdk17
export ANDROID_HOME=/home/ps1byte/tools/android-sdk
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```
APK: `app/build/outputs/apk/release/app-release.apk`.

## Архитектура
- `:core` — модели (`Track`), без Android.
- `:data` — SharedPreferences, NewPipe, DoH, кэш.
- `:app` — Compose UI, Media3, ByeDPI, обновления.
Подробности — `docs/MODULES.md`.

## Жёсткие правила
- Не добавлять пиратские балансеры, парсеры и встроенные «озвучки». Только
  официальные источники, прямые HLS/MP4 и пользовательские ссылки.
- Аниме-каталога в приложении нет: официальные серии посмотреть нельзя,
  поэтому не возвращать AniList, аниме-экран и связанные кэши.
- Не менять схему создания `MediaSession` в `PlaybackService` без причины:
  кастомный `onConnect`/layout ломает подключение контроллера.
- Музыка важнее документации и комментариев. Проверять поиск, запуск,
  переключение трека, «Похожие» без перезапуска.
- Не трогать текущий трек при перестройке очереди: только хвост.
- `targetSdk = 35`, `minSdk = 29`, подпись — `CN=Volna`.
- При выпуске: поднять `build-number.txt`, проверить `lintDebug`, собрать release,
  обновить `SHA256SUMS.txt` и GitHub Release.
- Секреты и `keystore.properties` не коммитить.

## Стиль
- Короткие комментарии только там, где неочевидно.
- Не раздувать README/доки без запроса.
- Новые функции — с тестом или ручным сценарием проверки.
