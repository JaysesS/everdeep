Status: resolved
Type: task
Blocked by: [Ядро 01](../../core/issues/01-place.md)

# 02. Купить припасы у ядра во время подготовки

[Спецификация](../spec.md) · [Сценарии 15, 16](../spec.md#testing-decisions) · [Реестр №20, 44, 165](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Сколько партий можно купить без повторного списания?

**Результат** — На доступные монеты участник получает полную партию припасов у ядра.

**Сценарий** — С 24 монетами купить 64 булыжника и 16 стрел, затем запросить 8 брёвен. Проверить хлеб, продажу, покупку в бою и полный инвентарь.

**Зависимость** — Магазин открывается у установленного ядра.

## Критерии приёмки

- [x] **Логический сервер** — Списывает 10 и 8, отклоняет брёвна за 12, за 6 доступны 4 хлеба. Если вся партия не помещается, отказывает без списания. Продажи и покупки в бою недоступны.
- [x] **Данные для игроков** — У обоих остаток 6 до хлеба, вещи только у покупателя. Отказы сообщают причину.
- [x] Из 30 разрешены три разные покупки по 10, четвёртая отклонена. Повтор одного номера запроса того же игрока не выдаёт вторую партию.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Во время подготовки ПКМ по ядру открывает окно с вкладками ремонта и магазина. Клиент отправляет только идентификаторы окна, запроса и товара. Сервер проверяет игрока, этап, доступ к выбранной части ядра, цену и вместимость инвентаря. После оплаты партия попадает покупателю, общий остаток получают оба игрока. Причина отказа приходит покупателю. Продажи нет. [Предварительные решения](../spec.md#покупка-у-ядра) касаются расположения вкладки, дубовых брёвен и порядка запросов.

Сценарии 15 и 16 первой модели. Из 24 монет после покупки 64 булыжников и 16 стрел оба видят 6. Восьми брёвен за 12 игрок не получает. Четыре хлеба за 6 оставляют ноль. Из 30 разрешены ровно три партии булыжника. Проверены повтор номера после успеха и отказа, попытка потратить те же деньги другим игроком во время выдачи, неполное место, полный инвентарь, чужое и устаревшее окно, потеря доступа к угловой части, пауза, бой и сохранение остатка после загрузки. Проверены кодеки окна, покупки и ответа с причинами на двух языках.

- `./gradlew -q test --tests '*Shop*Test'` — 11 тестов.
- `./gradlew -q test --tests '*Shop*Test' --tests '*Income*Test' --tests '*Core*Test' --tests '*Storage*Test' --tests '*Siege*Test' --tests '*Admission*Test' --tests '*Observer*Test' --tests '*CountdownTest' --tests '*ReadinessTest' --tests '*PauseTest' --tests '*ResetBaseTest' --tests '*OrdinaryDeathTest' --tests '*InventoryLossTest'` — 297 тестов.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test'` — 1363 теста.
- `./gradlew -q build` — 1370 тестов без ошибок и пропусков. Через Python zipfile сверены точка входа, метаданные 0.1.0, классы, ресурсы, 69 JSON и по 171 ключу в локалях.
- `javap -c -p -cp build/libs/everdeep-0.1.0.jar dev.jayse.everdeep.server.ShopInventory dev.jayse.everdeep.network.RepairPackets dev.jayse.everdeep.server.CoreRepairs dev.jayse.everdeep.client.RepairScreen` — проверены диапазон обычных слотов, предварительная и фактическая вставка, направления пакетов, проверка дистанции и блока, отправка покупки и синхронизация инвентаря.
- `git diff --check`, `git diff --cached --check` и сверка карты задач.

В тестах вместимость задана через границу инвентаря. Реальные слоты, сеть, нажатия и отрисовка требуют игровой приёмки 00.27–00.28. Minecraft не запускался. Дополнительные товары проверяются в 10.03–10.04, конкуренция с ремонтом и восстановление незавершённой операции в 10.05.

**Повторная проверка после 63b468f.** Вынесли состояние покупок из отрисовки. До исправления оба сценария из приёмки падали в `./gradlew -q test --tests '*ShopOrdersTest'`. После исправления все три теста прошли. Трата напарника меняет остаток с 24 до 16, но оставляет причину отказа. После запросов на булыжник и хлеб остаются сообщение о нехватке места в чате и подтверждение выдачи хлеба в окне. Запоздалый успех не вытесняет отказ по более новому запросу. Для проверки нехватки места, повтора запроса и повторной траты теперь берём размеры партий и цены из каталога, контрольные числа остались в примерах первой модели.

Повторены перечисленные выше команды тестов и сборки. Прошли 14, 300, 1366 и 1373 теста соответственно. Сверены JAR 0.1.0, 69 JSON и обе локали по 171 ключу. Через `javap -c -p -cp build/libs/everdeep-0.1.0.jar dev.jayse.everdeep.client.RepairScreen dev.jayse.everdeep.client.ShopOrders` проверены источник остатка и передача ответов окну и в чат. Проверены данные клиента без запуска Minecraft.

**Проверка после 0cfce90.** Контрольный пример независимо сверяет 8 дубовых брёвен за 12. В изолированной копии через `javac -proc:none` и `java -ea` с JUnit Launcher заменили партию на 7 за 11. До добавления проверки проходили все 7 тестов ShopTest, после замены в той же копии падает ровно пример первой модели. Рабочий каталог не менялся. Причины недоступности ядра и неверного номера покупки теперь отличаются от закрытого магазина и повторного запроса. Для новых вариантов ответа версия канала окна повышена до 3. На клиенте и сервере нужна одинаковая сборка.

При воспроизведении до исправления два ответа отличались от ожидаемых, отсутствовали строки перевода. После исправления повторены перечисленные команды тестов и сборки. Успешны 14, 300, 1366 и 1373 проверки. В JAR 0.1.0 проверены точка входа, метаданные, классы, 69 JSON и обе локали по 173 ключа. Через `javap -c -p` сверены версия канала и закрытие окна на обеих сторонах при потере доступа. Minecraft не запускался.

## Comments

Приёмка 63b468f. Два нажатия до первого ответа скрывают отказ на первое. При 24 монетах и месте только для четырёх единиц после запросов на булыжник и хлеб клиент показывает лишь выдачу хлеба. Работу над 10.03 отложили до повторной приёмки.

Повторная приёмка 0cfce90. Проверка повторов больше не зависит от цены и размера партии, но и отдельный контрольный пример не ловит изменение 8 брёвен за 12 на 7 за 11. Воспроизведено в изолированной копии через javac и JUnit. Проверить также формулировки отказов при недоступности ядра и пропуске номера покупки.
