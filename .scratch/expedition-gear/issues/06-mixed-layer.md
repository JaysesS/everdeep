Status: resolved
Type: task
Blocked by: 05

# 06. Пройти смешанный слой и демонтировать бур

[Спецификация](../spec.md) · [Сценарий 30](../spec.md#testing-decisions) · [Реестр №140–142, 144](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что случится у лавы и при снятии устройства?

**Результат** — Игрок может снять бур посреди выработки с сохранением остатка топлива.

**Сценарий** — Подать слой с воздухом, лавой, камнем, рудой разных уровней и непреодолимой преградой. Снять работающий бур и повторить демонтаж.

**Зависимость** — Нужен заправленный бур с начатой выработкой.

## Критерии приёмки

- [x] **Логический сервер** — Пустоту пропускает, останавливает только перекрытые столбцы. Уровни как у ручного бура, без чар. Недоступную руду сохраняет. Время по самому медленному доступному блоку относительно камня.
- [x] **Данные для игроков** — Добытое остаётся у ядра, игрок один раз получает устройство и остаток угля. Дальнейшая проходка прекращается.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Продолжен сценарий 30. [Правила слоя и демонтажа](../spec.md#автоматический-бур), [контрольное время](../../balance/spec.md#снаряжение). Сервер выбирает доступные ячейки и кирку без чар. Перекрытые столбцы и длительность слоя входят в сохранение формата 12. При демонтаже игроком выдача привязана к успешному удалению. Уголь возвращается целыми стопками и остатком на предмете, материалы у ядра остаются у команды. Добавлены подсказки на двух языках.

Проверены все ступени на смешанном слое с подставными породой, преградами и добычей. Для двух участников сверены результаты у ядра. Проверены пустой слой, выгрузка, изменение твёрдости, защита рамы портала и второго бура, выход от нуля до нескольких предметов, отказ, повторное снятие, возврат топлива несколькими стопками и повторная установка после улучшения. В тесте сохранения два слоя за вычетом одной перекрытой ячейки в каждом дают 16 блоков после перезапуска. Проверены переходы с форматов 10 и 11. С помощью `javap -p -c` проверены обработчики на сервере, компонент предмета, добыча, выдача и путь разрушения в NeoForge 21.1.269. Фактическое выпадение на разных рудах, взаимодействие с текущей лавой, выдачу при полном инвентаре и синхронизацию творческих вкладок проверить в игре. Работа без игроков в мире добычи и перенос после победы относятся к [07.07](07-remote-drill.md) и [07.08](08-relocate.md).

`./gradlew -q test --tests '*AutoDrill*Test' --tests '*CoreStorageTest' --tests '*SiegeSaveTest' --tests '*StoragePacketsTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*BaseBoundaryTest' --tests '*SiegePauseTest' --tests '*Admission*Test' --tests '*CorePlacementTest' --tests '*Mining*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*CoreRecipeTest' --tests '*Portal*Test' --tests '*ExpeditionTest'` (281), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest'` (798), `./gradlew -q build` (805) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 112 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
