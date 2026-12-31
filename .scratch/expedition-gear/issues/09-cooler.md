Status: resolved
Type: task
Blocked by:

# 09. Перекрыть выбранную лаву охладителем

[Спецификация](../spec.md) · [Сценарий 31](../spec.md#testing-decisions) · [Реестр №6, 127, 145](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сколько блоков изменит одно применение?

**Результат** — Игрок перекрывает лаву по одному блоку и знает оставшийся запас применений.

**Сценарий** — Скрафтить доступный сразу охладитель и проверить все улучшения. С остатком два выбрать источник, затем поток и попробовать ещё раз.

## Критерии приёмки

- [x] **Логический сервер** — Запас 8/16/24/32/48. Один выбранный блок лавы становится камнем за одно применение. При нуле и на неподходящей цели изменений нет.
- [x] **Данные для игроков** — Видны камень, неизменённые соседние блоки и остаток 1, затем 0.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 31. На старте доступен обычный охладитель. На каждую из пяти редкостей проверены полный запас, переход 2 → 1 → 0 на источнике и потоке, соседний блок, третья попытка, пауза, недопуск, ядро, отказ записи и второй игрок с той же целью. Через NBT проверены сохранение расхода на экземпляре и четыре улучшения. Правила выбора цели, [управление](../spec.md#охладитель-лавы) и [стоимость](../../balance/spec.md#снаряжение) предварительные по №6, 127 и 145.

Сервер меняет один блок с обычным оповещением соседей и клиентов. Владелец получает остаток в сообщении, подсказке и на шкале предмета. Нулевой остаток не уничтожает предмет. Через `javap -p -c` проверены регистрации, выбор первой жидкости, вызовы проверки прав, замены блока, сохранения и сообщения. Фактическое наведение, физику потока, возврат пустого ведра и доставку обновлений на два клиента проверить в 00.27–00.28.

`./gradlew -q test --tests '*LavaCool*Test' --tests '*Gear*Test' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*SiegePauseTest' --tests '*Admission*Test'` (87), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test'` (862), `./gradlew -q build` (869) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 33 JSON, совпадение 116 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
