Status: resolved
Type: task
Blocked by: 03, [Снаряжение 05](../../expedition-gear/issues/05-auto-drill.md)

# 04. Открыть товар при доставке буром

[Спецификация](../spec.md) · [Сценарий 15](../spec.md#testing-decisions) · [Реестр №163, 164](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Нужно ли забирать добытый товар из ядра?

**Результат** — Автоматическая добыча открывает соответствующий товар без ручной разгрузки.

**Сценарий** — Во время осады передать буром редстоун и железное сырьё. Не забирать их до открытия магазина.

**Зависимость** — Нужно сопоставить реальную доставку с открытием товара.

## Критерии приёмки

- [x] **Логический сервер** — Отмечает получение при поступлении в хранилище. Редстоун доступен сразу, слиток требует получения самого слитка.
- [x] **Данные для игроков** — Оба видят одинаковый ассортимент. Изъятие и повторная доставка не создают второго открытия или выплаты.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Даже без ручной разгрузки добытый товар открывается всей команде вместе с поступлением в хранилище. Состояние осады содержит и запас, и открытие. [Правило для смешанного слоя](../spec.md#доставка-автоматическим-буром) отделяет разобранную проводку от руды.

В сценарии 15 два участника находятся у ядра в обычном мире, заправленный бур в мире добычи. До доставки ассортимент прежний. После неё оба сразу видят редстоун и одинаковый список товаров. В хранилище остаются четыре единицы редстоуна и одно железное сырьё. Слиток закрыт до его фактического получения. После изъятия, загрузки и следующего слоя дубликата товара и выплаты нет. В бою открытие сохраняется при закрытом магазине. На паузе за тик до выдачи после загрузки бур ждёт продолжения, после продолжения завершает слой один раз. Воспроизведено и исправлено открытие старой проводкой. В смешанной партии все предметы доходят, открытие одно.

- `./gradlew -q test --tests '*ShopDrillTest'` — 4 теста после исправлений.
- `./gradlew -q test --tests '*Shop*Test' --tests '*Income*Test' --tests '*Core*Test' --tests '*Storage*Test' --tests '*Siege*Test' --tests '*Admission*Test' --tests '*Observer*Test' --tests '*CountdownTest' --tests '*ReadinessTest' --tests '*PauseTest' --tests '*ResetBaseTest' --tests '*OrdinaryDeathTest' --tests '*InventoryLossTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*Creative*Test' --tests '*Mining*Test' --tests '*Artifact*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest'` — 671 тест.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test'` — 1380 тестов.
- `./gradlew -q build` — 1387 тестов без ошибок и пропусков. Через Python zipfile проверены JAR 0.1.0, точка входа, метаданные, классы, ресурсы, 69 JSON и обе локали по 173 ключа. В таблицах добычи блоков 1.21.1 из четырёх дополнительных товаров встречается только редстоун из двух видов руды и проводки.
- `javap -c -p -cp build/libs/everdeep-0.1.0.jar 'dev.jayse.everdeep.server.AutoDrillBlock$Ground' dev.jayse.everdeep.server.AutoDrillBlock dev.jayse.everdeep.siege.AutoDrill dev.jayse.everdeep.siege.Siege` — сверены источник, прохождение добычи до запаса и открытия и отметка на сохранение. Проверены карта задач, `git diff --check` и `git diff --cached --check`.

В тестах подставлены порода и выход предметов. Фактическое выпадение, сеть и показ экрана в игре остаются для 00.27–00.28. Minecraft не запускался.
