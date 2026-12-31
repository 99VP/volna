# Апелляция в Google Play Защиту

Подать апелляцию может только владелец Google-аккаунта: форма требует вход в
Google и подтверждение почты. Заполните её вручную по ссылке:

https://support.google.com/googleplay/android-developer/contact/protectappeals

Поля формы и готовый текст ниже. Google отвечает на апелляции только на
английском языке. Решение окончательное, ответ обычно не приходит.

## Поля

- Email address: ваш адрес Google.
- Developer name: 99VP (или ваше имя разработчика).
- Application package name: `com.volna.player`
- SHA256 Hash of the apk of the uploaded file on Virus Total:
  `090b91b63731bca2af7947131041060f79cc381e15dc2c3bf989c18d6d5d86c9`
  (это SHA-256 файла `Volna-1.0.45.apk`. Если форма требует именно файл с
  VirusTotal, загрузите APK на https://www.virustotal.com и вставьте тот же
  хеш.)
- Additional information to support your appeal: текст ниже.

## Текст для поля Additional information (английский)

```
I am the developer of Volna (package com.volna.player), an open-source
(GPL-3.0) calm music player for Android distributed as a signed APK through
GitHub Releases:
https://github.com/99VP/volna/releases/latest
Source code:
https://github.com/99VP/volna

Google Play Protect shows the "Recommended app scan" warning on every install
and update because the app is distributed outside Google Play. Volna has no
accounts, no ads, no analytics and no tracking SDKs. It does not load code at
runtime and does not download DEX or native libraries from the network.

Security facts:
- APK signing certificate SHA-256:
  9c00518dbe411703a71e987496f4b1aa57bbb58b36175e59dbf583e1845f4c45 (CN=Volna).
- SHA-256 of the current APK (version 1.0.45, versionCode 10143):
  090b91b63731bca2af7947131041060f79cc381e15dc2c3bf989c18d6d5d86c9
- Release APKs are built from the public source with R8, signed with a stable
  release key, and the in-app updater verifies SHA-256 and the signing
  certificate before opening the system installer.
- Permissions: INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS, READ_MEDIA_AUDIO,
  READ_EXTERNAL_STORAGE (Android 12 and lower), REQUEST_INSTALL_PACKAGES (only
  for in-app updates from GitHub Releases).
- No SMS, contacts, location, camera, microphone, accessibility service,
  overlay, device admin, MANAGE_EXTERNAL_STORAGE, QUERY_ALL_PACKAGES or VPN
  service.
- The app includes an open-source local SOCKS5/HTTP proxy (ByeDPI, built from
  source with the NDK) that runs on 127.0.0.1 to improve connectivity on some
  networks. It is not a VPN and sends no data to the developer.
- The app is a media player built on Android Media3/ExoPlayer. Users play
  music from YouTube, SoundCloud and local files.

Please review Volna and remove the false-positive warning so users can install
and update the app normally.
```

## Кратко для себя

- Пользователь может нажать «Установить без проверки», установка при этом
  проходит.
- Отключить системное окно кодом приложения нельзя.
- После подачи апелляции решение приходит не всегда, повторно подавать с тем
  же APK обычно бессмысленно.
