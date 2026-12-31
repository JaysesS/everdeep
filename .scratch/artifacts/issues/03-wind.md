Status: resolved
Type: task
Blocked by: 01

# 03. Ускорить ходьбу и бег кольцом ветра

[Спецификация](../spec.md) · [Реестр №41, 146](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как изменится путь за одинаковое время?

**Результат** — Кольцо меняет скорость передвижения из сумки или инвентаря.

**Сценарий** — Изготовить кольцо по открытому рецепту и улучшить его на каждой ступени. Пройти и пробежать один путь с ним и без, переложить в сумку, затем снять.

**Зависимость** — Применяется ограничение на ношение и учёт из сумок.

## Критерии приёмки

- [x] **Логический сервер** — Прибавляет 8/12/18/25/35% к ходьбе и бегу один раз. Снятие возвращает исходные скорости. Другие характеристики не меняются.
- [x] **Данные для игроков** — Игрок видит активное ускорение и соответствующее перемещение.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

По [предварительному рецепту](../../balance/spec.md#артефакты) из заряда ветра, нити, золотого самородка и осколка аметиста получается обычное кольцо. Проверены четыре повышения редкости, обе локали, модель и иконка. Открытие и ограничение доступа — [12.06](../../permanent-rewards/issues/06-equipment.md).

Логический сервер вычисляет процент по носимому кольцу и обновляет только временную прибавку к итоговой скорости движения. Клиент показывает иконку и процент по синхронизированному атрибуту. Для каждой редкости проверены независимость союзника, повторное открытие обеих сумок, перенос через курсор, отказ от дубликата, отсутствие влияния на защиту и снятие. Первая модель проверяется отдельно (8/12/18/25/35%). В модели ровного пути за 100 тиков при ходьбе и беге сохраняются множитель экипировки и прибавка за бег, после снятия возвращается исходный путь.

`./gradlew -q test --tests '*Artifact*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*Jetpack*Test' --tests '*Observer*Test' --tests '*InventoryLossTest' --tests '*CoreStorageTest' --tests '*Defeat*Test' --tests '*RushTest' --tests '*WaveAdaptationTest'` (279), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test'` (981), `./gradlew -q build` (988) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 46 JSON, совпадение 132 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Через `javap -p -c -s` и `javap -v` проверены регистрация события тика, обновление атрибута, штатная отправка владельцу, получение клиентом и слой интерфейса. На JAR через `javac -proc:none` и `java -ea` с подменой окружения и настоящим AttributeInstance проверены ходьба и бег, пять редкостей, отсутствие повторных изменений при переносе, восемь состояний без прибавки, союзник и регрессии оберегов и пера. Фактическое движение, обмен и отрисовка остаются на игровую приёмку.

При приёмке dd03630 на одном владельце воспроизведено сохранение +35% во время подъёма на джетпаке. Теперь в конце тика подключения после обработки движения сервер передаёт в проверку кольца фактическую тягу. Старый слушатель тика снят. При обычном прыжке без тяги кольцо продолжает действовать. Для каждой редкости проверен также перенос на курсор и обратно. Повторены команды выше, 283 профильных теста, 985 смежных, 992 при полной сборке без ошибок и пропусков. Проверены JAR 0.1.0, 46 JSON и по 132 ключа переводов, `javap -p -c -s` и `javap -v` для подключения и атрибутов, `git diff --check`. На стендах с `javac -proc:none` и `java -ea` при подъёме с 40 до 41 за пять тиков значение индикатора все пять раз равно нулю и после сброса тяги снова равно 35. Повторены проверки пути и переноса. Minecraft не запускался.

## Comments

Проверка dd03630 на одном игроке выявила активный индикатор кольца во время тяги джетпака. Обычный прыжок должен сохранять прибавку. Правки 08.04 отложены отдельно.
