Status: resolved
Type: task
Blocked by: 01

# 02. Удержать объявленное направление вторжения

[Спецификация](../spec.md) · [Реестр №102–104](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что произойдёт, если застроить выход?

**Результат** — Защитники могут доверять объявленному направлению даже после перестройки подхода.

**Сценарий** — Проверить ровную поверхность, пустоту у расчётной точки и перекрытие выхода после объявления.

**Зависимость** — Портал выводит зафиксированный состав.

## Критерии приёмки

- [x] **Логический сервер** — Выбирает опору примерно в 48 блоках от ядра, при необходимости расширяет поиск. Переносит заблокированный выход на ближайшее пригодное место того же направления, выводит группу один раз.
- [x] **Данные для игроков** — Направление известно заранее, защитники видят портал вторжения и выход с указанной стороны.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Логический сервер ищет опору до объявления, записывает точку вместе с составом и проверяет ближайшие свободные места объявленного сектора при выходе. Планировщик получает от адаптера реальную поверхность Верхнего мира и источник выбора. В чате и строке действий показываем направление каждому игроку. На подготовке и при фактическом выходе защитники в Верхнем мире получают частицы портала. Предварительные решения по №102–104, включая поведение при полном отсутствии опоры в секторе, описаны в спецификации. Блоки не заменяем. Данные прежнего формата без координаты читаются по сохранённому направлению.

Проверены ровная поверхность и отдельно расстояние 48 первой модели. Сверены индивидуальные объявления, выход без повторов, четыре направления с единственным уступом вне прежнего поиска, сохранение высоты и направления, новая крыша, ближайшее свободное место, частичный выход с загрузкой, ожидание опоры и продолжение. В адаптере воспроизвели пропуск опоры в незагруженном чанке и получили ожидаемую высоту 87 после прямого чтения чанка. Жидкость и коллизия отклонены. Вид рамки из частиц и поведение сущностей в мире остаются для игровой приёмки.

`./gradlew -q test --tests '*InvasionPortalTest' --tests '*WaveRosterTest' --tests '*CountdownTest'` (35), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest'` (336), `./gradlew -q build` (347) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 74 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После FAIL для 4c174a3 воспроизвели три случая. Лава в соседней колонке пересекала край выхода на 0,2 блока. Погибший моб ещё блокировал размещение, но при поиске уступ считался свободным. При продолжении после паузы второй противник мог выйти на единственный уступ до загрузки первого. Исправили проверку жидкости во всём объёме и занятости по правилам размещения Minecraft. Выход ждёт загрузки сущностей района. Повторно проверены все три случая, наличие опоры и отсутствие коллизий через рабочий вход WaveAttack.surface. Координаты крыши задаются относительно зафиксированной точки. Временная замена расстояния с 48 на 49 затронула только численный пример. После возврата 48 `./gradlew -q test --tests '*InvasionPortalTest' --tests '*WaveRosterTest' --tests '*CountdownTest'` (36), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest'` (337), `./gradlew -q build` (348) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 74 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После FAIL для 7081412 тесты воспроизвели повторный выход на крайний уступ при задержке соседнего чанка и неверное объявление северной площадки до загрузки стойки для брони при свободном юге. Теперь объявление требует загруженных сущностей на площадке и рядом, выход учитывает соседние секции и за границей района. До и после исправления проверены также установка при отсутствии подтверждённой площадки и последний голос при задержке загрузки всех подходов. Предмет и разметка сохраняются, повторная установка доступна. Закрытое голосование сохраняет эффект до загрузки. Проверены запрет повторного голоса, закрытие экрана в пакете, истечение таймера, восстановление без второй выдачи и одинаковое объявление игрокам. При полностью проверенной пустоте группа по-прежнему ждёт опору с обещанной стороны. При 49 вместо 48 падает только численный пример. Вернули 48.

`./gradlew -q test --tests '*InvasionPortalTest' --tests '*WaveRosterTest' --tests '*CountdownTest'` (42), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest'` (343), `./gradlew -q build` (354) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 76 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Попытка отдельно имитировать ServerLevel и BlockState требует инициализации реестров игры. Оставили проверку загрузки через планировщик и имитацию ответа мира о наличии опоры. Реальную работу билетов чанков, разметку и видимость рамки проверим в игровой приёмке.

## Comments

Приёмка 4c174a3 обнаружила пропуск жидкости на краю области появления паука. Проверяем всю ширину, опору через серверный вход и независимость переноса от параметра расстояния. Зависимые 05.07 и 06.07 открыты, работу по 05.03 отложили.

Повторная приёмка 7081412 установила, что на внешней кромке района обороны выход может перекрывать моб из соседнего чанка. Проверяем паузу с единственным уступом на краю и задержкой загрузки соседних сущностей. 05.07 и 06.07 остаются открыты, 05.03 отложена.
