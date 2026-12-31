Status: resolved
Type: task
Blocked by:

# 10. Взлететь в джетпаке вместо нагрудника

[Спецификация](../spec.md) · [Сценарии 46, 47](../spec.md#testing-decisions) · [Реестр №6](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — На какую высоту хватит тяги?

**Результат** — Джетпак позволяет подняться из шахты с сохранением остальных частей брони.

**Сценарий** — В полном комплекте брони заменить нагрудник джетпаком. Удерживать прыжок в воздухе с обычным горизонтальным управлением, отпускать и снимать предмет. Повторить для пяти редкостей.

## Критерии приёмки

- [x] **Логический сервер** — Свойства остальных частей сохранены. Сам джетпак в модели не даёт брони. Скорости 4–8 блоков в секунду при 4–8 секундах тяги дают 16/25/36/49/64 блока. Без тяги обычное падение.
- [x] **Данные для игроков** — Видны защита, слот и секунды тяги. Из рук и сумки устройство не работает.
- [x] Проверить получение в выживании и повышение редкости. Способ получения джетпака не определён в №127, зафиксировать выбранный вариант при проработке рецептов.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

[Первая модель](../spec.md#джетпак) по №6 и 127. Книга открывает рецепт с первого тика, используются [обычные материалы](../../balance/spec.md#джетпак). Расход хранится на предмете и сохраняется при улучшении. Надеть в слот нагрудника или ПКМ. В полёте удерживать прыжок. Игрок видит оставшиеся секунды и шкалу. Клиент отправляет только состояние кнопки. Сервер расходует заряд на надетом экземпляре, поднимает игрока с проверкой столкновений и передаёт высоту. В конце подтверждается последняя высота, сохраняется горизонтальная скорость.

Сценарий 46 и подъём из 47. Слот и отсутствие собственных модификаторов брони проверены через API предмета и байткод. На примере комплекта с 15 очками снятие нагрудника оставляет 9. У всех пяти ступеней проверены отдельные тики, 16/25/36/49/64 блока без учёта начального прыжка и ноль на последнем тике. Отдельно проверены снятие, отпускание, повторные сообщения, пауза, недопуск, прерванная связь, подсказка, рецепт и четыре повышения редкости через NBT. Восстановление на опоре и сравнение с глубиной буров относятся к 07.11.

Через `javap -p -c -s` и `javap -v` сверены сигнатуры mixin с NeoForge 21.1.269, порядок тика и обработки пакета движения, слот, регистрации, HUD и передача высоты. Реальные столкновения, показ брони и тяги, плавность полёта у двух клиентов и завершение подъёма на сервере проверить в 00.27–00.28.

`./gradlew -q test --tests '*Jetpack*Test' --tests '*Admission*Test' --tests '*SiegePauseTest' --tests '*CreativePickupTest' --tests '*LavaCool*Test' --tests '*Bag*Test' --tests '*ExpeditionTest' --tests '*Mining*Test' --tests '*Defeat*Test'` (127), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test'` (880), `./gradlew -q build` (887) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 36 JSON, совпадение 120 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
