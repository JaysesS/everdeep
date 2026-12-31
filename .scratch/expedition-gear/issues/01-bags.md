Status: resolved
Type: task
Blocked by:

# 01. Изготовить и улучшить две сумки

[Спецификация](../spec.md) · [Сценарий 27](../spec.md#testing-decisions) · [Реестр №6, 127–130](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сохранится ли содержимое при повышении редкости?

**Результат** — Две переносимые сумки расширяются на каждой ступени редкости с сохранением вещей.

**Сценарий** — Скрафтить доступные сразу шахтёрскую сумку и походный рюкзак. Положить вещи, по очереди повышать редкость материалами и вновь открывать.

## Критерии приёмки

- [x] **Логический сервер** — Каждое улучшение повышает ступень на одну без потери вещей. Для пяти редкостей доступны 9/18/27/36/45 и 18/27/36/45/54 слотов соответственно. Вложения хранилищ отклонены.
- [x] **Данные для игроков** — Игрок видит название и цвет редкости, заполнение и доступные слоты. Шестой ступени нет.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Оба вида доступны без открытия. Правой кнопкой с сумкой в любой руке открывается личное меню. У каждой сумки свои ячейки, редкость и наполнение. Перекладывать открытую сумку, менять её клавишей и вкладывать переносимые хранилища нельзя. [Решения №6 и 127–130](../spec.md#изготовление-и-открытие-сумок) и [предварительные затраты](../../balance/spec.md#снаряжение) зафиксированы отдельно.

Сценарий 27 проверен для обоих видов на пяти ступенях. Проверили улучшение в обоих порядках с сохранением разреженного содержимого и независимостью второй сумки, отказ на последней ступени и при неверных ингредиентах, вместимость, заполнение, ограничения укладки и защиты слота. Клиенту передаются вид, редкость и удерживаемый слот, содержимое синхронизируется стандартным меню. Проверены кодирование редкости в NBT, кодек открытия для обеих рук, имена и цвета редкостей, оба перевода и файлы рецептов, моделей и значков. В тесте крафта предметы подставные. Через `javap -p -c` проверены регистрации, копирование компонентов, открытие, запись при изменении ячейки, фильтр, обмен, быстрый перенос и клиентское отображение. Действия мышью, сохранение реального предмета и отрисовка требуют игровой приёмки.

`./gradlew -q test --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*ObserverItemsTest' --tests '*InventoryLossTest' --tests '*Admission*Test' --tests '*SiegePauseTest' --tests '*StoragePacketsTest' --tests '*CoreStorageTest' --tests '*Mining*Test' --tests '*ExpeditionTest'` (120), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest'` (696), `./gradlew -q build` (704) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 22 JSON, совпадение 98 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

В проверке e0a45dc удаление загрузки предметов оставляло все 13 проверок сумок зелёными. Теперь открываем через Siege из инвентаря владельца на каждой ступени, чередуем две заполненные сумки и проверяем номер ячейки, редкость, занятость, влияние замены предмета и запоздалой записи. Проверку цвета перенесли на готовую подпись. Добавили выдачу исходных рецептов в книгу каждого игрока для doLimitedCrafting и проверили её условия. В изолированных копиях через `javac -proc:none` и `java` с JUnit Launcher из 15 проверок удаление восстановления, сохранения или проверки привязки по отдельности вызывает по три падения. Контроль прошёл 15 из 15. Повторены обе команды `./gradlew -q test` выше (122 и 698), `./gradlew -q build` (706), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 23 JSON, совпадение 98 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

Проверка e0a45dc выявила, что сценарий 27 меняет подставной предмет напрямую и не охватывает повторное открытие из инвентаря. Цвет зависит только от отображения. Отдельно проверить доступность начальных рецептов с doLimitedCrafting. До приёмки заблокированы 07.02, 07.03 и 08.01.
