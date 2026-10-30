# Выпуск релиза

## Главное правило

**Пуш в `main` — не выпуск.** Приложение проверяет
`https://api.github.com/repos/99VP/volna/releases/latest` и сравнивает
`Build: N` из описания релиза с `BuildConfig.BUILD_ID`. Пока нового
GitHub Release нет, баннера обновления не будет, даже если код уже в
`main`.

## Нумерация

- `build-number.txt` — внутренний номер сборки. Увеличивается на 1
  при каждом выпуске.
- `versionCode = 10000 + build-number` (например, 122 → 10122).
- `versionName` — человеческая версия (`1.0.22`).
- В настройках показывается `1.0` (major.minor); полная версия,
  `сборка` и `код` — в диагностике.
- В описании релиза обязательно должны быть строки:

```text
<!--
Build: 122
-->
SHA-256 APK: `<64 hex>`
```

Без `Build: N` приложение сравнивает `versionName`; без SHA оно
проверит только подпись.

## Автоматически

```bash
export JAVA_HOME=/home/ps1byte/tools/jdk17
export ANDROID_HOME=/home/ps1byte/tools/android-sdk
export GITHUB_TOKEN=...

# код уже закоммичен в main, release-notes.md содержит новый раздел
tools/release.sh 1.0.22
```

Скрипт:

1. проверяет `keystore.properties`, `GITHUB_TOKEN` и чистый git;
2. увеличивает `build-number.txt`;
3. ставит `versionName` в `app/build.gradle.kts`;
4. запускает `testDebugUnitTest`, `lintDebug`, `assembleRelease`;
5. считает SHA-256, копирует `Volna-<version>.apk`;
6. обновляет `release-notes.md` (`Build`, `SHA-256 APK`) и
   `SHA256SUMS.txt`;
7. проверяет подпись через `apksigner`;
8. коммитит релизные файлы, ставит тег `v<version>`, пушит;
9. создаёт GitHub Release и загружает APK + `SHA256SUMS.txt`.

APK в git не коммитится (`.gitignore`), он прикрепляется к релизу.

## Вручную

```bash
# 1. build-number +1, versionName, release-notes.md (Build/SHA)
export JAVA_HOME=/home/ps1byte/tools/jdk17
export ANDROID_HOME=/home/ps1byte/tools/android-sdk

./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease

APK=app/build/outputs/apk/release/app-release.apk
cp "$APK" Volna-1.0.22.apk
sha256sum Volna-1.0.22.apk
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs Volna-1.0.22.apk

# 2. обновить SHA256SUMS.txt и release-notes.md
# 3. git add/commit/tag/push
# 4. GitHub → Releases → Draft a new release → tag v1.0.22
#    прикрепить APK и SHA256SUMS.txt, вставить release-notes.md
```

## Проверка после выпуска

```bash
curl -sS https://api.github.com/repos/99VP/volna/releases/latest \
  | python3 -c "import json,sys; d=json.load(sys.stdin); print(d['tag_name']); print(d['body'])"
```

В теле должны быть `Build: 122` и правильный SHA-256. На телефоне:
открыть настройки (проверка принудительная) или подождать до 10 минут /
перезапустить приложение. Должен появиться баннер «Доступна версия
1.0.22».

## Если обновление не появилось

- в релизе нет `Build:` или он не больше локального;
- релиз создан как draft;
- GitHub API не открывается без обхода — проверь диагностику;
- проверка закэширована на 10 минут; открой настройки для `force = true`;
- APK не прикреплён к релизу — кнопка «Скачать» уведёт на GitHub.

## Подпись

- `keystore.properties` и `app/volna.keystore` лежат только локально
  и в git не попадают.
- Release без `keystore.properties` теперь падает — debug-ключ для
  релиза не используется.
- Сертификат: `CN=Volna`; SHA-256:
  `9c00518dbe411703a71e987496f4b1aa57bbb58b36175e59dbf583e1845f4c45`.
- Менять ключ нельзя: иначе обновление не установится поверх.
