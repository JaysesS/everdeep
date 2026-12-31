Status: resolved
Type: task
Blocked by: 01

# 06. Отразить «Стремительный штурм»

[Спецификация](../spec.md) · [Сценарий 38](../spec.md#testing-decisions) · [Реестр №223](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Кого ускорит событие?

**Результат** — Объявленное событие меняет темп одной обычной волны.

**Сценарий** — Задать срабатывание и промах при шансе 25%, затем тот же выбор на волнах 5 и 10. Перезайти в бой.

**Зависимость** — Событие меняет движение объявленных рядовых.

## Критерии приёмки

- [x] **Логический сервер** — Только на обычной волне повышает скорость движения противников волны на 20% ровно один раз. Обычные мобы мира не ускоряются.
- [x] **Данные для игроков** — Событие объявлено вместе с составом только при применении. После входа сохранены событие и скорость.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 38. При объявлении волны без обязательного противника сервер разыгрывает событие один раз. В первой модели один исход из четырёх даёт +20% к скорости движения. При наличии события оба участника видят его название и прибавку вместе с составом в чате и строке действий. Реальное значение сохраняем с волной по №223. Прежние объявления без этого поля сохраняют исходную скорость. Только создаваемые для этой волны противники получают постоянный модификатор everdeep:rush_speed. Установка проверяет его ID. При повторном входе модификатор не выдаём заново.

В `./gradlew -q test --tests '*RushTest'` воспроизвели отсутствие сообщения и потерю выбора при загрузке, затем прошли 22 проверки. Сверили все четыре исхода, волны 1, 2, 4, 5, 10, 11, 15 и 20, двух защитников в разных измерениях, объявление при подготовке, в бою и при входе, пропуск при промахе и обязательном противнике. Проверены сохранение волны, чтение модификатора после записи, повторное применение к уже усиленному атрибуту, выход остальных групп после перезапуска, окончание эффекта и новый подбор. Командой `javap -classpath build/libs/everdeep-0.1.0.jar -p -c dev.jayse.everdeep.server.WaveAttack` сверили вызов для MOVEMENT_SPEED до добавления моба в мир. Проверили по коду, что единственное место вызова находится при создании противника осады. У обычных мобов мира такого вызова нет.

`./gradlew -q test --tests '*WaveAdaptationTest' --tests '*WaveRosterTest' --tests '*WaveScheduleTest' --tests '*InvasionPortalTest' --tests '*SiegeSaveTest' --tests '*CountdownTest' --tests '*GolemCombatTest' --tests '*CorePlacementTest' --tests '*RushTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*BattleEntitiesTest' --tests '*SiegePauseTest'` (225), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest'` (439), `./gradlew -q build` (450) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 84 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Формат процентов проверен в обоих переводах. Фактическое движение мобов и восстановление их атрибутов в мире оставлены для игровой приёмки.
