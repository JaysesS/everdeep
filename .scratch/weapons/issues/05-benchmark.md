Status: resolved
Type: task
Blocked by: 03, 04, [Штурм 03](../../assault/issues/03-route.md), [Волны 07](../../waves/issues/07-reinforcements.md)

# 05. Сравнить оборону ворот с игроком и орудиями

[Спецификация](../spec.md) · [Сценарий 32](../spec.md#testing-decisions) · [Реестр №12, 207–211](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сколько времени и боеприпасов экономят орудия?

**Результат** — Вклад орудий измерен на одинаковых целях с учётом времени и расхода боеприпасов.

**Сценарий** — На одинаковом этапе повторить одиночную цель и плотные тройки для игрока, каждого орудия и пары. Проверить волны 10/20/30/40 на двоих с 31/61/91/121 зомби.

**Зависимость** — Нужны обе траектории, задержка отбойником, путь к ядру и пополнение целей.

## Критерии приёмки

- [x] **Логический сервер** — За 30 секунд с выстрелом на старте и без выстрела на 30-й секунде при [условиях примера](../../balance/spec.md#расчёт-эффективности-орудий) получает 40 стрел, 20 камней, 18 или 28 убитых легендарной парой. По тройкам для всех редкостей 12/17/19/24/28.
- [x] **Данные для игроков** — Сверены здоровье, убитые, время до первой гибели, расход и положения. Измерена задержка подхода к ядру с отбойником и без.
- [x] Отдельно измерить реальный урон с бронёй и промахами. Обосновать игровые значения урона и задержки сравнением с игроком, не переносить условные три и четыре попадания в правила.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 32 воспроизведён через Siege и серверную обработку попаданий. [Условия](../spec.md#сравнение-обороны-ворот) и [результаты по №12, 207–211](../../balance/spec.md#оборона-ворот-в-первой-модели) разделяют условные попадания и текущую первую модель. За 600 активных тиков с первым выстрелом в момент 0 легендарные установки из примера расходуют 40 стрел и 20 камней, убивают 18 одиночных целей либо 28 зомби в тройках. На волнах 10 / 20 / 30 / 40 подтверждены 31 / 61 / 91 / 121 рядовой, отдельное место голема и пополнение резерва. Итог по тройкам из примера для пяти редкостей 12 / 17 / 19 / 24 / 28.

При уроне снарядов первой модели и броне зомби легендарная пара на разных проходах убивает 14 / 22 без промахов и 11 / 17 с каждым пятым выстрелом мимо. При том же условии на каждом этапе сравнили одного мечника (9 / 11), отдельную турель (8 / 8) и камнемёт (3 / 9). Сверены положения, расход, первая гибель, число целей, снятое здоровье с ограничением остатком, счётчик обоих защитников и сообщения орудий. На волне 40 с одним мечником и парой по тройкам вышли все 22 из резерва. Отбойник на повороте задерживает подход на 13–22 тика. Оба участника видят снижение здоровья ядра с 1000 до 995 на тике 80 вместо 60. Оставили предварительные 6 / 5 урона и 60 тиков защиты. Поведение мода не менялось.

Проверки

- `./gradlew -q test --tests '*WeaponBenchmarkTest' --tests '*WeaponApproachTest'` (31).
- `./gradlew -q test --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Weapon*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*ReinforcementsTest' --tests '*Assault*Test' --tests '*RouteTest' --tests '*CoreAttackTest' --tests '*ApproachTest'` (368).
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test'` (1330).
- `./gradlew -q build` (1337 без ошибок и пропусков). Проверены JAR 0.1.0, точка входа, версия, классы и ресурсы, 69 JSON, 162 ключа. `sha256sum` совпадает с 48273ef. По исходникам NeoForge 21.1.269 сверены CombatRules, размеры, броня и скорость зомби, характеристики меча и взмах. Движение по пути, атаки игрока и условия промаха задаёт тест. Физика, сеть и реальная частота попаданий в игре не проверялись. Minecraft не запускался.

После приёмки ab27d58 на тике 40 сверены исходная точка (1,3 по X, 70 по Y, 0,5 по Z), фактическая позиция после сдвига на 3 / 3,5 / 4 / 4,5 / 5 блоков к востоку или без него и декодирование пакета перемещения обоими защитниками. В изолированной копии через `javac -proc:none` и `java -ea` с JUnit прибавка 0,01 к свободному сдвигу на восток раньше проходила все пять проверок, теперь отклонена во всех пяти. На штатном коде повторены перечисленные команды (31, 368, 1330 и 1337 проверок), все прошли. Содержимое JAR не изменилось, сетевой обмен в игре отложен до финальной приёмки.

## Comments

Приёмка ab27d58 выявила, что задержка и здоровье не обнаруживают смещение на лишние 0,01 блока. Повторно проверить позицию на повороте и данные обоих защитников.
