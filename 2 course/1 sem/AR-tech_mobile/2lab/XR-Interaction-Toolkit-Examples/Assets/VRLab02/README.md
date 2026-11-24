# Лабораторная работа №2 — Основы виртуальной реальности
## VR Energy Lab: материалы, звук, анимация, физические силы

**Формат:** лёгкое дополнение (overlay) к официальному Unity-проекту `XR-Interaction-Toolkit-Examples`.

**Важно:** этот архив не содержит гигабайтные ассеты исходного проекта и **не является отдельным самостоятельным Unity-проектом**. Он добавляет полностью подготовленную игровую логику и редакторский генератор своей VR-сцены в официальный проект. Генерация происходит в Unity одним пунктом меню. Если преподаватель требует запуск именно примеров Unity — исходная сцена при этом сохраняется.

Оригинал: https://github.com/Unity-Technologies/XR-Interaction-Toolkit-Examples

Проверенная структура на 25.10.2026: `XR Interaction Toolkit Examples 3.4.0`, `Unity 6000.3`, пакеты `com.unity.xr.interaction.toolkit = 3.4.0`, `com.unity.xr.openxr = 1.16.1`, `com.unity.inputsystem = 1.16.0`. Это значения из официальных README, `ProjectVersion.txt` и `Packages/manifest.json` репозитория, а не дополнительные версии, которые нужно вручную менять.

## 1. Что именно сделано

| Пункт лабораторной | Где реализован | Что наблюдать |
| --- | --- | --- |
| Запуск XR Interaction Toolkit Examples | Официальная `Assets/XRI_Examples/Scenes/XRI_Examples_Main.unity` | 10 демостанций XR Interaction Toolkit |
| Взаимодействие с объектом VR-контроллером | XR Grab Interactable на `ENERGY CORE` | Grip — взять кристалл; Trigger — активировать |
| Изменение материала | `VREnergyCore.RefreshMaterial()` | По нажатию Trigger кристалл меняет цвет |
| Звук | `VREnergyCore.CreateTone()`, `AudioSource.Play()` | Пространственный электронный звук при активации |
| Анимация | `VREnergyCore.Update()` | Постоянное вращение и краткий импульс масштаба |
| Применение физических сил | `VREnergyCore.FirePhysicsProjectile()` | `Rigidbody.AddForce(..., ForceMode.Impulse)` запускает шар |
| Бонус | `VRTarget.OnCollisionEnter()` | При попадании счётчик HITS увеличивается |
| Бонус | `VRLabDiagnostics` | Диагностика XR в консоли и в меню Unity |
| Бонус | редакторский `VRLab02SceneBuilder` | Создание сцены, материалов, света и связей одним нажатием |

Все наши C#-скрипты прокомментированы по-русски. Не нужны Unity Asset Store, сторонние 3D-модели, звуковые файлы или платные пакеты.

## 2. Установка — пошагово (Windows)

1. Установите **Unity Hub**. В Hub установите **Unity Editor 6000.3** (лучше **6000.3.0f1**, версию, указанную в исходном `ProjectVersion.txt`). Для сборки под Windows добавьте модуль **Windows Build Support (IL2CPP)**.
2. На GitHub откройте https://github.com/Unity-Technologies/XR-Interaction-Toolkit-Examples , нажмите **Code → Download ZIP**. Распакуйте архив, например в `D:\Unity\XR-Interaction-Toolkit-Examples`. Если используете Git: `git clone --depth 1 https://github.com/Unity-Technologies/XR-Interaction-Toolkit-Examples.git` (мелкая история; сами ассеты всё равно скачиваются).
3. В Unity Hub нажмите **Add project from disk**, выберите именно папку исходного проекта (в ней должны лежать `Assets`, `Packages`, `ProjectSettings`). Откройте проект. Дождитесь завершения импорта пакетов/шейдеров.
4. Убедитесь, что базовый пример открывается: `Assets/XRI_Examples/Scenes/XRI_Examples_Main.unity`. Это отдельно необходимо по заданию.
5. **Скопируйте из этого архива папку `Assets/VRLab02` внутрь папки `Assets` исходного Unity-проекта**. Должен получиться путь `D:\Unity\XR-Interaction-Toolkit-Examples\Assets\VRLab02\Editor\VRLab02SceneBuilder.cs`.
6. Альтернативно для копирования на Windows: откройте PowerShell в папке этого архива и запустите `./Tools/Install-Overlay.ps1 -ProjectPath 'D:\Unity\XR-Interaction-Toolkit-Examples'` (если PowerShell запрещает запуск скриптов, используйте обычное копирование папки).
7. Вернитесь в Unity, дождитесь компиляции (внизу пропадёт индикатор прогресса). Сверху в меню выберите **VR Lab 02 → 1. Build or Rebuild Energy Lab Scene**.
8. Появится готовая сцена `Assets/VRLab02/Scenes/VRLab02_EnergyLab.unity`. Генератор также поставит её **первой в Build Settings / Build Profiles**. Запустите **VR Lab 02 → 2. Validate Open Scene**. В Console должно появиться `PASS`.
9. Откройте эту сцену двойным нажатием, если она ещё не открыта, и нажмите **Play**.

**Не надо** заменять `Packages/manifest.json` или вручную добавлять XR Origin: генератор использует оригинальный prefab **Complete XR Origin Set Up Variant**, содержащий VR-камеру, контроллеры и Input Actions.

### Если меню VR Lab 02 не появилось

Откройте **Window → General → Console**, проверьте первые красные ошибки. Убедитесь, что файлы расположены в `Assets/VRLab02`, а вы открыли исходный проект, а не папку этого ZIP. Если ошибки связаны с отсутствующим `UnityEngine.XR.Interaction.Toolkit`, дождитесь загрузки пакетов официального проекта или проверьте Package Manager.

### Если появляется «missing XR rig»

В исходном проекте должен быть prefab с именем `Complete XR Origin Set Up Variant` (официальный README кратко называет его Complete Set Up). Генератор сначала ищет именно его в `Assets/XRI_Examples`. Если у вас другая ветка оригинального репозитория, версия 1.x/2.x, или изменённая структура — вернитесь на актуальную ветку `main` версии 3.4.0. Мы намеренно **не генерируем** сцену с поддельными контроллерами без рабочего XRI-рига.

## 3. Запуск VR-шлема

### HTC VIVE (проводной PC VR)

1. Подключите шлем, контроллеры, базовые станции и кабели по инструкции конкретной модели HTC; проверьте отслеживание в SteamVR.
2. Установите и запустите **SteamVR**, в настройках SteamVR выберите его **OpenXR Runtime** (в разных версиях это может находиться в Settings → OpenXR / Developer).
3. В Unity: **Edit → Project Settings → XR Plug-in Management**, на вкладке **PC, Mac & Linux Standalone** включите **OpenXR**. Откройте **OpenXR → Project Validation**, устраните ошибки (`Fix` / `Fix All`, где применимо). Выберите профиль контроллера, совместимый со шлемом.
4. Запустите SteamVR и сцены Unity в режиме Play. На контроллере **Grip** захватывает кристалл, **Trigger** активирует его.

Инструкции: https://www.vive.com/au/support/vive/category_howto/about-the-headset.html , https://developer.vive.com/resources/openxr/unity/tutorials/setup-and-installation/getting-started-with-openxr/

### HP Reverb / Reverb G2

**Существенное ограничение на октябрь 2026:** семейство HP Reverb требует Windows Mixed Reality. Microsoft удалила WMR начиная с Windows 11 **24H2**. По официальной информации HP, для работы нужен Windows 11 **23H2 или более ранняя поддерживающая WMR система**, и поддержка WMR завершается в ноябре 2026. **На Windows 11 24H2+ штатный запуск HP Reverb не получится исправить настройкой Unity.**

На совместимой старой ОС: настройте Windows Mixed Reality Portal, WMR для SteamVR/SteamVR, убедитесь, что шлем работает в VR-приложении, настройте совместимый OpenXR runtime и включите OpenXR в Unity.

Источники: https://support.hp.com/gb-en/document/ish_10013170-10013236-16 и https://learn.microsoft.com/en-us/windows/whats-new/removed-features

## 4. Управление

| Действие | VR-контроллер | В редакторе Unity без шлема |
| --- | --- | --- |
| Осмотреть сцену | Двигать головой в шлеме | Посмотреть вкладку Scene (мышью) |
| Взять энергетический кристалл | Grip (через direct/ray interactor) | Только через настроенный XR Simulator, если он включён |
| Сменить материал, включить звук, анимацию и выстрелить шаром | Trigger **при удержании кристалла** | `Space` в активной Game-вкладке |
| Вывести числа в Console | `VRLabDiagnostics.PrintStatus()` из кода/Inspector | Клавиша `H` |
| Проверить структуру | — | `VR Lab 02 → 2. Validate Open Scene` |

**Важно:** тест `Space` существует только в Unity Editor (`#if UNITY_EDITOR`). Это проверка игровой логики, а не имитация реального захвата VR-контроллером. Для демонстрации работы в шлеме требуется правильный XR runtime и физическое оборудование. В собранной игре `Space` не активирует кристалл.

## 5. Как устроена сцена

```text
VRLab02_EnergyLab
├── OFFICIAL XRI - Complete XR Origin Set Up Variant (XR Origin + Controllers)  [из репозитория Unity]
├── 01 - Room and stage
│   ├── Floor / Back wall / Side walls / Floor grid
│   ├── Display pedestal
│   └── Target stand
├── 02 - Instructions and status
│   ├── VR ENERGY LAB
│   ├── Grip / Trigger подсказки
│   └── HITS: 0
├── 03 - Physics target                            [VRTarget, Collider]
├── 04 - ENERGY CORE [XR Grab + Activate]         [Rigidbody, Collider,
│   │                                               XRGrabInteractable,
│   │                                               AudioSource, VREnergyCore]
│   ├── Animated visual (rotate and pulse)
│   │   ├── Crystal mesh / material changes       [Renderer]
│   │   ├── Crystal facet
│   │   └── Rotating halo 1/2
│   └── Projectile muzzle +forward
├── 05 - Directional light
├── Pedestal point light
└── 06 - Runtime diagnostics                     [VRLabDiagnostics]
```

Сцена находится перед пользователем по направлению **+Z**. Кристалл на стойке примерно на расстоянии **1,9 м** от XR Origin, мишень — **4,4 м**. Если при запуске ваш XR runtime установил другое начало координат, используйте телепорт/перемещение штатного XRI prefab либо в режиме редактора поменяйте позиции стойки/шлема.

### Что происходит после Trigger

```text
[VR Controller Trigger]                       [Editor: Space]
              |                                     |
   XRGrabInteractable.activated            Keyboard.current.spaceKey
              |                                     |
              +------------+------------------------+
                           v
                 VREnergyCore.Activate()
                           |
          +----------------+--------------------+
          |                |                    |
    Renderer.material   AudioSource.Play()   Pulse animation
          |                |                    |
          +----------------+--------------------+
                           |
              FirePhysicsProjectile()
                           |
        Rigidbody.AddForce(direction * 1.2, Impulse)
                           |
             Collision with VRTarget
                           |
                HITS counter + flash
```

Число `1.2` — значение импульса, передаваемое в `AddForce`. Масса сферы `0.12` кг. При отсутствии столкновений изменение скорости равно `1.2 / 0.12 = 10` м/с; далее траекторию определяют гравитация и столкновения Unity Physics.

## 6. Файлы, что за что отвечает

- `Assets/VRLab02/Scripts/VREnergyCore.cs`: события активации XRI, переключение материалов, генерация звука, плавное вращение и пульс, создание физического шара. **Главный файл для защиты**.
- `Assets/VRLab02/Scripts/VRProjectile.cs`: маркер игрового снаряда, чтобы не считать случайное столкновение мишени попаданием.
- `Assets/VRLab02/Scripts/VRTarget.cs`: обнаружение столкновений, начисление очков, временный эффект попадания.
- `Assets/VRLab02/Scripts/VRLabDiagnostics.cs`: сообщения о состоянии в Console и тест клавишей `H`.
- `Assets/VRLab02/Editor/VRLab02SceneBuilder.cs`: генератор Unity-сцены, света, геометрии и материалов; использует исходный XR-предустановленный prefab.
- `Assets/VRLab02/GeneratedMaterials/*.mat`: **создаются при сборке сцены** и затем сохраняются обычными редактируемыми ассетами Unity.
- `Assets/VRLab02/Scenes/VRLab02_EnergyLab.unity`: **создаётся при сборке сцены** и после этого редактируется как обычная сцена.
- `Docs/Отчет_к_лабораторной_2.md`: текст объяснения лабораторной для отчёта/защиты.
- `Docs/Чеклист_проверки.md`: условия приёмки и что снять на скриншоты.
- `Tools/Install-Overlay.ps1`: необязательное копирование overlay в исходный проект.

## 7. Изменения под себя

- **Материалы:** выберите `Assets/VRLab02/GeneratedMaterials`, измените Base Color, Emission в Inspector. Порядок цветов у `ENERGY CORE` можно поменять в компоненте `VREnergyCore`.
- **Сила выстрела:** на кристалле в `VREnergyCore` параметр `Shot Impulse` (по умолчанию `1.2`).
- **Звук:** в `CreateTone()` меняются частоты `660` и `990` Гц, длительность `0.22f` и громкость `0.28f`.
- **Анимация:** в `Update()` вращение `24f` градусов/сек, время импульса `0.42f`.
- **Позиция целей:** меняйте Transform на объекте `03 - Physics target` в Hierarchy.
- **Сама сцена:** после генерации файл `VRLab02_EnergyLab.unity` сохраняется на диске и больше **не требует повторного вызова генератора**. Повторный `Build or Rebuild` **пересоздаёт сцену и перезаписывает ваши ручные изменения сцены**, так что сделайте копию перед повторной генерацией.

## 8. Создание Windows-билда

1. Установите Windows Build Support в Unity Hub.
2. Unity: **File → Build Profiles** (в Unity 6; в некоторых версиях UI — Build Settings).
3. Выберите платформу **Windows**. Убедитесь, что `VRLab02_EnergyLab` стоит первой среди сцен.
4. Проверьте настройки OpenXR для PC и выбранный runtime.
5. Нажмите Build, выберите пустую папку вне `Assets`.
6. Запустите полученный `.exe` с включёнными шлемом/контроллерами и XR runtime.

Не включайте в отчёт фразу «проверено на шлеме», пока не проверили фактически.

## 9. Частые проблемы

**Вместо сцены красная Console.** Сначала устранить ошибки компиляции и убедиться, что установлены XRI 3.4.0 и Input System. Используйте именно исходный официальный Unity-проект 3.4.0, а не новый пустой `3D Core`.

**Кристалл нельзя брать.** Убедитесь, что проект запущен в XR-режиме, контроллер отслеживается, кнопка Grip доступна для Input Action и на объекте есть `XRGrabInteractable`, `Rigidbody` и `SphereCollider`. Показатель диагностики при Play должен указывать активный XR-runtime. Проверить Build Settings/OpenXR и Controller Profiles.

**Space работает, а Trigger — нет.** Скрипт и физика функционируют, но проблема может быть в XR controller binding, XR runtime или отсутствии XR tracking. Тест Space не подтверждает готовность оборудования.

**Нет звука.** Проверьте громкость шлема, AudioListener в XR Camera, выключенный Mute на AudioSource и Unity Audio. Звук пространственный, источник — кристалл.

**Шар пролетает мимо.** Поверните сам кристалл так, чтобы его локальная ось **+Z** (объект `Projectile muzzle +forward`) смотрела в мишень. Применённая физическая сила направлена по этой оси. Гравитация действует и шар идёт по баллистической траектории.

**Мишень не считает попадания.** Проверьте, что шар касается коллайдера объекта `03 - Physics target` и консоль не содержит ошибок. Попадания засчитываются только объектам с `VRProjectile`.

**HP Reverb не определяется на Windows 11 24H2+.** Это системная несовместимость из-за удаления WMR, а не ошибка C#.

## 10. Статус проверки и ограничения

- Код и структура дополнения подготовлены на основе официальных исходных сведений репозитория Unity.
- В архиве содержатся все **наши** исходники и инструкции. Сцена и материалы генерируются внутри Unity; оригинальные большие ассеты не перепаковываются.
- Проведена автономная проверка состава архива и исходного кода, **но здесь нет установленного Unity Editor и подключённого VR-шлема**. Поэтому подтверждение компиляции конкретно в Unity 6000.3, Play Mode, сборки EXE и захвата реальным контроллером остаётся за пользователем и не заявляется как выполненное.

**Официальные источники:**

- https://github.com/Unity-Technologies/XR-Interaction-Toolkit-Examples
- https://raw.githubusercontent.com/Unity-Technologies/XR-Interaction-Toolkit-Examples/main/Packages/manifest.json
- https://raw.githubusercontent.com/Unity-Technologies/XR-Interaction-Toolkit-Examples/main/ProjectSettings/ProjectVersion.txt
- https://raw.githubusercontent.com/Unity-Technologies/XR-Interaction-Toolkit-Examples/main/Documentation/GrabInteractables.md
- https://raw.githubusercontent.com/Unity-Technologies/XR-Interaction-Toolkit-Examples/main/Documentation/ActivateInteractables.md
- https://docs.unity3d.com/Packages/com.unity.xr.interaction.toolkit@3.1/manual/index.html
- https://support.hp.com/gb-en/document/ish_10013170-10013236-16
- https://learn.microsoft.com/en-us/windows/whats-new/removed-features
