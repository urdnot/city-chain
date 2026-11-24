# City Chain — branding

Единственный источник актуальных экспортов: `citychain-v3.svg`. Предыдущие SVG и concepts.png сохраняются как исходные варианты. Adaptive и legacy launcher-ресурсы подключены к приложению явными копиями в app/src/main/res; эта папка остаётся источником экспортов.

## Файлы

- `google-play-icon.png` — 512×512 RGBA8, белый непрозрачный фон, встроенный sRGB, полный квадрат без тени/скругления.
- `android/drawable/citychain_foreground.xml` — чёрный знак на прозрачном фоне, окна и просветы прозрачны.
- `android/drawable/citychain_background.xml` — белый непрозрачный квадрат 108×108dp.
- `android/drawable/citychain_monochrome.xml` — та же маска знака для системной окраски.
- `android/mipmap-anydpi-v26/` — normal/round adaptive XML с foreground/background.
- `android/mipmap-anydpi-v33/` — normal/round XML с дополнительным monochrome.
- `scripts/generate_icons.py` — единый локальный экспорт и проверки.
- `verification.md` — итоговые измерения и проверочные команды.

## Генерация

Нужны Python 3, NumPy, Pillow и локальный Chrome/Chromium. Проверено с Python 3.12.14, NumPy 2.3.5, Pillow 13.0.0. Из корня проекта:

```powershell
python assets/branding/scripts/generate_icons.py --chrome "C:\Program Files\Google\Chrome\Application\chrome.exe"
```

Chrome также определяется автоматически; альтернативный путь — CHROME_BIN. `--previews <папка>` меняет место материалов проверки, по умолчанию build/design-previews/app-icon-adaptive-icon-google-play-icon. Скрипт вычисляет путь проекта из собственного расположения, не обращается к онлайн-конвертерам и не содержит второй независимой копии рисунка. Для новой версии править источник отдельно и заново запускать генерацию.

## Геометрия и размещение

Исходный белый rect не входит в bounds знака. Все translate окон учитываются в экспортных координатах. Белые path окон становятся настоящими отверстиями составного evenOdd-контура; фон не входит в foreground/monochrome. Поэтому системный tint сохраняет окна.

Истинные bounds: [19.41676606, 20.69367537, 180.48243851, 261.09336615]. Размер знака 161.06567245×240.39969078 исходных единиц.

Adaptive: общий scale 0.221171230610, translate (31.8940234640, 22.8384066279). Размер композиции 35.6231×53.1695dp; диагональ bounds 64dp, центр (54,54). Консервативный bbox помещается в безопасный круг r=33dp; ширина не растягивается до 48dp с нарушением пропорций. Foreground и monochrome имеют идентичную маску.

Play: scale 1.90729654136, translate (65.3664692543, −12.7257248520). Ширина знака 307.2px (60%), высота 458.5135px. Поля слева/справа 102.4px, сверху/снизу 26.7433px. **Ширина 60% согласована пользователем вместо рекомендации 65–70%:** при 67% вытянутый знак не помещался по высоте. Векторные размеры точны; растровые bounds зависят от сглаживания.

PNG рендерится увеличенно и уменьшается Pillow. ICC-метаданные или другая версия рендерера могут менять байты файла; повторная геометрия и параметры сохраняются.

## Предпросмотр и подключение

Папка previews содержит увеличенные изображения и варианты 48×48, круглый/скруглённый adaptive, monochrome tint и Play. Adaptive-маски показывают центральную видимую область 72dp из холста 108dp; скруглённая форма иллюстративна, OEM-маски отличаются. Скругления и тени не запечены в Play PNG.

В app/src/main/res скопированы три drawable/citychain_*.xml, normal/round adaptive XML v26/v33 и legacy normal/round PNG в пяти density-папках. Manifest сохраняет icon=@mipmap/ic_launcher и roundIcon=@mipmap/ic_launcher_round. На API24–25 выбираются PNG, на API26–32 — adaptive v26, на API33+ — v33 с monochrome. Старые шаблонные WebP и неиспользуемые launcher drawable удалены.

Legacy PNG строятся из готовых adaptive-слоёв: центральный viewport 72×72dp, скруглённый квадрат для normal и круг для round. Размеры mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi: 48/72/96/144/192px. Снаружи подложки прозрачность, внутри — белый фон и чёрный знак. Play PNG не используется как исходник launcher.

Порядок обновления:

```powershell
python assets/branding/scripts/generate_icons.py
python assets/branding/scripts/generate_legacy_icons.py
```

Затем явно скопировать **только** 7 XML и 10 PNG из android/ в соответствующие app/src/main/res, сохранив относительные пути, и проверить совпадение SHA-256. Одноимённых PNG/WebP одновременно быть не должно. Генераторы не копируют файлы в приложение автоматически и не запускаются из Gradle; обычная Android-сборка не требует Python/Chrome. SVG, concepts.png, Play PNG и скрипты в res не копируются. После синхронизации собрать debug/release и проверить карту квалификаторов ресурсов.

Материалы подключения: build/design-previews/adaptive-icon-connect-to-project (карта копий, legacy previews и verification.md). Публикация Google Play PNG не выполняется.
