Status: resolved
Type: task
Blocked by:

# 04. Пройти ручным буром камень и руду за цикл

[Спецификация](../spec.md) · [Сценарий 29](../spec.md#testing-decisions) · [Реестр №6, 7, 127, 133–137](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Какую часть квадрата добудет изношенный бур?

**Результат** — Игрок добывает доступную породу одним действием по квадрату 3×3.

**Сценарий** — Скрафтить доступный сразу бур. Пройти восемь камней и одну доступную руду на стене, полу и потолке, в том числе присев. Сравнить пять редкостей.

## Критерии приёмки

- [x] **Логический сервер** — Квадрат 3×3 параллелен грани, один цикл по самому медленному доступному блоку. Девять блоков стоят девять прочности. При нехватке идти от центра в стабильном порядке.
- [x] **Данные для игроков** — Видны добыча и износ. Прочность 600/900/1350/2000/3000, скорость ×1/1,25/1,5/1,75/2 относительно железной кирки, улучшение не стирает износ.
- [x] В обоих мирах проверить уровни железа для двух первых и алмаза для остальных. Сохранить недоступную руду, жидкость, хранилища, ядро, отмеченные постройки и неразрушаемые блоки.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Добавлен `everdeep:hand_drill` с моделью, текстурой, переводами, рецептом и выдачей в книгу с начала игры. [Управление и порядок проходки](../spec.md#ручной-бур), [расходы и расчёты](../../balance/spec.md#снаряжение). Используется общий рецепт повышения редкости с сохранением прежнего ID `everdeep:bag_upgrade`. Копия исходной вещи получает новую редкость, бур получает также предел прочности и характеристики инструмента. Подсказка сообщает уровень, скорость, прочность и следующее улучшение. Время определяется по скорости добычи в момент щелчка. Сервер пропускает изменившиеся и защищённые ячейки, проводит каждое разрушение через обычную добычу игрока. При отказе износ не списывается.

Сценарий 29 проверен через Siege. При ПКМ по каждой из шести граней стоя или в приседе получены восемь единиц булыжника и единица железного сырья за 15 тиков обычным буром. Расход 9 прочности. В обоих мирах проверены пять редкостей, твёрдая порода, защищённые блоки, центр и порядок при малом остатке. Проверены повторное действие, одновременная работа двух добытчиков, отказ разрушения, пауза, наблюдатель, износ 599 до и после улучшений, ресурсы и общие правила сумок. В тестах мир, инвентарь, выдача добычи и входные стопки подставные. Сверены обработчики клика, скорость и разрушение по локальным исходникам NeoForge 21.1.269 и через `javap -p -c` по обоим JAR. Фактическое выпадение предметов и опыта, показ подсказок, таймер, обновление прочности у двух клиентов и реакцию редстоуновой руды проверить на игровой приёмке.

`./gradlew -q test --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*BaseBoundaryTest' --tests '*SiegePauseTest' --tests '*Admission*Test' --tests '*CorePlacementTest' --tests '*Mining*Test'` (116), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test'` (741), `./gradlew -q build` (749) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 26 JSON, совпадение 105 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.
