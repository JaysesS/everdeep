Status: resolved
Type: task
Blocked by: 01, 02

# 03. Сравнить обход с проломом и сообщить о проходе

[Спецификация](../spec.md) · [Сценарий 7](../spec.md#testing-decisions) · [Реестр №37, 118–120](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что заставит соседей уйти от ворот?

**Результат** — Открытый проход способен отвлечь соседних противников от разрушения ворот.

**Сценарий** — Задать ворота за 11 секунд с проломом, обход за 15 и стену за 21. Открыть проход за 8, невидимый соседу. Закрыть его снова.

**Зависимость** — Нужны выбранная цель и скорость совместного пролома.

## Критерии приёмки

- [x] **Логический сервер** — Выбирает ворота, затем передаёт сведения соседям в радиусе обнаружения. Они переходят на путь за 8 и пересчитывают его при закрытии. При равенстве предпочитают обход.
- [x] **Данные для игроков** — Защитники видят движение через проход и урон только выбранной преграде.
- [x] Считать время пути с движением и остатком прочности, делённым на общий урон продолжающих атаку. Самого кандидата учитывать один раз.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 7 проходит через Siege.routes. Ворота за 11 секунд выигрывают у обхода за 15 и стены за 21. На расстоянии ровно 16 блоков сосед сообщает о доступном проходе за 8 секунд. После закрытия снова выбираются ворота. При равном времени приоритет у обхода. Урон получают только выбранные блоки. В серверном адаптере проверены остановка, переход на путь из двух позиций, возврат к атаке, габариты прохода и учёт обеих половин двери как одной преграды. Движение и взмах руки передаёт обоим клиентам обычная синхронизация сущности, трещины передаются как в 06.02.

[Предварительные решения №37, 118–120](../spec.md#выбор-пути-у-преграды) и [расчёты](../../balance/spec.md#штурм) описывают локальный выбор, скорость, совместный урон и повторное сравнение. Проверены неразрушаемые блоки, тупик, закрытая дверь на текущей клетке, присутствие и отсутствие разведчика, выход из радиуса, скорость, смена цели, гибель, подход к воротам, замена материала, пауза, загрузка, прежние сохранения и откат времени. Время ходьбы оценивается до ядра с учётом ближайшего препятствия. Влияние ловушек относится к 06.04, действия при полной изоляции к 06.07.

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest' --tests '*RouteTest' --tests '*ApproachTest'` (91), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest'` (564), `./gradlew -q build` (575) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Проверка состава JAR сначала ожидала прежний ArcherPath. После уточнения имени проверены AssaultPath, Approach и Route. Через `javap -p -c` проверены обращения к навигации, атрибуту скорости, выбору маршрутов, пролому и записи участников удара. В мире предстоит проверить движение и отображение на двух клиентах.
