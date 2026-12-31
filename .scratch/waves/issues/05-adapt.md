Status: resolved
Type: task
Blocked by: 01

# 05. Учесть лавовый ров до первой волны

[Спецификация](../spec.md) · [Сценарий 5](../spec.md#testing-decisions) · [Реестр №10, 38, 95, 97](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Изменит ли оборона уже объявленное нападение?

**Результат** — Укрепления, построенные до установки ядра, влияют уже на первое нападение.

**Сценарий** — Сравнить базы без лавы, с одиночным источником и поперечным рвом до установки ядра. Отдельно залить ров после объявления.

**Зависимость** — Меняются веса реального подбора рядовых.

## Критерии приёмки

- [x] **Логический сервер** — При равных исходных весах удваивает только вес доступного огнестойкого варианта для непрерывного рва. Для первой модели взять зомби с эффектом огнестойкости.
- [x] **Данные для игроков** — Состав совпадает с объявленным. Позднее изменение учитывается только в следующий раз.
- [x] Задать результаты выбора с попаданием и без попадания варианта, проверить саму огнестойкость.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 5. При подтверждении установки ядра и после выбора награды проверяем открытый подход от фактического портала. Предварительное решение для №10, 38, 95, 97, 99 и контрольные числа записаны в спецификации и балансе. Только вес огнестойкого зомби удваивается. Его вероятность за один выбор растёт с 25% до 40%. Это относится также к основе мини-босса. Группа, имя и роль сохраняются, при создании сервер выдаёт зомби бессрочный эффект minecraft:fire_resistance. Если выдача отклонена, враг остаётся в резерве. Формат 7 отличает сохранения с новым вариантом. Прочитали старую волну формата 6 без нового выбора и проверили отказ от записи поверх формата 8.

В `./gradlew -q test --tests '*WaveAdaptationTest'` воспроизвели ошибки разлива одного источника и широкого рва. В 24 прошедших проверках сравнили сухую базу, источник, разрыв, поток, неровную поверхность, продольный ров, другие подходы, четыре направления, смещение и диагональ, ожидание загрузки середины и края до установки. Проверили выбор с попаданием и промахом, сохранение объявления при заливке и удалении рва, голосование, повторный вход обоих участников, объявленные имена и фактическую последовательность выхода в сценарии. Для рядового и мини-босса сверили ключ и длительность эффекта. Отказ и повтор первоначально проверили для рядового. Для других типов эффект не запрашивается. В проверку мини-босса включили установку текущего здоровья после увеличения максимума.

`./gradlew -q test --tests '*WaveAdaptationTest' --tests '*WaveRosterTest' --tests '*WaveScheduleTest' --tests '*InvasionPortalTest' --tests '*SiegeSaveTest' --tests '*CountdownTest' --tests '*GolemCombatTest' --tests '*CorePlacementTest'` (178), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest'` (405), `./gradlew -q build` (416) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 83 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. В обоих переводах найден ключ варианта. Проверены данные на границе игрового кода. Реальные уровни жидкости под мостом, отсутствие урона в лаве и сохранение эффекта на живом мобе требуют игровой приёмки.

После FAIL для 5a0dedf три случая в `./gradlew -q test --tests '*WaveAdaptationTest'` воспроизвели лишнее ожидание чанка. Сначала проверяем три колонки поперёк подхода. При необходимости ищем источники дальше в обе стороны. Неизвестный участок не отменяет подтверждённый ров или разрыв. Проверены оба края полосы, разрыв у границы чанка, второй источник через поток и участок до рва. Если для решения действительно не хватает данных, установка по-прежнему ждёт. Исправили описание первого прогона и проверили отказ с повтором после перезапуска также для мини-босса на волне 5.

`./gradlew -q test --tests '*WaveAdaptationTest' --tests '*WaveRosterTest' --tests '*WaveScheduleTest' --tests '*InvasionPortalTest' --tests '*SiegeSaveTest' --tests '*CountdownTest' --tests '*GolemCombatTest' --tests '*CorePlacementTest'` (185), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest'` (412), `./gradlew -q build` (423) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 83 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Проверка игровой физики лавы остаётся для приёмки выпуска.

## Comments

Приёмка 5a0dedf выявила лишнее ожидание чанка при уже подтверждённом рве. Проверяем край за потоком, разрыв и незагруженный участок до подтверждённой полосы. 05.06 отложена, 00.21 заблокирована.
