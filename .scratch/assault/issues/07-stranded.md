Status: resolved
Type: task
Blocked by: 03, [Волны 02](../../waves/issues/02-invasion.md)

# 07. Завершить зачистку при недоступном ядре

[Спецификация](../spec.md) · [Сценарий 7](../spec.md#testing-decisions) · [Реестр №125](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как добить последнего противника в изолированной полости?

**Результат** — Команда может найти и уничтожить изолированного врага без ложной зачистки.

**Сценарий** — Перекрыть все пути неразрушаемыми блоками без возможности постройки. Открыть проход, отдельно полностью изолировать врага.

**Зависимость** — Врагу без маршрута нужен доступный выход вторжения.

## Критерии приёмки

- [x] **Логический сервер** — Ждёт у ближайшей достижимой позиции, атакует доступных защитников и пересматривает путь. Из полной изоляции возвращает того же врага к выходу.
- [x] **Данные для игроков** — Без гибели нет выплаты или победы. Сохраняются здоровье и остаток, после устранения врага зачистка завершается.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Без доступного пути к ядру сохраняется движение до ближайшей найденной позиции, затем ожидание с проверкой целей и маршрутов на следующем приказе. [Предварительное решение №125](../spec.md#недоступное-ядро) отличает открытую позицию, доступную через обычный блок область и полную изоляцию. Из замкнутой полости сервер переносит того же противника на свободный выход объявленной стороны. Подкреплений, выплат и победы за перенос нет.

Проверены неразрушаемая преграда и открытие прохода, выбор видимого защитника, неизвестный участок, полость с обходом за углом, потеря опоры портала, закрытый сектор, пауза, повтор в одном приказе, сохранение и восстановление UUID, места и 3,5 здоровья, ответ двум участникам до гибели и при победе. Навигация, данные уровня и состояние сущности в тесте подставные. В JAR через `javap -p -c` проверены вызовы обеих веток сближения, чтения загруженного чанка, переноса существующего моба, сброса скорости и падения, показа портала. Реальное перемещение и частицы проверяются при игровой приёмке.

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*Builder*Test' --tests '*Wave*Test' --tests '*BaseBoundaryTest' --tests '*ResetBaseTest' --tests '*ResumeReserveTest' --tests '*Stranded*Test' --tests '*InvasionPortalTest' --tests '*ClearanceTest' --tests '*BattleEntitiesTest'` (336), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test'` (675), `./gradlew -q build` (686) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 17 JSON, совпадение 87 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После замечаний к 8bf8bbd воспроизвели повторное движение к собственной клетке над крышей ядра. Сдвинутая цель и путь из одного узла теперь требуют проверки полости. В обоих вариантах сближения проверили весь приказ до переноса. При открытии прохода принимается настоящий полный путь. После переноса повторно запросили и сравнили у обоих защитников актуальный состав, остаток, этап и баланс до зачистки. Повторены обе команды `./gradlew -q test` выше (338 и 677), `./gradlew -q build` (688), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 17 JSON, совпадение 87 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

После проверки b05efaa воспроизвели оба падения при очистке пути как в PathNavigation.stop(). Теперь тест сверяет цель движения до возврата и пустой путь после него. Варианты проходят общую регистрацию приказов, включая доступный обход. В изолированных копиях через `javac -proc:none` и `java` с JUnit Launcher проверили чувствительность StrandedEnemyTest. Контроль прошёл 7 из 7. Удаление сверки цели и длины по отдельности вызвало по одному падению, пропуск регистрации исполнителя дал три падения. Повторены обе команды `./gradlew -q test` выше (341 и 680), `./gradlew -q build` (691), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 17 JSON, совпадение 87 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

При проверке 8bf8bbd выявлен случай замкнутой ячейки прямо над ядром. Наземная навигация сдвигает цель вверх до ног моба и возвращает одноклеточный путь с признаком достижения. Проверить перенос при недоступном ударе.

Повторная приёмка b05efaa выявила, что тест задаёт внутренние коллекции приказов и ожидает старый путь после остановки. Сверить остановку с PathNavigation, разделить проверки цели и длины пути, провести варианты через общую регистрацию. До приёмки заблокирована 00.21.
