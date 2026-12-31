Status: resolved
Type: task
Blocked by: [Снаряжение 01](../../expedition-gear/issues/01-bags.md)

# 01. Носить одно перо лёгкости в любой сумке

[Спецификация](../spec.md) · [Сценарий 34](../spec.md#testing-decisions) · [Реестр №6, 9, 146, 150](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Можно ли взять второе перо вместе с рюкзаком?

**Результат** — Перо работает при любом разрешённом размещении, конфликтующий перенос сохраняет все вещи.

**Сценарий** — По открытому рецепту изготовить перо и улучшить до легендарного. Положить в шахтёрскую сумку. Попробовать взять второе в руку и внутри полного рюкзака. Упасть, меняя размещение первого.

**Зависимость** — Ограничение должно работать внутри обоих видов сумок.

## Критерии приёмки

- [x] **Логический сервер** — Один вид учитывается один раз в обеих руках, инвентаре и сумках независимо от редкости. Конфликтующий перенос отклонён целиком. Легендарное перо исключает урон от падения.
- [x] **Данные для игроков** — Здоровье сохранено, второе перо и всё содержимое отклонённой сумки остались на месте. Перекладка не удваивает защиту.
- [x] Сравнить защиту пяти редкостей по таблице. Применить проверку одного экземпляра ко всем видам при их добавлении.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Перо лёгкости доступно по [предварительному рецепту](../../balance/spec.md#артефакты), повышается через четыре материала. Для этой проверки рецепт считается известным. Открытие и ограничение доступа входят в [12.06](../../permanent-rewards/issues/06-equipment.md). При наведении видны редкость, процент защиты, правило ношения и следующее улучшение. На сервере источник падения проверяется после обычной защиты. Оба вида сумок, обе руки, инвентарь и курсор учитываются без удвоения. Конфликтующий перенос останавливается до изъятия, при ручном действии видна причина. Условия обмена и возврата с закрытого верстака записаны в [спецификации](../spec.md#ношение-и-защита).

Сценарий 34. Обычное, необычное, редкое, эпическое и легендарное перья из 10 единиц оставляют 8/6/4/2/0. Легендарное сохраняет все 20 здоровья. Проверены иной источник урона, перестановка в обе сумки, обе руки и на курсор, конфликт с занятым последним слотом рюкзака, разные редкости, обмен, повторный крафт, копирование и порядок перемещения в творческом режиме. Для следующих видов та же проверка единственности и ресурсов выполняется по перечислению видов.

`./gradlew -q test --tests '*Artifact*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*Jetpack*Test' --tests '*Observer*Test' --tests '*InventoryLossTest' --tests '*CoreStorageTest' --tests '*Defeat*Test'` (160), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test'` (920), `./gradlew -q build` (927) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 39 JSON, совпадение 124 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Дополнительно `javap -p -c -s` и `javap -v` для JAR и NeoForge 21.1.269, проверены точки вмешательства в меню и инвентарь, оба вызова быстрого переноса, запись творческого слота и порядок урона. В изолированной проверке JAR с подменой окружения (`javac -proc:none`, `java -ea`) проверены остаток урона владельца и другого игрока, перенос из контейнера, в том числе в творческую ячейку, и отказ подбора для 90 сочетаний. Реальная синхронизация слотов, клики и потеря здоровья в игре остаются на финальную приёмку.
