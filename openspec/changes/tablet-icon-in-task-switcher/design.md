# Design

## Context

На физическом Lenovo TB-J606L (Android 11, API 30, launcher com.tblenovo.launcher), в альбомной ориентации запущена установленная com.example.citygame/.MainActivity версии 1.0 (1). После KEYCODE_APP_SWITCH заголовок задачи №508 показал зелёного Android на сетке. Запуск с NEW_TASK и MULTIPLE_TASK создал задачу №509 с тем же результатом. В настройках Android у того же пакета виден правильный чёрный знак города и цепочки. См. [карточку](recents-before.png) и [сведения о приложении](app-info.png).

В скачанном с устройства base.apk aapt2 обнаружил ic_launcher и ic_launcher_round с PNG-ресурсами и вариантами anydpi-v26 и v33, а также citychain_foreground. Манифест задаёт иконку на уровне приложения. MainActivity не переопределяет task icon. У записи RecentTaskInfo для City Chain зафиксированы iconRes=/0 и iconBitmap=false.

## Goals / Non-Goals

Использовать существующий знак и сохранить название, системную маску, оформление задачи и возврат в игру.

## Decisions

При создании MainActivity явно передать R.mipmap.ic_launcher через setTaskDescription. Начать с ресурсного идентификатора на API 30; для API 33+ использовать Builder, для API 28–32 ресурсный конструктор, на API 24–27 проверить штатный путь и при необходимости использовать совместимый bitmap из существующей иконки. Название брать из app_name. Проверить реальные системные данные и карточку после пересоздания активности.

## Risks / Trade-offs

Пустая иконка задачи допустима для Android. Почему именно Lenovo при подстановке выбирает шаблон, по дампу не установлено; возможен также кеш лаунчера по пакету. Если установлен правильный iconRes, но карточка по-прежнему неверна, сравнить обработку растрового значка из тех же брендовых ресурсов и поведение новой тестовой установки. Критерий исправления — фактический вид карточки на этом Lenovo. [Android TaskDescription](https://developer.android.com/reference/android/app/ActivityManager.TaskDescription)
