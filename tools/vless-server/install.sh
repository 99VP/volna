#!/usr/bin/env bash
# Минимальный VLESS + Reality сервер на чистом Debian/Ubuntu VPS.
# Запуск: sudo bash install.sh
# Результат: /root/volna-vless.txt со ссылкой для Волны.
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
    echo "Запусти от root: sudo bash install.sh"
    exit 1
fi

if ! command -v curl >/dev/null 2>&1; then
    apt-get update
    apt-get install -y curl openssl
fi

if ! command -v xray >/dev/null 2>&1; then
    echo "Устанавливаю Xray (официальный установщик XTLS)…"
    bash -c "$(curl -fsSL https://github.com/XTLS/Xray-install/raw/main/install-release.sh)" @ install
fi

SNI="${SNI:-www.google.com}"
PORT="${PORT:-443}"

UUID="$(xray uuid)"
KEYS="$(xray x25519)"
PRIVATE_KEY="$(printf '%s\n' "$KEYS" | awk -F': ' '/PrivateKey:/{print $2}')"
PUBLIC_KEY="$(printf '%s\n' "$KEYS" | awk -F': ' '/PublicKey:/{print $2}')"
SHORT_ID="$(openssl rand -hex 8)"

if [ -z "$PRIVATE_KEY" ] || [ -z "$PUBLIC_KEY" ]; then
    echo "Не удалось сгенерировать ключи Reality"
    exit 1
fi

mkdir -p /usr/local/etc/xray
cat >/usr/local/etc/xray/config.json <<EOF
{
  "log": { "loglevel": "warning" },
  "inbounds": [
    {
      "listen": "0.0.0.0",
      "port": ${PORT},
      "protocol": "vless",
      "settings": {
        "clients": [
          { "id": "${UUID}", "flow": "xtls-rprx-vision" }
        ],
        "decryption": "none"
      },
      "streamSettings": {
        "network": "tcp",
        "security": "reality",
        "realitySettings": {
          "dest": "${SNI}:443",
          "serverNames": [ "${SNI}" ],
          "privateKey": "${PRIVATE_KEY}",
          "shortIds": [ "${SHORT_ID}" ]
        }
      }
    }
  ],
  "outbounds": [ { "protocol": "freedom" } ]
}
EOF

xray run -test -c /usr/local/etc/xray/config.json

systemctl enable xray >/dev/null 2>&1 || true
systemctl restart xray

IP="$(curl -4 -fsS --max-time 10 https://api.ipify.org || hostname -I | awk '{print $1}')"
LINK="vless://${UUID}@${IP}:${PORT}?encryption=none&security=reality&sni=${SNI}&fp=chrome&pbk=${PUBLIC_KEY}&sid=${SHORT_ID}&spx=%2F&type=tcp&flow=xtls-rprx-vision#Volna"

printf '%s\n' "$LINK" >/root/volna-vless.txt
chmod 600 /root/volna-vless.txt

cat <<EOF

Готово.

Ссылка для Волны (Настройки → VLESS):
$LINK

Она сохранена в /root/volna-vless.txt

Проверь:
- порт ${PORT}/tcp открыт в облачном firewall провайдера;
- systemctl status xray;
- не делись ссылкой: в ней UUID от твоего сервера.

EOF
