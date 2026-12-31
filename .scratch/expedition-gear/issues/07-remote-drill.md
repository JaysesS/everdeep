Status: resolved
Type: task
Blocked by: 05, [Цикл осады 04](../../siege-cycle/issues/04-pause.md)

# 07. Снабжать базу во время обороны

[Спецификация](../spec.md) · [Сценарий 48](../spec.md#testing-decisions) · [Реестр №139, 143, 222](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Остановится ли бур без игроков в шахте?

**Результат** — База продолжает получать добычу, пока вся команда отражает нападение.

**Сценарий** — При миллионе булыжников покинуть шахту всей командой. Во время боя добыть ещё 64 и первый алмаз, поставить на паузу, загрузить и продолжить.

**Зависимость** — Нужны работающая установка и пауза осады.

## Критерии приёмки

- [x] **Логический сервер** — Поддерживает участок активным без разгрузки. На паузе нет проходки и расхода угля. После продолжения учитывает только активные тики.
- [x] **Данные для игроков** — Оба видят один стак 1 000 064 и отдельный алмаз, остаток топлива за время простоя прежний.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В [реализации №143 и 222](../spec.md#автоматический-бур) сервер запрашивает чанки активного автоматического бура до проверки наличия блока. Ждёт всё сечение, проверяет сам бур и только тогда обрабатывает один тик. Билеты временные и не меняют постоянную загрузку других участков. Работа не привязана к присутствию игрока в мире добычи. Сохранение и передача запасов обоим защитникам используют прежний путь через ядро.

В сценарии 48 эпический бур после ухода обоих участников за время боя добыл 64 булыжника и первый алмаз. В данных каждого открытого хранилища один стак 1 000 064 и отдельный алмаз. Пауза за один тик до завершения следующего слоя, загрузка NBT и ещё 20 000 тиков простоя не изменили проходку и уголь. После ручного продолжения и загрузки участка следующий активный тик добыл 81 камень. На участке X=15, Z=−1 исходная проверка с ранним выходом из обхода запрашивала лишь первый из четырёх чанков. Сейчас проверены все четыре, наложение двух участков, дозаправка, демонтаж, полная преграда, смена поколения, отсутствие ядра и гибель команды.

В `AutoDrillRemoteTest` вместо движка использован набор загруженных чанков и приём запросов с проверкой расстояния и срока. Вызов из серверного тика, `addRegionTicket`, доступ к чанкам и срок жизни билетов сверены через `javap -p -v` для мода и `javap -p -c` для NeoForge 21.1.269. Фактическую загрузку и выгрузку движком без игроков предстоит проверить в игре. Перенос после победы относится к [07.08](08-relocate.md).

`./gradlew -q test --tests '*AutoDrill*Test' --tests '*CoreStorageTest' --tests '*SiegeSaveTest' --tests '*StoragePacketsTest' --tests '*PauseTest' --tests '*Mining*Test' --tests '*ExpeditionTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest'` (203), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest'` (807), `./gradlew -q build` (814) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 112 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
