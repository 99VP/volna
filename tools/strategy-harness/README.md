# Strategy harness

Проверяет все стратегии из `BypassStrategies.kt` на двух путях:

1. обычный TLS-сервер (стратегия не должна ломать нормальное соединение);
2. наивный SNI-DPI (рвёт соединение, если `youtube.com` виден в первом
   TCP-сегменте).

Запуск:

```bash
# ciadpi нужной версии (0.17.x) должен быть в PATH или задан через CIADPI
CIADPI=/path/to/ciadpi python3 tools/strategy-harness/harness.py
```

Результаты: `/tmp/volna-strategy-harness/results.json`.

Ограничение: loopback не отбрасывает пакеты по TTL, поэтому `--fake`-стратегии
выглядят хуже, чем в реальной сети. Они не входят в авто-цепочку, но остаются
для ручного перебора.
