Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md)

# 02. Пробить преграду общими ударами

[Спецификация](../spec.md) · [Сценарий 8](../spec.md#testing-decisions) · [Реестр №35, 124](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сколько ударов выдержит стена?

**Результат** — Совместная атака ускоряет пролом, а замена повреждённого блока меняет ход штурма.

**Сценарий** — Задать руде остаток 30, затем 40. Три и четыре рядовых атакуют по две секунды. Отдельно заменить повреждённый блок.

**Зависимость** — Осадный урон наносят только противники волны.

## Критерии приёмки

- [x] **Логический сервер** — Суммирует без лимита по 5 в секунду. Трое снимают 30, четверо 40. Разрушение одно, без добычи. Новый блок получает собственную прочность.
- [x] **Данные для игроков** — До разрушения видны трещины, затем проход без руды. Игрок обычным инструментом получает обычную добычу.
- [x] Проверить округление твёрдости ×20 вверх с минимумом 1, обсидиан 200 и запрет пролома неразрушаемого блока.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В сценарии 8 трое за две секунды сняли 30, оставив 10 из 40. Четверо сняли все 40. Для каждого разрушенного блока сервер один раз запросил удаление без материалов. Проверены подход четверых в два ряда, высота и дальность, выбор цели перед проломом, приоритет позиции для выстрела, сложение без ограничения, повтор удара, гибель моба, защита ядра и неразрушаемых блоков, округление и обсидиан. В первом прогоне тестовый мир дублировал обновления трещин сам. Отправка двум получателям проверена отдельно после приёмки. При замене даже тем же материалом и при каждом исходе боя урон сбрасывается. Обычная добыча сохраняется. В адаптере проверены флаг удаления без добычи, подавление вторичных материалов при проломе, снятие ограничения после исключения и очистка трещин у отошедшего защитника.

[Предварительные решения №35, 124](../spec.md#проломы-и-разрушение-блоков) определяют досягаемость, общий интервал с атакой ядра и срок действия повреждений. Сохранение 9 удерживает остаток на паузе, ограничивает время последнего удара при откате часов мира. Проверены чтение 8 и защита будущего формата. Сравнение обхода и пролома относится к [06.03](03-route.md), последствия для сундука и подбор запасов — к [06.05](05-aftermath.md).

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest'` (43), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest'` (516), `./gradlew -q build` (527) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Через `javap -p -c` проверены вызовы в JAR от тика до удара, от замены блока до очистки, запись и восстановление. В игре остаётся проверить движение у стены, вид трещин на двух клиентах и предметы при проломе и добыче киркой.

После FAIL для 86c0e04 воспроизведены и исправлены пропуск закрытого люка высотой 3/16 на уровне груди, остановка перед верхним рядом стены у ядра и выпадение кактуса после потери опоры. Проверены диагональное движение, препятствие за неразрушаемым блоком, потеря опоры лесами и ранее неустойчивый сосед. Правило выбора между ударом, позицией выстрела и преследованием находится в игровой логике. Шкала трещин и очистка передаются серверным адаптером. В проверке двух получателей оба видят стадию 5, после отхода одного только ближний видит 6, очистку получают оба. Состояние мира и пакеты проверены программно. Реальные коллизии, изменение опоры, выпадение предметов и отрисовка на двух клиентах требуют игровой проверки.

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest'` (48), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest'` (521), `./gradlew -q build` (532) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. В JAR через `javap -p -c` проверены получение форм блоков, передача приказа, вызовы проверки опоры и отправка обновлений.

## Comments

При проверке 86c0e04 выявлены пропуск тонкой преграды между лучами и отложенное выпадение потерявшего опору блока. Задачи 06.03, 06.05 и 11.04 снова заблокированы до исправления. Незавершённые правки 06.03 отложены отдельно.
