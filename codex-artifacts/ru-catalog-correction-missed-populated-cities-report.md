# Крупные EN-города без русского имени: отчёт выгрузки

Дата: 2026-11-18. Активный каталог: `english-min15000-v1`. Население взято из локального снимка GeoNames, не является оценкой на дату отчёта.

## Результат

Основной файл: [ru-catalog-correction-missed-populated-cities.tsv](ru-catalog-correction-missed-populated-cities.tsv).
Три колонки: `geonameid`, `asciiname`, `russian_name`. UTF-8 без BOM, LF, табуляция. Одна строка на geonameid; сортировка по population DESC, затем geonameid ASC.

- EN присутствует, RU полностью отсутствует, population **строго >50000**: 3040 городов.
- Исключено по цифрам в asciiname: 46 уникальных ID.
- В итоговом файле: **2994 города**.
- `source_ru`: 3 — современное имя из локального GeoNames, пригодность проверена существующим русским профилем.
- `proposed_ru`: 65 — отдельно предложенный русский вариант, без внешнего подтверждения официального написания.
- `transliteration_draft`: 2926 — механическая черновая транслитерация с языковыми эвристиками по стране; требуется ручной просмотр.

[Происхождение каждой русской формы](ru-catalog-correction-missed-populated-cities-provenance.tsv) содержит geonameid, страну, население, русский вариант, метод, alternateNameId при наличии и замечание. Основной TSV не содержит дополнительных столбцов.

**Переводы и транслитерации — предложения для проверки, а не готовые официальные имена или утверждённые записи каталога.** Семантическая/экспертная проверка всех 2994 форм не проводилась. Внешние переводчики и интернет-источники не использовались.

## Отбор

```sql
SELECT c.id,c.population,c.countryCode FROM cities c
WHERE c.population>50000
AND EXISTS (SELECT 1 FROM city_names n WHERE n.cityId=c.id AND n.language='en')
AND NOT EXISTS (SELECT 1 FROM city_names n WHERE n.cityId=c.id AND n.language='ru')
ORDER BY c.population DESC,c.id ASC
```

Языковое присутствие проверялось по любой записи city_names, а не только по каноническому имени. Несколько EN aliases не размножают строки. Любой существующий RU alias исключает город из выборки. Одноимённые разные geonameid сохраняются отдельно.

Asciiname взято без изменения из третьей колонки cities5000.txt, присоединённой по geonameid. Оно не заменялось каноническим EN-именем. Старый english-only-cities-at-least-50000.md использует >=50000 и canonical EN; он не использован как источник и не изменён.

### Цифры в asciiname

Исключаются любые десятичные цифры; отдельные корректные канонические римские числа 1–3999 в верхнем регистре; их порядковые формы с e/er/eme/ème; самостоятельные Unicode Roman числовые знаки. Токены разделяются пробелами, дефисами или пунктуацией. Буквенные подстроки внутри обычного слова не проверяются; Liv/Liverpool сохраняются. Английские aliases на решение не влияют.

Фильтр синтаксический. В частности, `Jose C. Paz` исключён, потому что самостоятельная `C` распознаётся как римское число. Это возможное ложное совпадение с инициалом сохранено для ручного просмотра; специальных исключений из согласованного правила не добавлено.

Проверки на маленьких данных: population50000 не проходит, 50001 проходит; RU alias исключает; два EN имени оставляют один ID; Sector12/IV/XVe/XIIIe/Ⅳ исключаются, Liv/Liverpool/Civic/IIII сохраняются. Неканоническое IIII не распознаётся как корректное римское число.

## Русские варианты

Связанные ru alternateNames прочитаны из локального alternateNamesV2.txt одним потоковым проходом. Historic исключены; будущие, истёкшие, некорректные периоды также исключаются, дата проверки: **2026-11-12**. Среди пригодных имён порядок: preferred, short, отсутствие colloquial, меньший alternateNameId. Это политика подготовки черновика, существующая RU import policy не менялась.

У 22 выбранных городов нашлись кандидаты ru после проверки флагов/периодов. Существующий русский профиль проверил 23 строки: 3 пригодны, 20 непригодны. Ещё 13 исторических RU-имён отсеяны до этой проверки. Пригодные имена: Тольятти (482283, alternateNameId1989954), Узловая (477494, 5957416), Абовян (617026, 1715303).

При отсутствии пригодного source ru использованы индивидуальные предложения либо черновая транслитерация. Для китайского применяется разбор пиньиня на слоги, для японского — сочетания ромадзи; для ряда других стран — локальные сочетания букв. Диакритика исходного имени может теряться в asciiname, поэтому страновые эвристики не гарантируют верного произношения. Собственные имена не переводились автоматически по смыслу.

## Проверка результата

Независимая проверка заново выполнила SQL с IN/NOT IN, присоединила исходные asciiname и отдельно применила числовой фильтр. Полное упорядоченное сравнение ID/asciiname с итогом: **0 расхождений**.

Подтверждены: три непустые ячейки в каждой строке; положительные уникальные ID; русский текст с кириллицей для каждого города; исходные asciiname; требуемая сортировка; отсутствие запрещённых цифр; полное соответствие provenance и списка исключений; UTF-8/LF без BOM и управляющих символов в полях. Визуально просмотрен начальный фрагмент таблицы.

Дополнительная проверка существующим русским игровым профилем: 2938 итоговых форм проходят; **56 не проходят**. Непригодность не удаляет город из запрошенного чернового списка: часто причина в сохранённой пунктуации или форме с уточнением. Их перечень приведён ниже. Эта проверка оценивает допустимость символов и игровых букв, а не правильность русского перевода.

Android/Gradle, полный импорт, регрессионная матрица и подключение новых имён не выполнялись. Изменены только результаты выгрузки и статус задач OpenSpec. SHA DB, manifest, cities5000.txt и alternateNamesV2.txt до/после совпали.

## Входные SHA256

| Файл | SHA256 |
|---|---|
| app\src\main\assets\catalog\cities-ru.sqlite | `bdf6a3127c0aad00c1ce78bd8e774379fcaa23b9cae3d061d9032f457b3969b6` |
| app\src\main\assets\catalog\catalog-manifest.json | `e88b8c56e1ac561b3fab56cde1e648092f500dcc0570d38f5a6e29712711fcee` |
| geo-names\cities5000.txt | `f2f686ab023a9424073644fe2dd5ccdcbb1073cd290c5ffeb955819080fb98b4` |
| geo-names\alternateNamesV2.txt | `44ac5d6dd00dacefa71406af51a1d59d3c1c557c337852a149f074f86dfaa423` |

SHA256 основного TSV: `1283095664f818bb180fce548215d2588ffa0ee7ce8cbb3ad29bb1e6ebde33f9`.

Проверки выполнены временными средствами в build/ru-catalog-correction: prepare.py (отбор), ValidateRussian.java (реальный русский профиль), export.mjs (заполнение и TSV), verify.py (независимая проверка). Исходные hashes проверены до и после; фиксация SQLite read-only. Эти средства не входят в приложение.

## Исключённые asciiname

Машиночитаемый список: [exclusions.tsv](ru-catalog-correction-missed-populated-cities-exclusions.tsv).

| geonameid | asciiname | Причина |
|---|---|---|
| 353219 | 6th of October City | decimal_digit |
| 12076997 | Jose C. Paz | roman_token:C |
| 2970479 | Paris 15 Vaugirard | decimal_digit |
| 3015772 | Paris 13 Gobelins | decimal_digit |
| 3029372 | Paris 19 Buttes-Chaumont | decimal_digit |
| 3034610 | Paris 17 Batignolles-Monceau | decimal_digit |
| 13607966 | Circoiscrizione II | roman_token:II |
| 2986082 | Paris 11 Popincourt | decimal_digit |
| 2983854 | Paris 12 Reuilly | decimal_digit |
| 2989781 | Paris 14 Observatoire | decimal_digit |
| 13607972 | Circoiscrizione VIII | roman_token:VIII |
| 13607967 | Circoiscrizione III | roman_token:III |
| 13607969 | Circoiscrizione V | roman_token:V |
| 7284842 | Budapest III. keruelet | roman_token:III |
| 1157290 | Ban I Chang | roman_token:I |
| 7284830 | Budapest XIII. keruelet | roman_token:XIII |
| 13607970 | Circoiscrizione VI | roman_token:VI |
| 12432977 | Riacho Fundo II | roman_token:II |
| 13607968 | Circoiscrizione IV | roman_token:IV |
| 7284831 | Budapest IV. keruelet | roman_token:IV |
| 7284836 | Budapest XVIII. keruelet | roman_token:XVIII |
| 13607971 | Circoiscrizione VII | roman_token:VII |
| 7284843 | Budapest II. keruelet | roman_token:II |
| 2473626 | Le Kram | roman_ordinal:Le |
| 13546318 | Le Sud-Ouest | roman_ordinal:Le |
| 3020216 | Paris 10 Entrepot | decimal_digit |
| 12432965 | Sobradinho II | roman_token:II |
| 7284826 | Budapest VIII. keruelet | roman_token:VIII |
| 7284832 | Budapest XV. keruelet | roman_token:XV |
| 8656395 | Cam Le | roman_ordinal:Le |
| 13607965 | Circoiscrizione I | roman_token:I |
| 7284841 | Budapest XVII. keruelet | roman_token:XVII |
| 8335333 | Electronic City Phase I | roman_token:I |
| 7284839 | Budapest XXI. keruelet | roman_token:XXI |
| 7284833 | Budapest XVI. keruelet | roman_token:XVI |
| 2508002 | Ain M'Lila | roman_token:M |
| 2357109 | Nioko I | roman_token:I |
| 7284840 | Budapest XX. keruelet | roman_token:XX |
| 7284835 | Budapest XIX. keruelet | roman_token:XIX |
| 2989487 | Paris 09 Opera | decimal_digit |
| 7284823 | Budapest XII. keruelet | roman_token:XII |
| 2988623 | Paris 05 Pantheon | decimal_digit |
| 3179337 | Cava De Tirreni | roman_ordinal:De |
| 13526890 | Downtown DC | roman_token:DC |
| 7284890 | Marseille 10 | decimal_digit |
| 7284838 | Budapest XXII. keruelet | roman_token:XXII |

## Формы, требующие проверки пригодности перед импортом

| geonameid | asciiname | Русский черновик |
|---|---|---|
| 12492662 | Mianzhu, Deyang, Sichuan | Мяньчжу, Дэян, Сычуань |
| 1867377 | Unch'on-up | Унчх'он-уп |
| 3717560 | Saint-Michel de l'Atalaye | Саинт-Мичел де л'Аталае |
| 4394870 | Lee's Summit | Ли'с Суммит |
| 282926 | Modi'in Makkabbim Re'ut | Моди'ин Маккаббим Ре'ут |
| 8403618 | Bai'anba | Бай'аньба |
| 1871537 | Samch'on | Самчх'он |
| 4401242 | O'Fallon | О'Фаллон |
| 8201275 | Hawr al 'Anz | Хавр ал 'Анз |
| 1832830 | Yangp'yong | Янп'ён |
| 356000 | Hawsh 'Isa | Хавш 'Иса |
| 288789 | Barka' | Барка' |
| 9075170 | Bur Fu'ad | Бур Фу'ад |
| 286590 | Sama'il | Сама'ил |
| 1871932 | Pongch'on-up | Пончх'он-уп |
| 326355 | Welk'it'e | Велк'ит'е |
| 12242643 | Al Matar al 'Atiq | Ал Матар ал 'Атик |
| 359953 | Ash Shuhada' | Аш Шухада' |
| 293807 | Ra'anana | Ра'анана |
| 1844191 | Hongch'on | Хончх'он |
| 331163 | Mek'i | Мек'и |
| 1842859 | Koch'ang | Кочх'ан |
| 293690 | Rosh Ha'Ayin | Рош Ха'Айин |
| 332880 | K'olito | К'олито |
| 3464713 | Dias d'Avila | Диас д'Авила |
| 1799100 | Pan'an | Пань'ань |
| 6618486 | Dainava (Kaunas) | Даинава (Каунас) |
| 110619 | Abu 'Arish | Абу 'Ариш |
| 10295350 | San Carlo All'Arena | Сан Карло Алл'Арена |
| 1806422 | Jiang'an | Цзян'ань |
| 2036579 | Ji'an | Цзи'ань |
| 2523665 | Quartu Sant'Elena | Кварту Сант'Елена |
| 2042718 | Myongch'on | Мёнчх'он |
| 1713857 | Enrique B. Magalona | Енрикве Б. Магалона |
| 1868578 | T'aet'an-up | Т'ает'ан-уп |
| 326116 | Wik'ro | Вик'ро |
| 344282 | 'Alemaya | 'Алемая |
| 6543862 | Villeneuve-d'Ascq | Вилленёве-д'Аскк |
| 110312 | Ad Dir'iyah | Ад Дир'иях |
| 2891621 | Kempten (Allgaeu) | Кемптен (Аллгэу) |
| 1846095 | Chinch'on | Чхинчх'он |
| 1806167 | Jian'ou | Цзянь'оу |
| 601417 | Oltinko`l | Олтинко`л |
| 330425 | Mot'a | Мот'а |
| 12324233 | Jing'an | Цзин'ань |
| 11549784 | la Nova Esquerra de l'Eixample | ла Нова Ескерра де л'Еиксампле |
| 1860122 | Kan'onjicho | Кан'ондзитё |
| 126082 | Kut-e 'Abdollah | Кут-е 'Абдоллах |
| 13132452 | 'Ardamata | 'Ардамата |
| 288899 | Bahla' | Бахла' |
| 361119 | 'Izbat 'Ali as Sayyid | 'Избат 'Али ас Саййид |
| 358683 | Bulaq Abu al 'Ila | Булак Абу ал 'Ила |
| 7160204 | City of Milford (balance) | Китй оф Милфорд (баланке) |
| 358769 | Birkat as Sab' | Биркат ас Саб' |
| 248382 | Ma'an | Ма'ан |
| 328962 | Sek'ot'a | Сек'от'а |

Эти имена автоматически не подключены. Исправление русской выборки и её последующая приёмка требуют отдельного изменения.
