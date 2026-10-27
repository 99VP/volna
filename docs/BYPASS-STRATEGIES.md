# Проверка стратегий обхода

Все стратегии из `BypassStrategies.kt` прогнаны локальным harness-ом:

1. обычный TLS-сервер с самоподписанным сертификатом `www.youtube.com`;
2. наивный DPI-прокси: рвёт соединение, если `youtube.com` виден в первом TCP-сегменте.

Запуск: `tools/strategy-harness/harness.py` (см. README рядом).

## Результаты

| # | Стратегия | Обычный TLS | Наивный DPI |
|---:|---|:---:|:---:|
| 0 | split 1+s + disorder 3+s | да | да |
| 1 | disorder 1 | да | да |
| 2 | split 1+s | да | да |
| 3 | disorder 1 + fake | нет | да |
| 4 | fake ttl 4 | нет | нет |
| 5 | fake ttl 2 | нет | нет |
| 6 | fake ttl 8 | нет | нет |
| 7 | split 1+s + tlsrec 1+s | да | да |
| 8 | tlsrec 1+s | да | нет |
| 9 | split 1+s + tlsrec 2+s | да | да |
| 10 | oob 1+s + disorder 1 | да | да |
| 11 | disoob 1+s | да | да |
| 12 | split 2+s + disorder 5+s | да | да |
| 13 | split 1 + disorder 3 | да | да |
| 14 | disorder 1 + drop-sack | нет | нет |
| 15 | fake + split + disorder | нет | нет |
| 16 | split x2 + disorder | да | да |
| 17 | tlsrec + fake | нет | нет |
| 18 | fake SNI google + disorder | нет | нет |
| 19 | fake SNI google + split | да | нет |
| 20 | multi-split disorder | да | да |
| 21 | short split+disorder | да | да |
| 22 | oob + disorder | да | да |
| 23 | fake SNI rand + disorder | нет | да |
| 24 | fake SNI rand + tlsrec | нет | нет |
| 25 | fake ttl 7 + tlsminor | нет | нет |
| 26 | disorder multi 2 | да | да |
| 27 | disorder oob 2 | да | да |
| 28 | split x2 + tlsminor | да | да |
| 29 | fake tlsrec se | нет | нет |
| 30 | MTS YouTube fix | да | да |
| 31 | yt new fix | да | да |
| 32 | zaprett default | да | да |
| 33 | speed test 2 | да | да |

## Вывод

- В авто-цепочку входят только стратегии, прошедшие **оба** теста.
- `--fake`-варианты на loopback часто ломают обычный TLS (TTL не истекает),
  поэтому они оставлены для ручного перебора, а не для стандартной цепочки.
- Курированные `MTS YouTube fix`, `yt new fix`, `zaprett default` и
  `speed test 2` проходят оба теста и используются как первый выбор.
- В двух прогонах fake-SNI дал разный результат — ещё одна причина не ставить
  fake в автоматическую цепочку.
- `drop-sack`, `tlsminor` и часть fake-SNI комбинаций не прошли обычный TLS
  и исключены из автоматического запуска.
