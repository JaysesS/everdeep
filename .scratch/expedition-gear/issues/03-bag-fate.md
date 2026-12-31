Status: resolved
Type: task
Blocked by: 01, [Миры 01](../../worlds/issues/01-expedition.md), [Поражение 02](../../defeat/issues/02-observer.md), [Поражение 06](../../defeat/issues/06-inventory-loss.md)

# 03. Вернуть или потерять заполненные сумки

[Спецификация](../spec.md) · [Сценарий 28](../spec.md#testing-decisions) · [Реестр №47, 92](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Какая добыча переживёт гибель владельца?

**Результат** — Сумки и содержимое следуют судьбе владельца при переходе, победе и поражении.

**Сценарий** — Перейти между мирами с обеими полными сумками. Погибнуть и переподключиться до победы союзника. Повторить при поражении.

**Зависимость** — Проверяются заполненные вещи при переходе, возвращении и очистке инвентаря.

## Критерии приёмки

- [x] **Логический сервер** — После перехода и победы возвращает содержимое и редкость один раз. При поражении удаляет обе сумки целиком.
- [x] **Данные для игроков** — Игрок получает исходные слоты после победы и пустой инвентарь после поражения, включая поздний вход.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 28 и потеря инвентаря из сценария 17 используют существующие [правила переноса](../spec.md#сумки-после-перехода-и-исхода-волны). Достаточно одного экземпляра сумки с компонентами. Переход перемещает игрока, перехват смерти сохраняет его инвентарь, при возвращении отдельно выдаются отложенные вещи с курсора. При поражении общая очистка охватывает обе руки, вложения и курсор. Дополнительное хранение сумок в осаде привело бы к риску повторной выдачи.

Пять проверок `BagFateTest` через Siege с двумя участниками. В слоте 5 эпическая шахтёрская сумка с 36 стопками железного сырья, во второй руке легендарный рюкзак с 54 стопками булыжника. Проверены обе стороны перехода, вход в шахте, отмена смерти, вход наблюдателем до победы союзника, победа в отсутствие владельца, поражение в сети и при позднем входе. После победы совпадают все поля исходных вещей, дополнительная сумка с курсора возвращается один раз. После поражения первый доступный игроку инвентарь пуст, сумка с курсора удалена, новый рюкзак переживает следующий вход. Сверены исход для обоих игроков, допуск к голосованию, повторная загрузка мира и игрока через NbtIo.

Подставные предметы содержат данные слотов и компонентов, редкость записывается через кодек мода. Перемещение, меню и передача инвентаря моделируются. По исходникам NeoForge сверены Inventory.save, Entity и ItemContainerContents. По `javap -p -c` проверены переход, перехват смерти, очистка, возврат, отправка в личное меню и вход в JAR. Сохранение настоящих ItemStack и видимость содержимого на двух клиентах проверить в игре при финальной приёмке.

`./gradlew -q test --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*ObserverItemsTest' --tests '*InventoryLossTest' --tests '*Admission*Test' --tests '*SiegePauseTest' --tests '*StoragePacketsTest' --tests '*CoreStorageTest' --tests '*Mining*Test' --tests '*ExpeditionTest' --tests '*AftermathTest' --tests '*ObserverTest' --tests '*OfflineAllyTest' --tests '*OrdinaryDeathTest' --tests '*Defeat*Test' --tests '*CreativePickupTest' --tests '*SiegeSaveTest' --tests '*ClearanceTest'` (256), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest'` (716), `./gradlew -q build` (724) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 23 JSON, совпадение 98 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После проверки 7f73eba выделен общий для сервера и теста путь `ObserverReturn.returnWithItems`. Успешное перемещение подтверждает возрождение, выдачу разрешённых вещей и передачу личного меню. Отказ перемещения оставляет выдачу до повторной попытки. В проверке подставлены само перемещение, укладка предмета и меню Minecraft. Обе сохранённые сумки открываются через `Siege.openBag` на данных меню, сверяются редкости и все 90 вложений. В изолированных копиях через `javac -proc:none` и JUnit Launcher сравнили три ошибки. Раньше все пять тестов пропускали каждую. Теперь удаление выдачи с курсора выявляет один тест, удаление отправки меню три, опечатку в ключе `minecraft:container` все пять. Повторены обе команды `./gradlew -q test` выше (256 и 716), `./gradlew -q build` (724), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 23 JSON, совпадение 98 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

На проверке 7f73eba все пять случаев пропускали удаление выдачи с курсора, отправки личного меню и опечатку в ключе содержимого сумки. Усилить проверку фактического результата через серверный обработчик и повторное открытие. До приёмки заблокирована 00.20.
