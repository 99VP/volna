# Волна

Спокойный медиаплеер для Android. Без аккаунтов, рекламы и аналитики.
Всё, что делает приложение, остаётся на телефоне.

## Play Protect

Android предупреждает об APK, установленных не из Google Play. Это
предупреждение об источнике, а не результат проверки файла. Приложение
подписано стабильным ключом, а SHA-256 APK можно сверить с релизом.

Если Play Protect ошибочно считает Волну вредоносной, у Google есть
[апелляция](https://support.google.com/googleplay/android-developer/answer/2992033).

## Сборка

Нужны JDK 17, Android SDK 35, CMake 3.22.1 и NDK 27.2.12479018.

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

APK: `app/build/outputs/apk/release/app-release.apk`.

## Лицензия

GNU General Public License v3.0. См. [LICENSE](LICENSE).
Третьи стороны — в [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
