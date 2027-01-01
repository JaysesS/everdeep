Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md)

# 04. Задержать противника поршневым отбойником

[Спецификация](../spec.md) · [Сценарий 23](../spec.md#testing-decisions) · [Реестр №6, 152, 159–161](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как удержать проход без боеприпасов?

**Результат** — Отбойник отбрасывает противника от ворот и не требует зарядов.

**Сценарий** — По открытому рецепту собрать из поршня, двух досок и железа. Подвести вплотную спереди противника, через секунду второго, сбоку игрока. Повторить парой устройств.

**Зависимость** — Проверяется воздействие только на противников волны.

## Критерии приёмки

- [x] **Логический сервер** — В базе толкает прямо от лицевой стороны без боеприпасов. В модели обычный толчок до 3 блоков, интервал 2,5 секунды. Преграды ограничивают движение.
- [x] **Данные для игроков** — Видно новое положение первой цели. Второй через секунду и игрок не сдвинуты. Сравнить пять ступеней до 5 блоков за срабатывание с интервалом 1,7 секунды.
- [x] Проверить ослабленный толчок мини-босса, устойчивость босса и временную защиту одной цели от повторных толчков всех устройств. Не закреплять неизвестную длительность как согласованную.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Реализован everdeep:piston_pusher. Поршень, две доски и железный слиток дают обычный отбойник. Направление задаёт установка, редкость повышается четырежды. Осмотр показывает дистанцию и интервал. [Предварительные решения](../spec.md#поршневой-отбойник) по №6, 65–66, 122, 126, 152–153, 159–161, 210, 216–217 включают зазор до 1/8 блока, половину дистанции для мини-босса и общую защиту цели на 60 активных тиков. Они требуют сравнения в 09.05. Рецепт считаем открытым до 12.05.

Сценарий 23. Два защитника установили орудие в базе. При подходе рядового спереди логический сервер сдвигает только его до преграды. В коде сверено единое положение для обоих получателей. Через 20 тиков второй противник остаётся на месте, игрок сбоку и обычный моб не затронуты. На всех ступенях без боеприпасов проверены 3 / 3,5 / 4 / 4,5 / 5 блоков за 50 / 46 / 42 / 38 / 34 тика, четыре направления, ближайшая цель и равенство, зажатая цель, мини-босс, голем, два встречных отбойника. Проверены перенос, пролом, гибель, победа, поражение и формат 19 с двойным восстановлением после паузы и ожидания загрузки. До сохранения защиты повторные толчки проходили раньше срока в четырёх случаях, после исправления проходят на 60-м активном тике.

Проверки без запуска Minecraft

- `./gradlew -q test --tests '*Pusher*Test'` (24) и `./gradlew -q test --tests '*WeaponResourcesTest'` (9).
- `./gradlew -q test --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Weapon*Test' --tests '*Projectile*Test' --tests '*Pusher*Test'` (221).
- `./gradlew -q test --tests '*Turret*Test' --tests '*Core*Test' --tests '*AutoDrill*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*Breach*Test' --tests '*Base*Test' --tests '*Golem*Test' --tests '*Gear*Test' --tests '*HandDrill*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test'` (646).
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test'` (1285).
- `./gradlew -q build` (1292 без ошибок и пропусков). Проверены JAR 0.1.0, точка входа, версия и зависимости, классы, ресурсы, 69 JSON и совпадение 162 ключей двух локализаций. Через `javac -proc:none` и `java -ea` проверена загрузка 50 элементов модели, через `javap -p -s -c` проверены регистрации, поворот, перемещение и запись защиты. Клиентскую синхронизацию в живом мире, звук, частицы и вид в игре проверять в 00.27–00.28.

После замечаний к 3064305 воспроизвели ложный успех без применения перемещения. В изолированной копии через `javac -proc:none` и `java -ea` с JUnit Platform удаление вызова перемещения оставляло зелёными 5 из 5 проверок движения. Новый тест с неподвижной целью упал до исправления. Теперь сервер проверяет позицию, которую отслеживает после перемещения, до начала защиты и перезарядки. Через `ClientboundMoveEntityPacket.Pos` и два экземпляра `VecDeltaCodec` проверяем данные движения для двух защитников. При удалении вызова в проверяемом адаптере падают все четыре направления. Числа первой модели для мини-босса и защиты проверяем отдельно от общих правил.

`./gradlew -q test --tests '*PusherMovementTest'` (6), повторные команды выше для отбойника (31), орудий (228), смежных механик (1292) и `./gradlew -q build` (1299) прошли без ошибок и пропусков. Повторно проверены JAR 0.1.0, классы и ресурсы, 69 JSON, 162 ключа. `javap -v -p` подтвердил привязку к trackingPosition, teleportTo и вызов перемещения. Реальная доставка пакетов и движение на экранах остаются на игровую приёмку. Minecraft не запускался.

## Comments

После приёмки 3064305 задача снова открыта. Удаление mob.teleportTo в изолированной копии оставило 5/5 тестов движения зелёными. Нужно проверять фактическое изменение общей позиции и разделить временные параметры и правила. Зависимая 09.05 приостановлена.
