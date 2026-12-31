Status: resolved
Type: task
Blocked by: 01

# 02. Распределить добычу между сумками и инвентарём

[Спецификация](../spec.md) · [Сценарий 28](../spec.md#testing-decisions) · [Реестр №130–132](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что подбирается автоматически?

**Результат** — Полезные ископаемые собираются автоматически, остальными припасами игрок управляет вручную.

**Сценарий** — Подобрать уголь, железное сырьё, алмаз, редстоуновую пыль и булыжник. Вручную убрать булыжник в рюкзак. Повторить с почти полными сумками.

**Зависимость** — Проверяется укладка в открываемые сумки.

## Критерии приёмки

- [x] **Логический сервер** — Первые три идут в шахтёрские сумки по порядку слотов. Редстоуновая пыль и булыжник идут в инвентарь. Рюкзак пополняется вручную. Излишек остаётся в мире.
- [x] **Данные для игроков** — Видны правильные количества в каждом месте. Перенос между слотами и повторный вход не создают копий.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Подбор проходит через Siege после проверки события NeoForge, задержки и владельца. Одни и те же правила классификации применяются при ручном переносе и автоподборе. Учитываем [порядок слотов и остаток №130–132](../spec.md#автоподбор-добычи), открытые ячейки и текущий экземпляр сумки. Для обычного инвентаря и работы с ячейками используем штатные операции игры.

Сценарий 28 проверен для угля, железного сырья, алмаза, редстоуновой пыли и булыжника. Проверены перенос вручную в рюкзак, исключение хранилищ и артефактов, три сумки в разном порядке, вторая рука, избыток, повторный подбор и два получателя. В открытом меню после добавления двух единиц к восьми получили десять. После ручной укладки, перемещения сумки и повторного входа из копии инвентаря все ячейки сохранены. Серверное окружение, предметы и обычная укладка в тестах подставные. В локальном JAR NeoForge проверены теги рудного сырья и самоцветов, в обоих JAR через `javap -p -c` проверены место вызова, сигнатура, передача в Siege, ячейки, запись компонентов и обновление остатка. Срабатывание mixin в мире, клиентскую синхронизацию, ограничения творческого инвентаря и сохранение настоящих предметов проверить на игровой приёмке.

`./gradlew -q test --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*ObserverItemsTest' --tests '*InventoryLossTest' --tests '*Admission*Test' --tests '*SiegePauseTest' --tests '*StoragePacketsTest' --tests '*CoreStorageTest' --tests '*Mining*Test' --tests '*ExpeditionTest' --tests '*AftermathTest' --tests '*ObserverTest' --tests '*OfflineAllyTest' --tests '*OrdinaryDeathTest' --tests '*Defeat*Test'` (168), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest'` (706), `./gradlew -q build` (714) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 23 JSON, совпадение 98 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
