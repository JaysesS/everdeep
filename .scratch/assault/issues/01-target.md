Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md), [Ядро 03](../../core/issues/03-hits.md)

# 01. Отвлечь атакующего от ядра и оборвать погоню

[Спецификация](../spec.md) · [Сценарий 6](../spec.md#testing-decisions) · [Реестр №121–123](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Кого атакует противник у стены?

**Результат** — Защитник может отвлечь врага на себя только в пределах обороны базы.

**Сценарий** — Ближний защитник прячется, второй виден в 16 блоках от врага, затем выходит за 64 блока от ядра. Повторить с двумя равноудалёнными целями и стрелком.

**Зависимость** — Противнику волны нужны доступные для атаки части ядра.

## Критерии приёмки

- [x] **Логический сервер** — Раз в секунду выбирает ближайшего видимого живого в обоих радиусах, при равенстве стабильно. За границей не захватывает снова. Без цели идёт к ядру и наносит урон.
- [x] **Данные для игроков** — Оба видят одинаковую цель и последствия удара. Стрелок занимает достижимую позицию с прямой видимостью в дальности выстрела.
- [x] Проверить обычного моба вне волны и защитника за стеной. Ни один не получает чужой роли.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 6 и [предварительные решения №121–123, 207](../spec.md#цель-маршрут-и-моб-строитель). Для мобов волны сервер раз в 20 тиков выбирает ближайшего видимого защитника в пределах обоих радиусов, при равенстве по UUID. Потеря цели прерывает преследование. Без подходящего защитника моб идёт к ядру и атакует ближайшую доступную часть. У обычных мобов остаются их собственные задачи. Скелет с луком выбирает кратчайший достижимый путь к позиции в дальности выстрела с прямой видимостью. Оба игрока получают подпись одной и той же цели в имени моба и общий остаток здоровья ядра.

Воспроизведены и проверены стена перед ближним игроком, границы 16 и 64 блока и выход за них, высота, равенство дистанций, гибель, отключение, новый вход, ожидание, творческий режим, зритель, посторонний моб, пауза и повторный захват. Устранён пропуск последнего удара перед паузой в тик гибели. Для стрелка заданы пути с разной длиной, закрытые позиции, перепад высоты, ограничение поиска, попадание в 15 блоках и невозможность повтора. Проверены смена и повторная передача подписи без накопления имён.

`./gradlew -q test --tests '*AssaultTest'` — 10 проверок. `./gradlew -q test --tests '*AssaultTest' --tests '*CoreAttackTest' --tests '*SiegeDisplayTest' --tests '*GolemCombatTest' --tests '*SiegePauseTest' --tests '*BattleEntitiesTest' --tests '*Admission*' --tests '*OfflineAllyTest' --tests '*ClearanceTest' --tests '*ResumeReserveTest'` (96), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*AssaultTest'` (489), `./gradlew -q build` (500) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Через `javap -p -c` проверены серверные вызовы выбора цели, смены подписи, навигации, удара и выстрела. В тестах заданы видимость и доступные шаги. Фактическая навигация на рельефе, стрела, реакция мобов и отображение на двух клиентах требуют игровой приёмки. Для ядра выстрел пока применяет один удар с видимым следом. Сравнение урона и подходов относится к 00.14.
