Status: resolved
Type: task
Blocked by: 07, [Цикл осады 04](../../siege-cycle/issues/04-pause.md)

# 08. Восстановить незавершённый выход подкрепления

[Спецификация](../spec.md) · [Сценарий 22](../spec.md#testing-decisions) · [Реестр №108, 110](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Можно ли потерять последнего врага между тиками?

**Результат** — Перерыв между выходами групп сохраняет противников и свободные места без повторного появления.

**Сценарий** — Поставить на паузу после освобождения места. Загрузить, продолжить, выгрузить участок, затем отдельно воспроизвести подтверждённое исчезновение без гибели.

**Зависимость** — Проверяется сохранение очереди внутри реальной паузы.

## Критерии приёмки

- [x] **Логический сервер** — Сохраняет резерв и момент выхода, выпускает одного. Выгрузка не даёт убийства, пропавшего восстанавливает с тем же состоянием и идентификатором.
- [x] **Данные для игроков** — Остаток не меняется от загрузки, нет ложной выплаты или победы, зачистку можно закончить.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 22 и [предварительные решения №108, 110, 216, 217](../spec.md#бюджет-сложности-и-подкрепления). После первой гибели на волне 48 ставим бой на паузу и сохраняем 99 живых и двух ожидающих. После загрузки и ручного продолжения на ближайшем активном тике с готовой площадкой выходит один. Повторный вход и загрузка сразу после выхода не заполняют то же место повторно.

При подтверждённом удалении живого противника сохраняем его данные до окончания восстановления на логическом сервере. Снимок переживает паузу, перезагрузку и отказ мира в создании. Восстановление не расходует резерв, не зачисляет монет, не запускает победу. Статус защитника и ожидающего в другом измерении различается, остаток совпадает. После настоящей смерти последнего возможна победа. Отдельно проверены выгрузка, переход измерения, поражение, обычный моб, голем при заполненном лимите, сохранение его заряда и задержки удара, отклонение устаревшей копии из чанка. Запись формата 8 читает предыдущие версии, включая первоначальный пересчёт для формата 2. Форматы с 9 не перезаписываем.

`./gradlew -q test --tests '*ResumeReserveTest'` — 12 проверок. Воспроизведены и устранены повторная попытка внутри восстановления и приём из старого чанка погибшего или более ранней копии раненого. `./gradlew -q test --tests '*WaveAdaptationTest' --tests '*WaveRosterTest' --tests '*WaveScheduleTest' --tests '*InvasionPortalTest' --tests '*SiegeSaveTest' --tests '*CountdownTest' --tests '*GolemCombatTest' --tests '*CorePlacementTest' --tests '*RushTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*BattleEntitiesTest' --tests '*SiegePauseTest' --tests '*ReinforcementsTest' --tests '*ClearanceTest' --tests '*PauseTest' --tests '*ResumeReserveTest'` (269), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest'` (465), `./gradlew -q build` (476) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 84 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

В JAR через `javap -p -c` проверены вызовы сохранения, восстановления и приёма моба, через `javap -p -v` — точка входа WaveRemovalMixin в Entity.setRemoved. Проверки в коде используют NBT и управляемую замену игрового мира. Применение mixin, точное поведение сущности и загрузка реального чанка требуют игровой приёмки. Нужна загрузка исходного участка. Произвольная потеря файлов мира без факта удаления не считается подтверждением исчезновения. Начисление монет относится к 10.01.
