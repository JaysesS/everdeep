Status: resolved
Type: task
Blocked by: 05, [Миры 03](../../worlds/issues/03-portals.md), [Поражение 03](../../defeat/issues/03-last-defender.md)

# 08. Перенести буры после победы и потерять при поражении

[Спецификация](../spec.md) · [Сценарий 49](../../worlds/spec.md#testing-decisions) · [Реестр №3, 143, 218](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Нужно ли ставить буры заново после каждой волны?

**Результат** — После победы установки продолжают снабжать прежнее ядро, после поражения команда начинает без них.

**Сценарий** — Установить два бура разной редкости, дождаться доставки материалов и победить. Повторно передать тот же исход, затем проиграть следующую волну и установить новое ядро.

**Зависимость** — Действующие установки переносятся на поверхность с готовыми порталами либо удаляются при полном поражении.

## Критерии приёмки

- [x] **Логический сервер** — При замене останавливает расход и проходку. Переносит по одному экземпляру с прежней редкостью, запасом угля и связью с ядром. Сохраняет горизонтальные координаты над новой поверхностью и начинает с первого слоя. При отсутствии опоры или пересечении с площадкой, порталами или другим буром выбирает ближайшее пригодное место.
- [x] **Данные для игроков** — После победы доступны два бура и прежние материалы без удвоения. После поражения нет устройств и топлива, новое хранилище пусто.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

[Перенос и выбор места](../../worlds/spec.md#автоматические-буры-при-обновлении) выполняются в закрытом поколении после подготовки порталов. Сервер сохраняет выбранные координаты, редкость и точный запас угля до установки. В формате 13 запись о готовом плане исключает повторный расчёт высоты. Файлы формата 12 без плана проходят обычный поиск. Переход открывается после установки всех блоков. Ранее добытые материалы остаются у ядра. При первом входе каждому игроку приходят координаты. Поражение очищает записи и закрывает поколение со старыми устройствами.

Сценарий 49 проверен через общую осаду и подставной участок. Обычный и редкий буры доставили 57 булыжников, сохранили свои остатки и после победы начали с нулевой глубины. Первый новый слой обычного бура довёл запас обоих до 66. Проверены повтор исхода, задержка загрузки, совпадение X и Z, отсутствие опоры, границы портала и мира, поиск в несколько тиков, удаление блока в старом поколении, NBT до и после прерывания между двумя установками, повторный вход каждого участника. После поражения установок нет, у нового ядра пусто. Проверены вызовы установки и проверки опоры, подключение переноса, запись поколений и отправка координат через `javap -p -c` для мода и NeoForge 21.1.269. Реальную генерацию рельефа, запись чанков, стоимость поиска у больших водоёмов и отображение координат проверить при игровой приёмке.

`./gradlew -q test --tests '*AutoDrill*Test' --tests '*CoreStorageTest' --tests '*SiegeSaveTest' --tests '*StoragePacketsTest' --tests '*PauseTest' --tests '*Mining*Test' --tests '*ExpeditionTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*Portal*Test' --tests '*ArrivalPlatformTest' --tests '*ClearanceTest' --tests '*Defeat*Test' --tests '*InventoryLossTest' --tests '*ReadinessTest' --tests '*ResetBaseTest' --tests '*CorePlacementTest'` (334), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest'` (819), `./gradlew -q build` (826) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 113 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Исправление после приёмки 8f86d41. До правки три новых проверки из 70 по `./gradlew -q test --tests '*AutoDrill*Test'` воспроизвели зависание при потере опоры или сужении границы и повтор координат после возрождения. Теперь сервер различает ожидание чанка и непригодную точку. Повторный поиск затрагивает только подтверждённые непригодные точки с отсутствующим блоком. Если нужно снять уже установленный бур в закрытой шахте, сервер сначала подтверждает снятие без выпадения предметов. Новые места сохраняются до продолжения установки. Отметка о сообщении переживает смерть в `PlayerPersisted`. В сценарии 49 время проходки берётся из состояния бура. Оба участника видят остаток 2 после выдачи 64 из 66 через ядро и повтора запроса. После правок прошла 71 проверка буров, включая загрузку обоих вариантов пересмотренного плана. Проверку физической записи чанков и возрождения в игре оставляем на 00.27–00.28. Повторены обе команды `./gradlew -q test` выше (338 и 823), `./gradlew -q build` (830), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 30 JSON, совпадение 113 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

Приёмка 8f86d41. После записи плана при сужении границы или потере опоры вторая установка навсегда задерживает смену поколения. После обычной смерти игрок повторно получает координаты. Переоткрыты перенос и проверка сценария 49, зависимые 00.18 и 00.19 остаются открытыми.
