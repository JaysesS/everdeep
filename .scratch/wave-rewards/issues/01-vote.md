Status: resolved
Type: task
Blocked by: [Цикл осады 03](../../siege-cycle/issues/03-clear.md)

# 01. Выбрать одну награду после победы

[Спецификация](../spec.md) · [Сценарии 24, 42](../spec.md#testing-decisions) · [Реестр №34, 168, 173, 174, 223](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Какую награду получит команда при ничьей или без голосов?

**Результат** — Команда получает одно временное улучшение даже при равенстве или отсутствии голосов.

**Сценарий** — Двое голосуют на 5-й и 9-й секундах. Повторить с одним голосом, ничьей и без голосов. Задать жеребьёвку и перезагрузить итог.

**Зависимость** — Голосование открывается при зачистке и передаёт итог в следующий отсчёт.

## Критерии приёмки

- [x] **Логический сервер** — Равновероятно предлагает три разных открытых варианта из четырёх начальных и последующих открытий. Закрывает выбор сразу после последнего голоса либо через 60 секунд. Побеждает лидер. При равенстве сервер выбирает случайно среди лидеров, без голосов — среди всех показанных.
- [x] **Данные для игроков** — Игроки из любого доступного мира видят описания, одинаковое время и результат на 9-й или 60-й секунде. Следующая подготовка начинается после единственного применения.
- [x] Проверить реальный выбор дополнительного сердца каждому. Перезапуск не меняет варианты, жеребьёвку и число применений.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Логический сервер открывает голосование после зачистки и возврата защитников. Одна тройка для всех участников, одно решение до следующей подготовки. После последнего голоса выбор закрывается сразу, иначе через 1200 активных тиков. Один лидер побеждает без жеребьёвки. При равенстве разыгрываются только лидеры, без голосов участвуют все три показанных варианта. Подтверждённое ограничение по времени и предварительные решения о выборе разделены в [спецификации](../spec.md#голосования).

В сценариях 24 и 42 двое в обычном мире и Крае голосуют на 5-й и 9-й секундах. Сверены одинаковые 55 и 51 с до решения, личная отметка, одно объявление и единственное применение. В первой модели сердце даёт каждому +2 здоровья, с 17 до 19 с сохранением ранения. Проверены оба исхода ничьей, один голос и все исходы без голосов на 60-й секунде. Перебраны 24 и 60 упорядоченных троек, проверены недоступные кнопки, устаревший запрос и перезапуск. Тестовые выборы состава волны и вариантов награды задаются независимо, поэтому восстановление по-прежнему исключает повторный выбор врагов.

В формате 22 хранятся порядок кнопок и открытие скидки. Старое голосование формата 21 сохраняет кнопки и уже отданный голос. Состояние осады записывается перед показом тройки, подтверждением голоса и выдачей результата, без повторной записи для второго адресата. Пакеты версии 2 передают номер боя. На клиенте и сервере требуется одна сборка. Проверены оба кодека, названия и описания вариантов на двух языках.

- `./gradlew -q test --tests '*Reward*Test' --tests '*ClearanceTest' --tests '*WaveRosterTest'` — 41 проверка.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Vote*Test' --tests '*Wave*Test' --tests '*Admission*Test' --tests '*Siege*Test' --tests '*Observer*Test' --tests '*Clearance*Test' --tests '*Pause*Test' --tests '*Golem*Test' --tests '*Core*Test' --tests '*InventoryLoss*Test' --tests '*Mining*Test' --tests '*OrdinaryDeath*Test' --tests '*Ready*Test' --tests '*Readiness*Test' --tests '*InvasionPortalTest'` — 460 проверок.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test' --tests '*Reward*Test' --tests '*Wave*Test'` — 1425 смежных проверок.
- `./gradlew -q build` — 1432 теста, ошибок и пропусков нет. Python zipfile, json и XML подтвердили отчёты, классы, метаданные, ресурсы, 69 JSON и по 183 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы в Siege, SiegePlayers, RewardPackets и RewardScreen. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Здесь учитывается число получений каждого улучшения. Влияние на укрепления и цену ремонта проверяется в 11.04 и 11.06, источник постоянного открытия из 12.07 пока задаётся в сценарии. Общий экран голосований относится к 14.05. Minecraft не запускался. Отрисовка, обмен между реальными клиентами и сервером остаются для 00.27–00.28.
