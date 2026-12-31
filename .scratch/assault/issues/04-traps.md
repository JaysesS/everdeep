Status: resolved
Type: task
Blocked by: 03

# 04. Обойти видимую ловушку осторожным противником

[Спецификация](../spec.md) · [Сценарий 7](../spec.md#testing-decisions) · [Реестр №36, 116, 117](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Поможет ли скрыть ловушку за поворотом?

**Результат** — Видимость ловушки влияет на выбор пути осторожными противниками.

**Сценарий** — Дать зомби, пауку и скелету пути за 8 и 11 секунд. На коротком пути открыть, затем скрыть опасность. Для опыта задать штраф 4 секунды.

**Зависимость** — Меняется сравнение доступных маршрутов.

## Критерии приёмки

- [x] **Логический сервер** — В первой модели зомби и паук идут коротким путём. Скелет при видимой угрозе сравнивает 12 и 11, скрытая угроза до обнаружения не влияет.
- [x] **Данные для игроков** — Игрок наблюдает расходящиеся маршруты только при видимой ловушке.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В сценарии 7 логический сервер сравнивает маршруты у преграды и пути до выстрела. Скелет учитывает только видимые ему нажимные плиты и натянутые действующие растяжки. У зомби и паука штрафа нет. Путь за 8 секунд при видимой ловушке получает оценку 12, скелет выбирает 11, при скрытой возвращается на 8. Сведения о проходе от соседа не раскрывают ловушку. Время из условия проверки применено в [первой модели](../../balance/spec.md#штурм) предварительно. Стартовый выбор и ограничения изложены в [решении №36, 116, 117](../spec.md#видимые-ловушки).

Проверены Siege.routes, поиск позиции для выстрела, слияние опасного и безопасного подходов, диагональ рядом с плитой, граница опоры, слишком длинный и недоступный обход, повторный выбор, несколько клеток с опасностью, отключённая нить, общая фаза у двух участников, неизменность здоровья ядра и следующий узел пути каждого из троих противников. Оба клиента получают движение через стандартное отслеживание сущностей. В коде проверены команды общей навигации, отрисовка на двух клиентах остаётся для игровой приёмки. Наблюдения живут один приказ, после загрузки пересчитываются.

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test'` (151), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test'` (624), `./gradlew -q build` (635) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Через `javap -p -c` проверены вызовы в серверном адаптере, выбор на обоих видах путей и применение результата навигации.
