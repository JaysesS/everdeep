Status: resolved
Type: task
Blocked by: 01, [Снаряжение 04](../../expedition-gear/issues/04-hand-drill.md)

# 05. Сохранить прочность талисманом мастера

[Спецификация](../spec.md) · [Реестр №41, 146, 147](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сколько прочности сохранит талисман за одно действие?

**Результат** — Талисман сохраняет часть прочности инструмента без изменения количества добычи.

**Сценарий** — По открытому рецепту изготовить талисман. Задать срабатывание и промах для единичной траты, затем три срабатывания из девяти при проходке.

**Зависимость** — Проверяется каждый расход в одной проходке при ношении талисмана.

## Критерии приёмки

- [x] **Логический сервер** — Разыгрывает по единице при шансах 10/20/30/45/60%. Расход в первых случаях 0 и 1, в последнем 6. Добыча неизменна.
- [x] **Данные для игроков** — Игрок видит остаток прочности и прежний объём добычи при ношении в руке или сумке.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Добавлен `everdeep:master_talisman` с моделью, текстурой, переводами, бесформенным рецептом и четырьмя улучшениями. Правила [ношения, расхода и совмещения с чарами](../spec.md#талисман-мастера) действуют через `Siege.artifacts`. У владельца после чар сервер проверяет каждую единицу расхода инструмента по отдельности. Прочность остаётся на самом предмете. Серверное состояние для талисмана не требуется. На клиенте показаны шанс, остаток и предел прочности инструмента, у ручного бура также число добытых блоков. Рецепт проверен для открытого вида. Постоянное открытие и проверка доступа в 12.06.

Проверены рука, инвентарь, курсор, обе сумки, второй игрок, перенос, снятие, нулевой расход и ремонт. При единичном расходе получены 0 и 1. При трёх срабатываниях из девяти добыто девять блоков, расход 6 вместо 9. Проверены пустая проходка, поломка на третьем блоке, сохранение последней единицы до конца, совместимость с кольцом горняка. По таблице первой модели проверены все сто исходов для каждой редкости. В копии с изменёнными шансами ровно пять табличных проверок выявили расхождение, остальные правила сохранились.

Выполнены `./gradlew -q test --tests '*ArtifactTalismanTest' --tests '*ArtifactResourcesTest' --tests '*ArtifactToolDurabilityTest'` (27), `./gradlew -q test --tests '*Artifact*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*Jetpack*Test' --tests '*Observer*Test' --tests '*InventoryLossTest' --tests '*CoreStorageTest' --tests '*Defeat*Test' --tests '*RushTest' --tests '*WaveAdaptationTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*Mining*Test'` (528), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test'` (1 063), `./gradlew -q build` (1 070). Ошибок и пропусков нет. Сверены входной класс, метаданные и версия JAR 0.1.0, классы, ресурсы, 53 JSON, 140 ключей переводов. Через `javap -p -s -c` проверены методы списания и подключение к результату чар в NeoForge 21.1.269. Через `javac -proc:none` и `java -ea` на изолированном стенде с заменителями окружения проверены серверный обработчик, подсказки для обычного и расширенного режима, применение эффекта на всех редкостях и предыдущие артефакты. На копии обработчика с заданной последовательностью получены шесть списаний из девяти. Minecraft не запускался. Фактическое подключение в игре и отображение остаются для 00.27–00.28.

При приёмке fbaf44d проверка OpenBag на снимке JAR показала старое состояние талисмана в подсказке кирки после перекладки в сумку во второй руке. Регрессионный тест воспроизвёл пропуск. Клиент теперь берёт ячейки открытой сумки вместо её сохранённого содержимого. Выбирает по экземпляру в занятой руке, остальные сумки учитывает как прежде. Серверный расчёт сохранён. Дополнительно тест переноса на курсор освобождает руку, а тесты проходки удаляют отдельные блоки и проверяют состав добычи.

`./gradlew -q test --tests '*ArtifactTalismanTest' --tests '*ArtifactResourcesTest' --tests '*ArtifactToolDurabilityTest' --tests '*BagResourcesTest'` (35), повторены приведённые выше команды для профильных (529) и смежных (1 064) тестов, `./gradlew -q build` (1 071). Все прошли без пропусков. Повторены проверки JAR, ресурсов, переводов, `javap`, `javac -proc:none` и `java -ea`. Восемь проверок OpenBag с реальными BagMenu, CarriedArtifacts и ToolDurability на модели обновления меню подтвердили показ при переносе и скрытие при выбросе. ConcurrentPass проверил две одновременные проходки по одним блокам в обоих мирах, по восемь булыжников и одному необработанному железу, без дублирования добычи и износа. Раздельно перепроверены шансы первой модели и правила. Minecraft не запускался.

## Comments

Проверка fbaf44d выявила расхождение подсказки при перекладке талисмана в открытую сумку во второй руке. На стенде с BagMenu для слота 40 эффект уже действует на сервере, но клиент читает прежний компонент. 09.01 отложена.
