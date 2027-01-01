Status: resolved
Type: task
Blocked by: 02, [Ядро 04](../../core/issues/04-repair.md)

# 05. Разделить последние монеты между покупкой и ремонтом

[Спецификация](../spec.md) · [Сценарий 16](../spec.md#testing-decisions) · [Реестр №20, 166, 221](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Можно ли потратить одни и те же десять монет дважды?

**Результат** — При одновременных тратах казна оплачивает только доступный результат.

**Сценарий** — Двое покупают по партии за 10 при остатке 10. Заменить вторую покупку ремонтом и поменять порядок на границе боя. Восстановить состояние между списанием и выдачей.

**Зависимость** — Сравниваются два способа расходовать одну казну.

## Критерии приёмки

- [x] **Логический сервер** — Обрабатывает по очереди, проверяя этап и доступный остаток. При 10 монетах оплачивает либо одну партию, либо один ремонт на 100 при подготовке. При базовой эффективности в бою за те же монеты восстанавливает 50. В бою остаётся только ремонт. После сбоя завершает недостающую часть один раз.
- [x] **Данные для игроков** — У обоих ноль после успешной траты. Товар только у одного либо одно изменение здоровья. Проигравший получает отказ с актуальными данными.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Реализован [порядок оплаты и восстановления](../spec.md#порядок-оплаты-и-восстановления). Оба пакета попадают в одну серверную очередь. После урона и смены этапа проверяем текущий доступ к ядру и остаток для каждого обращения. Каждому участнику передаются новые здоровье и казна. При отказе причина и остаток видны в личном чате. Закрытие окна не обгоняет предыдущие покупки, выход удаляет только свои заявки.

Предварительно по №20, 166 и 221 для покупки вместе со списанием запоминаем число оплаченных партий по покупателю и товару. Перед выдачей записываем осаду, число полученных партий хранится у игрока с инвентарём. При загрузке довыдаём целиком только недостающие партии. При ремонте здоровье и монеты меняются в одном состоянии осады. Формат 21 читает и прежние сохранения без заказов. Полное поражение сбрасывает заказы.

В сценарии 16 проверены оба порядка двух покупок за последние 10, затем покупки и ремонта. По первой модели в подготовке получаем либо 64 булыжника у одного, либо рост здоровья с 400 до 500. Остаток у обоих 0. На границе боя оба прежних запроса отклонены, затем ремонт за 10 даёт 450. Проверены сохранение, ответы, закрытие, выход, повтор и чужое окно. Отдельно проверены снимки между оплатой и выдачей, несколько партий с частично занятым инвентарём, повтор после расхода, пауза, наблюдение, поражение и смена осады. Тест вложенного обращения из обработчика инвентаря воспроизвёл повторную выдачу. Повтор блокируется до конца передачи этому игроку.

Команды из корня проекта с `GRADLE_USER_HOME="$PWD/.gradle/user-home"`:

- `./gradlew -q test --tests '*Shop*Test'` — 45 проверок магазина.
- `./gradlew -q test --tests '*Shop*Test' --tests '*Income*Test' --tests '*Core*Test' --tests '*Storage*Test' --tests '*Siege*Test' --tests '*Admission*Test' --tests '*Observer*Test' --tests '*CountdownTest' --tests '*ReadinessTest' --tests '*PauseTest' --tests '*ResetBaseTest' --tests '*OrdinaryDeathTest' --tests '*InventoryLossTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*Creative*Test' --tests '*Mining*Test' --tests '*Artifact*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*InventoryLoss*Test' --tests '*Recovery*Test' --tests '*Reward*Test' --tests '*Golem*Test'` — 714 проверок.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test'` — 1397 проверок.
- `./gradlew -q build` — 1404 теста без ошибок и пропусков. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, 69 JSON, 175 ключей в обоих языках и ресурсы `build/libs/everdeep-0.1.0.jar`. Через `javap -classpath build/libs/everdeep-0.1.0.jar -p -c` проверены обработчики пакетов, входа, такта и выдачи. `git diff --check` и `git diff --cached --check`.

Minecraft не запускался. Прерывание проверено на раздельных снимках NBT осады и игрока. Сбои самого носителя, изменения файлов вручную и вмешательство других модов не моделировались. Фактическая передача пакетов и сохранения в игре остаются в 00.27–00.28.

После приёмки cfc3bef. В `ShopRepairSaveTest` при 16 монетах первый игрок покупает железо за 10 и ремонтирует им ядро до 500. В момент оплаты хлеба напарником за 6 прерываем выдачу. Две из трёх проверок до исправления вернули потраченный слиток. При обратном порядке ремонт мог поглотить ещё не выданную покупку. Теперь с осадой учитываем и расход материалов, сверяем подтверждения игрока, ограничиваем зачёт уже полученными к моменту ремонта слитками. Снимки игрока до выдачи, после неё и после ремонта при повторных загрузках дают 500 здоровья, 0 монет, только хлеб напарнику. Отдельно проверены три покупки с двумя ремонтами и ремонт до покупки. Если окно закрыто и запрошено заново в одном такте, повторное открытие ждёт обработки закрытия. Проверены оба порядка с предыдущей покупкой и без неё. В тесте сохранения проверяем загруженный остаток вместо устройства записи.

Выполнены `./gradlew -q test --tests '*ShopRepairSaveTest'`, `./gradlew -q test --tests '*ShopRepairSaveTest.aMaterial*'`, `./gradlew -q test --tests '*ShopContentionTest.anotherUse*'`, объединённая проверка ShopRepairSaveTest, ShopRecoveryTest и ShopContentionTest. После добавления случая нескольких ремонтов повторены три набора из исходного ответа (52, 721 и 1404 проверки), `./gradlew -q build` (1411 без ошибок и пропусков), проверки JAR, javap и диффов. Игру не запускали. Рассмотрены покупки и ремонт у ядра. Перенос обычных предметов в сторонние хранилища и несогласованный откат файлов Minecraft вне этих действий не моделировались.

После повторной приёмки 579ee5a. Воспроизведены и исправлены три ошибки. Когда до пары новых покупок уже прошёл ремонт добытым слитком, общий счётчик мог ошибочно зачесть обе покупки. Теперь храним границы между ремонтами, к которым игрок успел получить разное число слитков. Старые расходы сверяем при загрузке инвентаря до возобновления осады, чтобы исключить списание новой добычи. Сами выдачи на паузе ждут. Повторный ПКМ вслед за кнопкой ремонта открывает новое окно так же, как при отмене.

`./gradlew -q test --tests '*ShopContentionTest.anotherUseAfterSubmitting*' --tests '*ShopRepairSaveTest.eachRepair*' --tests '*ShopRepairSaveTest.loadingAPaused*'` — до исправления три ошибки, после три успеха. `./gradlew -q test --tests '*ShopRepairSaveTest.allFive*'` сравнивает непрерывный результат и восстановление для 32 порядков пяти покупок или ремонтов при шести моментах записи покупателя. Все 192 сочетания прошли. Повторены комплекты исходной проверки (56, 725 и 1408 тестов), `./gradlew -q build` (1415 без ошибок и пропусков), проверки JAR, javap и изменений Git. Minecraft не запускался. История расхода объединяет соседние ремонты одним материалом без промежуточного получения этого товара и очищается после поражения.

## Comments

Приёмка cfc3bef. Проверить возврат уже потраченного на ремонт покупного слитка при прерывании второй покупки до выдачи. Проверить повторный ПКМ вслед за закрытием в пределах одного такта.

Повторная приёмка 579ee5a. Проверить чередование добычи, покупок и нескольких ремонтов после сохранения с израсходованным слитком, сверку старого инвентаря на входе в паузу и ПКМ сразу после оплаты.
