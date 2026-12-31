Status: resolved
Type: task
Blocked by: [Ядро 05](../../core/issues/05-storage.md)

# 05. Заправить автоматический бур и получить первый слой

[Спецификация](../spec.md) · [Сценарий 30](../spec.md#testing-decisions) · [Реестр №6, 8, 127, 138, 139](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Где и с какой скоростью бур снабжает базу?

**Результат** — Заправленный бур добывает слой под собой и сразу отправляет материалы на базу.

**Сценарий** — С открытым рецептом собрать и улучшить бур. При действующем ядре поставить над камнем в разных направлениях, проверить без угля и после заправки.

**Зависимость** — Результат проходки забирают из хранилища действующего ядра.

## Критерии приёмки

- [x] **Логический сервер** — Разрешает установку только в мире добычи, при отказе сохраняет предмет. Только с топливом и ядром копает вниз сечениями 3/5/7/9/11 на сторону. Слой в модели занимает 60/50/45/40/30 секунд.
- [x] **Данные для игроков** — Видны площадь, скорость, глубина, уголь и материалы у ядра без местного сундука. При достатке топлива за 15 минут крайние ступени дают 135 и 3 630 блоков.
- [x] Учесть уголь за фактические блоки с сохранением остатка. Норму измерить при проверке выхода, без фиксированной цены из примера.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Реализован стационарный блок и предмет `everdeep:auto_drill`. При установке логический сервер сверяет измерение и доступ, при отказе сохраняет предмет. Общий рецепт улучшения принимает как инструменты и сумки, так и предмет блока. [Порядок заправки, проходки и осмотра](../spec.md#автоматический-бур), [предварительные рецепт и расход](../../balance/spec.md#снаряжение). Для камня сервер рассчитывает обычную добычу киркой без чар, удаляет блок без местного дропа и передаёт материалы в хранилище ядра. Формат сохранения 11 хранит состояние каждого бура, включая неполный слой. У старых миров без буров список пуст.

Сценарий 30 проверен через Siege с подставными породой, предметами и установкой. Проверены четыре запрещённых измерения, ошибка установки и занятая позиция, отсутствие ядра и топлива, пять ступеней изготовления и сечения, отказ разрушения, повторный вход в проходку, замена устройства. Проверены глубина, скорость и остаток топлива в подписях, просмотр запасов двумя участниками, получение девяти булыжников у ядра и повтор запроса. За 15 минут на сплошном камне крайние ступени дали 135 и 3 630 блоков, потрачено 2 и 7/64 и 56 и 46/64 куска угля соответственно. Проверены запись и чтение NBT двух установок, остановка за тик до выдачи и продолжение прерванного слоя после заправки. Сверены `javap -p -c` по JAR и локальные исходники NeoForge 21.1.269 для установки, расхода предмета, заправки и разрушения.

Сейчас обрабатываем сплошной камень на загруженном участке. Смешанные слои и возврат при демонтаже относятся к [07.06](06-mixed-layer.md), удержание участка к [07.07](07-remote-drill.md), перенос после победы к [07.08](08-relocate.md). Рецепт зарегистрирован без стартовой выдачи. До [12.06](../../permanent-rewards/issues/06-equipment.md) при отключённом ограничении крафта его можно собрать вручную до открытия. Игровую установку с разных сторон, эффект заправки и выпадающие материалы проверить на финальной приёмке.

`./gradlew -q test --tests '*AutoDrill*Test' --tests '*CoreStorageTest' --tests '*SiegeSaveTest' --tests '*StoragePacketsTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*BaseBoundaryTest' --tests '*SiegePauseTest' --tests '*Admission*Test' --tests '*CorePlacementTest' --tests '*Mining*Test'` (226), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test'` (776), `./gradlew -q build` (784) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 111 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Приёмка 72cbebc выявила две ошибки. `./gradlew -q test --tests '*AutoDrill*Test'` воспроизвела пропуск угля во второй руке и начало клиентской установки до ответа сервера. Проверены `BlockItem.place`, `Minecraft.startUseItem`, обработка ПКМ и синхронизация слотов NeoForge 21.1.269. Теперь клиент подтверждает только нажатие, сервер устанавливает устройство и списывает предмет. В тесте двух попыток на одном месте остался один установленный бур и один предмет у второго игрока. При заправке проверены четыре сочетания наличия угля в руках. Берётся только первая подходящая стопка. После правок прошёл 31 профильный тест. В игровой приёмке сверить инвентари после одновременных щелчков. Повторены обе команды `./gradlew -q test` выше (231 и 781), `./gradlew -q build` (789), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 111 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

Проверка 72cbebc выявила пропуск угля во второй руке и временно пустой клиентский слот при отказе второй одновременной установки. До повторной приёмки заблокированы 07.06–07.08, 10.04 и 12.06.
