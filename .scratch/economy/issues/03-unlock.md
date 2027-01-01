Status: resolved
Type: task
Blocked by: 02

# 03. Открыть товары самостоятельной добычей и крафтом

[Спецификация](../spec.md) · [Сценарий 15](../spec.md#testing-decisions) · [Реестр №162, 164](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Может ли напарник купить только что изготовленный арбалет?

**Результат** — Добыча и крафт одного участника расширяют ассортимент для всех до конца осады.

**Сценарий** — Сравнить запасы до установки, передачу старого товара и получение в текущей осаде. Изготовить арбалет, выплавить слитки и добыть редстоун. Второй покупает, затем команда проигрывает.

**Зависимость** — Проверяется доступность товара в работающем магазине.

## Критерии приёмки

- [x] **Логический сервер** — Только получение самого товара открывает его на осаду. Железо за 10, медь за 6, четыре редстоуна за 8, арбалет за 30. Покупка и повторный подбор не открывают ассортимент.
- [x] **Данные для игроков** — Открытие видно обоим при подготовке. В бою покупка отклоняется, у нового ядра снова только базовые товары.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

После изготовления арбалета напарник видит товар на второй странице и может купить его за 30 монет при подготовке. Сервер запоминает идентификаторы открытых товаров в сохранении текущей осады. Условия и предварительные решения о времени открытия описаны в [спецификации](../spec.md#самостоятельное-получение-товара).

Сценарий 15. При добыче в мире добычи и производстве в обычном мире проверены открытие только самого товара и общий ассортимент в двух окнах. В первой модели железный слиток стоит 10, медный 6, четыре редстоуна 8. Суммарная покупка трёх партий оставляет из 60 монет 36. Передача и повторный подбор старого арбалета через границу подбора, покупка, запасы до осады, сырьё и предметы вне каталога новых товаров не открывают. Проверены пауза, наблюдатель, ожидание, отказ от покупки в бою, открытие в бою с покупкой после победы, сброс при поражении и следующая установка ядра. При загрузке список сохраняется, повтор не требует записи. При неизвестном формате сначала воспроизвели исключение, затем перенесли проверку формата перед доступом к осаде. Проверили повторно с неизменностью исходного тега.

- `./gradlew -q test --tests '*ShopUnlockTest' --tests '*ShopProductionTest' --tests '*ShopPacketsTest' --tests '*ShopOrdersTest'` — 15 тестов. В том числе обновление меню через кодек, переход на вторую страницу, сохранение окна и номера запроса.
- `./gradlew -q test --tests '*Shop*Test' --tests '*Income*Test' --tests '*Core*Test' --tests '*Storage*Test' --tests '*Siege*Test' --tests '*Admission*Test' --tests '*Observer*Test' --tests '*CountdownTest' --tests '*ReadinessTest' --tests '*PauseTest' --tests '*ResetBaseTest' --tests '*OrdinaryDeathTest' --tests '*InventoryLossTest' --tests '*HandDrill*Test' --tests '*Bag*Test' --tests '*Creative*Test' --tests '*Mining*Test' --tests '*Artifact*Test'` — 564 теста.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test'` — 1376 тестов.
- `./gradlew -q build` — 1383 теста без ошибок и пропусков. Через Python zipfile проверены метаданные 0.1.0, точка входа, классы, конфигурация примесей, ресурсы, 69 JSON и по 173 ключа локалей.
- `javap -c -l -p` для классов NeoForge 21.1.269 и `javap -v -p` для JAR мода — сопоставлены вызовы после выплавки и крафта, локальные переменные автоматического верстака, обычный крафт и Shift + клик, слушатели добычи и крафта и кнопки страниц. Через `unzip -p` сверены теги руды и обработка выпадения.
- Отдельно через `javac -proc:none` и `java -ea` с настоящими ShopProduction и Siege и подставными входами игровых событий проверены крафт, продукт печи и автоматического верстака, руда с редстоуном, выпадение самой руды, разбор проводки, ремонт арбалетов и отсутствие игрока. Проверены `git diff --check`, `git diff --cached --check` и карта задач.

Minecraft не запускался. Срабатывание событий, применение примесей, воронка, реальный Shift + клик, сеть и отрисовка требуют 00.27–00.28. Доставка автоматическим буром проверяется в 10.04.
