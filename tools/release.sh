#!/usr/bin/env bash
# Сборка и публикация релиза «Волны».
#
#   tools/release.sh 1.0.12 [release-notes.md]
#
# Требования:
#   - keystore.properties рядом с settings.gradle.kts;
#   - JAVA_HOME и ANDROID_HOME (или стандартные пути ниже);
#   - GITHUB_TOKEN с доступом к репозиторию;
#   - чистый git status для отслеживаемых файлов (код уже закоммичен).
#
# Скрипт поднимает build-number.txt, меняет versionName, собирает
# подписанный release, считает SHA-256, обновляет release-notes.md и
# SHA256SUMS.txt, коммитит релизные файлы, ставит тег и создаёт
# GitHub Release с APK и SHA256SUMS.txt.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VERSION="${1:-}"
NOTES="${2:-release-notes.md}"
REPO="${REPO:-99VP/volna}"

if [[ -z "$VERSION" ]]; then
    echo "usage: $0 <version> [notes-file]" >&2
    exit 2
fi
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "version must look like 1.2.3" >&2
    exit 2
fi
if [[ ! -f keystore.properties ]]; then
    echo "keystore.properties not found" >&2
    exit 1
fi
if [[ -z "${GITHUB_TOKEN:-}" ]]; then
    echo "GITHUB_TOKEN is required" >&2
    exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
    echo "python3 is required" >&2
    exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
    echo "tracked files are modified; commit code changes first:" >&2
    git status --short
    exit 1
fi

export JAVA_HOME="${JAVA_HOME:-/home/ps1byte/tools/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-/home/ps1byte/tools/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

CURRENT_BUILD="$(tr -dc '0-9' < build-number.txt)"
NEXT_BUILD=$((CURRENT_BUILD + 1))
printf '%s\n' "$NEXT_BUILD" > build-number.txt

python3 - "$VERSION" <<'PY'
import pathlib
import sys

version = sys.argv[1]
path = pathlib.Path("app/build.gradle.kts")
text = path.read_text(encoding="utf-8")
old = 'versionName = "'
count = text.count(old)
if count != 1:
    raise SystemExit(f"expected one versionName, found {count}")
start = text.index(old) + len(old)
end = text.index('"', start)
path.write_text(text[:start] + version + text[end:], encoding="utf-8")
PY

./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain

APK="app/build/outputs/apk/release/app-release.apk"
OUT="Volna-$VERSION.apk"
[[ -s "$APK" ]] || { echo "APK not built" >&2; exit 1; }
cp "$APK" "$OUT"
SHA="$(sha256sum "$OUT" | awk '{print $1}')"

python3 - "$NOTES" "$NEXT_BUILD" "$SHA" <<'PY'
import pathlib
import re
import sys

notes, build, sha = sys.argv[1], sys.argv[2], sys.argv[3]
path = pathlib.Path(notes)
text = path.read_text(encoding="utf-8")

if re.search(r"Build:\s*\d+", text):
    text = re.sub(r"Build:\s*\d+", f"Build: {build}", text, count=1)
else:
    text += f"\n<!--\nBuild: {build}\n-->\n"

if re.search(r"SHA-256 APK:\s*`?[a-f0-9]{64}`?", text, re.I):
    text = re.sub(
        r"SHA-256 APK:\s*`?[a-f0-9]{64}`?",
        f"SHA-256 APK: `{sha}`",
        text,
        count=1,
        flags=re.I,
    )
else:
    text += f"\nSHA-256 APK: `{sha}`\n"

path.write_text(text, encoding="utf-8")
PY

printf '%s  %s\n' "$SHA" "$OUT" > SHA256SUMS.txt

APKSIGNER="$ANDROID_HOME/build-tools/36.0.0/apksigner"
if [[ -x "$APKSIGNER" ]]; then
    "$APKSIGNER" verify --print-certs "$OUT" | head -4
fi

git add build-number.txt app/build.gradle.kts "$NOTES"
git commit -m "Волна $VERSION"
git tag -a "v$VERSION" -m "Волна $VERSION"
git push origin HEAD "v$VERSION"

PAYLOAD="$(mktemp)"
trap 'rm -f "$PAYLOAD" /tmp/volna-release.json' EXIT
python3 - "$VERSION" "$NOTES" "$REPO" > "$PAYLOAD" <<'PY'
import json
import pathlib
import sys

version, notes, repo = sys.argv[1], sys.argv[2], sys.argv[3]
body = pathlib.Path(notes).read_text(encoding="utf-8")
print(json.dumps({
    "tag_name": f"v{version}",
    "name": f"Волна {version}",
    "body": body,
    "draft": False,
    "prerelease": False,
}))
PY

curl -sS -f --retry 3 --retry-delay 2 -X POST \
    -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/$REPO/releases" \
    -d @"$PAYLOAD" > /tmp/volna-release.json

UPLOAD_URL="$(python3 - /tmp/volna-release.json <<'PY'
import json
import sys
print(json.load(open(sys.argv[1], encoding="utf-8"))["upload_url"].split("{")[0])
PY
)"

curl -sS -f -X POST \
    -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Content-Type: application/vnd.android.package-archive" \
    --data-binary @"$OUT" \
    "$UPLOAD_URL?name=$OUT" > /dev/null

curl -sS -f --retry 3 --retry-delay 2 -X POST \
    -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Content-Type: application/vnd.android.package-archive" \
    --data-binary @"$OUT" \
    "$UPLOAD_URL?name=$OUT" > /dev/null

if ! curl -sS -f --retry 3 --retry-delay 2 -X POST \
    -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Content-Type: text/plain" \
    --data-binary @SHA256SUMS.txt \
    "$UPLOAD_URL?name=SHA256SUMS.txt" > /dev/null; then
    echo "warning: SHA256SUMS.txt upload failed; upload it manually" >&2
fi

echo "Released v$VERSION"
echo "APK: $OUT"
echo "SHA-256: $SHA"
echo "Build: $NEXT_BUILD"
