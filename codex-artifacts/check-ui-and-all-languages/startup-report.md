# Startup observations

Physical SM-A256B/API36, actual QA release; installed APK SHA equals candidate APK. Three process-cold and three same-process repeated samples per RU/UK/EN. No forced disk cache reset. AI reply delay is excluded: each measurement ends at the initial playable input before a human move.

**Method limit:** session samples are host tap-to-first UIAutomator dump plus screenshot upper bounds. The approximately 3.2-second floor is dominated by UI dump/capture overhead; these values must not be represented as engine startup latency. Android app cold-launch timings are separately retained in `logs/timing-*-am-start.txt`. No p95 estimated from three samples. No new startup SLA.

```json
{
  "ru": {
    "process-cold": {
      "values_ms": [
        3226.4808998443186,
        3213.592499960214,
        3221.320299897343
      ],
      "median_ms": 3221.320299897343,
      "max_ms": 3226.4808998443186
    },
    "same-process-repeat": {
      "values_ms": [
        3302.4864001199603,
        3323.6263999715447,
        3275.5602998659015
      ],
      "median_ms": 3302.4864001199603,
      "max_ms": 3323.6263999715447
    }
  },
  "uk": {
    "process-cold": {
      "values_ms": [
        3191.883800085634,
        5106.904400046915,
        3200.3240999765694
      ],
      "median_ms": 3200.3240999765694,
      "max_ms": 5106.904400046915
    },
    "same-process-repeat": {
      "values_ms": [
        3295.0798999518156,
        3280.6370998732746,
        3300.3988000564277
      ],
      "median_ms": 3295.0798999518156,
      "max_ms": 3300.3988000564277
    }
  },
  "en": {
    "process-cold": {
      "values_ms": [
        3212.015100289136,
        3260.7377003878355,
        3223.338699899614
      ],
      "median_ms": 3223.338699899614,
      "max_ms": 3260.7377003878355
    },
    "same-process-repeat": {
      "values_ms": [
        3324.112500064075,
        3298.9608999341726,
        3285.232599824667
      ],
      "median_ms": 3298.9608999341726,
      "max_ms": 3324.112500064075
    }
  }
}
```

Original RU/Easy/Notebook selection restored. No records saved during timing. APK/AAB/SQLite sizes and ZIP contribution: catalog-package-report.json.

## Тёплый запуск приложения — завершено

Кандидат01, тот же SM-A256B/API36, пользовательский release, 3 образца на язык. AM-start с пересозданием Activity при сохранённом процессе; одинаковый PID до/после и фактический LaunchState=WARM во всех 9 случаях. Это отдельное измерение, не повторный старт игровой сессии.

| Язык | Образцы TotalTime, ms | Медиана | Max |
|---|---|---:|---:|
| RU | 101 / 89 / 81 | 89 | 101 |
| UK | 91 / 71 / 81 | 81 | 91 |
| EN | 89 / 73 / 81 | 81 | 89 |

Сырые данные: candidate-01/warm-app-samples.json и logs/warm-app-measurements.txt. Исходный язык восстановлен, тема/сложность/рекорды не менялись. Таким образом получены 9 cold app, 9 WARM app и 18 session upper-bound образцов. Замеры C1 сохранены для C2: единственная правка касается эффекта записи завершённого IME-измерения в игре, путь запуска меню не менялся. Точные задержки движка этими внешними измерениями не заявляются.
