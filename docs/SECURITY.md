# Безопасность, разрешения и Play Protect

Этот файл фиксирует аудит APK и решения, чтобы новая сессия не сломала
функции «на всякий случай». Полный манифест и история — в git.

## Разрешения

| Разрешение | Зачем | Решение |
|---|---|---|
| `INTERNET` | стриминг, поиск, GitHub, локальный прокси | оставить |
| `ACCESS_NETWORK_STATE` | проверка сети/прокси | оставить |
| `WAKE_LOCK` | явного `setWakeMode` нет; выбрано оставить | не трогать без теста |
| `FOREGROUND_SERVICE` | сервис плеера | оставить |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Android 14+ | оставить |
| `POST_NOTIFICATIONS` | плеер/обновления, runtime | оставить |
| `READ_MEDIA_AUDIO` | локальная музыка Android 13+ | оставить |
| `REQUEST_INSTALL_PACKAGES` | самообновление из GitHub | оставить для APK-сборки |
| `READ_EXTERNAL_STORAGE` (`≤ 32`) | локальная музыка на старых Android | оставить |

Нет: `READ_SMS`, `RECEIVE_SMS`, `SEND_SMS`,
`BIND_ACCESSIBILITY_SERVICE`, `SYSTEM_ALERT_WINDOW`,
`BIND_DEVICE_ADMIN`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`,
`BIND_VPN_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`.

`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` добавляет AndroidX; это
signature-level, не пользовательское разрешение.

## Компоненты

- `MainActivity` — лаунчер и `volna://watch`; внешние ссылки проверяются,
  незнакомые хосты требуют подтверждения.
- `PlaybackService` — `exported=false`, `mediaPlayback`.
- `FileProvider` — `exported=false`, только папки обновлений.
- `androidx.startup.InitializationProvider` и
  `ProfileInstallReceiver` — стандартные AndroidX; receiver защищён
  системным `android.permission.DUMP`.

`android:extractNativeLibs="true"` появляется из-за
`jniLibs { useLegacyPackaging = true }` и нужен, чтобы `libxray.so`
лежал в `nativeLibraryDir` и мог быть запущен. Менять на `false` нельзя
без потери Xray.

## Exec/load

| Файл | Вызов | Источник | chmod |
|---|---|---|---|
| `net/ByeDpiProxy.kt` | `System.loadLibrary("volna_byedpi")` | `libvolna_byedpi.so`, CMake из `app/src/main/cpp` | не нужен |
| `net/XrayCore.kt` | `ProcessBuilder(nativeLibraryDir/libxray.so, ...)` | `jniLibs/arm64-v8a/libxray.so` | `setExecutable(true)` |

Нет `Runtime.exec`, `Os.exec`, `DexClassLoader`, `PathClassLoader`,
`InMemoryDexClassLoader`, `System.load`, `chmod`-шелла.
В C-коде нет `system/popen/execve/dlopen`.

Xray запускается только из `nativeLibraryDir`; конфиг лежит в
`filesDir/xray/config.json` и является конфигурацией, не кодом.
Подписка Xray может скачать этот конфиг, но не исполняемый файл.

ByeDPI — JNI-библиотека, локальный SOCKS5 на `127.0.0.1`. Это **не**
Android VPN: класса `VpnService` и `BIND_VPN_SERVICE` нет, трафик других
приложений не перехватывается.

## Самообновление

- Проверка метаданных GitHub — автоматическая, без скачивания APK.
- Скачивание и установка — только по кнопке пользователя.
- Проверяются: размер, SHA-256 из релиза, подпись APK, package name,
  versionCode.
- Затем открывается системный установщик. Скрытой установки нет.
- `REQUEST_INSTALL_PACKAGES` нужен только для этого.

## Подпись

- Release использует `signingConfigs.release` + `keystore.properties`.
- Без keystore release-сборка падает; debug-ключ для релиза запрещён.
- Текущий сертификат: `CN=Volna`, SHA-256
  `9c00518dbe411703a71e987496f4b1aa57bbb58b36175e59dbf583e1845f4c45`.
- R8 включён; `-renamesourcefileattribute` убран. R8 — оптимизация,
  а не замена подписи.

## Про Play Protect

Предупреждение «файл не проверен / неизвестный разработчик / установить
всё равно» — это стандартный экран для любого APK вне Google Play, а не
приговор антивируса. VirusTotal чист. Полностью убрать его без Google
Play/allowlist нельзя.

Что повышает внимание:

- `REQUEST_INSTALL_PACKAGES` + скачивание APK;
- большой исполняемый `libxray.so` и `extractNativeLibs=true`;
- локальный DPI-обход/прокси;
- удалённая подписка Xray.

Это осознанные функции. Не удалять без подтверждения. Для Google Play
понадобится отдельный flavor без самообновления (и, вероятно, без
Xray).

## Текст для апелляции (English)

```text
App: Volna — music player for Android
Package: com.volna.player
Version: 1.0.12 (Build 112)
SHA-256: <fill after build>
Distribution: GitHub Releases, open source: https://github.com/99VP/volna
License: GPL-3.0

Volna is a music player with no ads, no analytics and no accounts. It does not
collect personal data. It requests only Internet/network state, notifications,
read access to local audio files, and REQUEST_INSTALL_PACKAGES for its own
user-initiated update. It does not request SMS, contacts, location, camera,
microphone, accessibility, overlay, device-admin, MANAGE_EXTERNAL_STORAGE or
QUERY_ALL_PACKAGES.

The app does not implement Android VpnService and does not request
BIND_VPN_SERVICE. Its optional DPI-bypass feature is a local SOCKS5 proxy bound
to 127.0.0.1 (ByeDPI, and optionally a user-supplied Xray/VLESS configuration).
It does not intercept device-wide traffic and does not route traffic through
servers operated by the developer. The proxy is disabled by default and uses
only a binary packaged inside the APK.

The app can update itself from its own GitHub Releases. The APK is downloaded
only after the user taps "Update", verified against SHA-256 and the release
signing certificate (CN=Volna), and then opened in the system package installer.
There is no silent installation.

VirusTotal: clean. Please re-check the file and whitelist it if possible.
```

```text
This is a false positive. Volna is an open-source Android music player
(GPL-3.0), distributed via GitHub Releases:
https://github.com/99VP/volna

It contains no ads, analytics or tracking. It requests no SMS, accessibility,
overlay, device-admin or MANAGE_EXTERNAL_STORAGE permissions. The optional
DPI-bypass is a local SOCKS5 proxy on 127.0.0.1; the app does not implement
VpnService and does not intercept device-wide traffic. Self-update APKs are
verified by SHA-256 and the release certificate before the system installer is
opened. SHA-256: <fill after build>.
```

## Ручные шаги

- загрузить APK на VirusTotal;
- отправить false-positive в Google Play Protect;
- проверить установку на Android 10/13/15/16, 360 dp, тёмная/светлая
  тема, шрифт 1.0/1.3;
- для Google Play — отдельная сборка без `REQUEST_INSTALL_PACKAGES`,
  без самообновления и, вероятно, без Xray.
